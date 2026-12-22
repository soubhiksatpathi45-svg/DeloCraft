package com.example.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Memory-safe, hardware-profile-tuned LRU bitmap cache and thread-safe PdfRenderer wrapper.
 * - Uses RGB_565 for opaque PDF thumbnails (50% less RAM than ARGB_8888).
 * - Automatically caps reader resolution & bitmap depth on low-RAM / budget devices.
 * - Responds to Android onTrimMemory callbacks and catches OOM gracefully with retry.
 */
class PdfRenderCache(
    private val context: Context,
    @Volatile var performanceProfile: DevicePerformanceProfile = DevicePerformanceProfile.detect(context)
) {

    private var maxSizeKb: Int = performanceProfile.thumbnailCacheMaxKb.coerceAtLeast(6 * 1024)

    private val memoryCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(maxSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val renderMutex = Mutex()
    @Volatile private var prefetchJob: kotlinx.coroutines.Job? = null

    fun updateProfile(profile: DevicePerformanceProfile) {
        performanceProfile = profile
        maxSizeKb = profile.thumbnailCacheMaxKb.coerceAtLeast(6 * 1024)
        memoryCache.resize(maxSizeKb)
    }

    fun cacheSizeBytes(): Long = memoryCache.size().toLong() * 1024L

    fun cacheMaxBytes(): Long = maxSizeKb.toLong() * 1024L

    fun clearAll() {
        memoryCache.evictAll()
    }

    fun trimMemory(level: Int) {
        @Suppress("DEPRECATION")
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                memoryCache.evictAll()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                memoryCache.trimToSize((memoryCache.maxSize() / 3).coerceAtLeast(1))
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                memoryCache.trimToSize((memoryCache.maxSize() / 2).coerceAtLeast(1))
            }
        }
    }

    suspend fun renderThumbnail(
        pathOrUri: String,
        pageIndex: Int = 0,
        targetWidthPx: Int = performanceProfile.thumbnailWidthPx
    ): Bitmap? = withContext(Dispatchers.IO) {
        val profile = performanceProfile
        val effectiveW = targetWidthPx.coerceAtMost(profile.thumbnailWidthPx)
        val key = "thumb|$pathOrUri|$pageIndex|$effectiveW|${profile.thumbnailBitmapConfig.name}"
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val bmp = renderPageInternal(
            pathOrUri = pathOrUri,
            pageIndex = pageIndex,
            targetWidthPx = effectiveW,
            nightMode = false,
            bitmapConfig = profile.thumbnailBitmapConfig
        )
        if (bmp != null) {
            memoryCache.put(key, bmp)
        }
        bmp
    }

    suspend fun renderPage(
        pathOrUri: String,
        pageIndex: Int,
        targetWidthPx: Int,
        nightMode: Boolean
    ): Bitmap? = withContext(Dispatchers.IO) {
        val profile = performanceProfile
        val effectiveW = targetWidthPx.coerceIn(180, profile.maxReaderPageWidthPx)
        val config = profile.readerBitmapConfig
        val key = "page|$pathOrUri|$pageIndex|$effectiveW|$nightMode|${config.name}"
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val bmp = renderPageInternal(
            pathOrUri = pathOrUri,
            pageIndex = pageIndex,
            targetWidthPx = effectiveW,
            nightMode = nightMode,
            bitmapConfig = config
        )
        if (bmp != null) {
            memoryCache.put(key, bmp)
        }
        bmp
    }

    fun prefetchPages(
        scope: CoroutineScope,
        pathOrUri: String,
        currentPage: Int,
        pageCount: Int,
        targetWidthPx: Int,
        nightMode: Boolean
    ) {
        if (pageCount <= 1) return
        val profile = performanceProfile
        val radius = if (profile.isBudgetTier) 1 else 2
        val effectiveW = targetWidthPx.coerceIn(180, profile.maxReaderPageWidthPx)
        val config = profile.readerBitmapConfig

        val offsets = buildList {
            for (d in 1..radius) {
                add(currentPage + d)
                add(currentPage - d)
            }
        }.filter { it in 0 until pageCount }

        if (offsets.isEmpty()) return

        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            for (pageIdx in offsets) {
                kotlinx.coroutines.currentCoroutineContext().let {
                    if (!it[kotlinx.coroutines.Job]?.isActive.let { a -> a == true }) return@launch
                }
                val key = "page|$pathOrUri|$pageIdx|$effectiveW|$nightMode|${config.name}"
                val cached = memoryCache.get(key)?.takeIf { !it.isRecycled }
                if (cached != null) continue
                val bmp = renderPageInternal(
                    pathOrUri = pathOrUri,
                    pageIndex = pageIdx,
                    targetWidthPx = effectiveW,
                    nightMode = nightMode,
                    bitmapConfig = config
                )
                if (bmp != null) {
                    memoryCache.put(key, bmp)
                }
            }
        }
    }

    fun invalidateForDocument(pathOrUri: String) {
        memoryCache.snapshot().keys.filter { it.contains(pathOrUri) }.forEach {
            memoryCache.remove(it)
        }
    }

    private suspend fun renderPageInternal(
        pathOrUri: String,
        pageIndex: Int,
        targetWidthPx: Int,
        nightMode: Boolean,
        bitmapConfig: Bitmap.Config,
        allowRetryOnOom: Boolean = true
    ): Bitmap? = renderMutex.withLock {
        var pfd: ParcelFileDescriptor? = null
        var workingBmp: Bitmap? = null
        try {
            pfd = openPfd(pathOrUri) ?: return@withLock null
            PdfRenderer(pfd).use { renderer ->
                if (pageIndex !in 0 until renderer.pageCount) return@withLock null
                renderer.openPage(pageIndex).use { page ->
                    val w = targetWidthPx.coerceIn(120, 2200)
                    val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                    val h = (w * ratio).roundToInt().coerceIn(120, 3200)
                    // PdfRenderer requires ARGB_8888 to render cleanly on all API levels;
                    // copy down to RGB_565 for opaque thumbnails to halve long-lived LRU RAM.
                    val renderBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    workingBmp = renderBmp
                    renderBmp.eraseColor(Color.WHITE)
                    page.render(renderBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    val finalBmp = when {
                        nightMode -> {
                            val inverted = applyNightInversion(renderBmp, bitmapConfig)
                            renderBmp.recycle()
                            workingBmp = null
                            inverted
                        }
                        bitmapConfig == Bitmap.Config.RGB_565 -> {
                            val compact = renderBmp.copy(Bitmap.Config.RGB_565, false)
                            if (compact != null) {
                                renderBmp.recycle()
                                workingBmp = null
                                compact
                            } else {
                                renderBmp
                            }
                        }
                        else -> renderBmp
                    }
                    workingBmp = null
                    finalBmp
                }
            }
        } catch (_: OutOfMemoryError) {
            workingBmp?.recycle()
            memoryCache.evictAll()
            if (allowRetryOnOom) {
                return@withLock renderPageInternalNoLock(
                    pathOrUri = pathOrUri,
                    pageIndex = pageIndex,
                    targetWidthPx = (targetWidthPx * 0.70f).roundToInt().coerceAtLeast(160),
                    nightMode = nightMode,
                    bitmapConfig = Bitmap.Config.RGB_565
                )
            }
            null
        } catch (_: SecurityException) {
            workingBmp?.recycle()
            null
        } catch (_: Throwable) {
            workingBmp?.recycle()
            null
        } finally {
            runCatching { pfd?.close() }
        }
    }

    private fun renderPageInternalNoLock(
        pathOrUri: String,
        pageIndex: Int,
        targetWidthPx: Int,
        nightMode: Boolean,
        bitmapConfig: Bitmap.Config
    ): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        return try {
            pfd = openPfd(pathOrUri) ?: return null
            PdfRenderer(pfd).use { renderer ->
                if (pageIndex !in 0 until renderer.pageCount) return null
                renderer.openPage(pageIndex).use { page ->
                    val w = targetWidthPx.coerceIn(120, 1280)
                    val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                    val h = (w * ratio).roundToInt().coerceIn(120, 1920)
                    val renderBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    renderBmp.eraseColor(Color.WHITE)
                    page.render(renderBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val result = if (nightMode) {
                        applyNightInversion(renderBmp, bitmapConfig).also { renderBmp.recycle() }
                    } else {
                        renderBmp.copy(Bitmap.Config.RGB_565, false)?.also { renderBmp.recycle() } ?: renderBmp
                    }
                    result
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { pfd?.close() }
        }
    }

    private fun applyNightInversion(source: Bitmap, outConfig: Bitmap.Config): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, outConfig)
        val canvas = Canvas(out)
        val invert = ColorMatrix(
            floatArrayOf(
                -0.88f, 0f, 0f, 0f, 232f,
                0f, -0.88f, 0f, 0f, 234f,
                0f, 0f, -0.86f, 0f, 238f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(invert) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun openPfd(pathOrUri: String): ParcelFileDescriptor? {
        return if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
            context.contentResolver.openFileDescriptor(Uri.parse(pathOrUri), "r")
        } else {
            val file = File(pathOrUri)
            if (file.exists() && file.canRead()) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } else null
        }
    }
}
