package com.example.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Two-tier, memory-safe, hardware-profile-tuned PDF cache and thread-safe PdfRenderer wrapper.
 * - L1: In-memory LRU bitmap cache sized to ~10-13% of app heap for instant, zero-flicker binding.
 * - L2: Persistent compressed WebP disk cache under cacheDir/pdf_thumbs keyed by
 *   (pathOrUri + lastModified + fileSize + pageIndex + dimensions + config).
 * - Thumbnails run strictly on Dispatchers.IO.limitedParallelism(2) with isolated .use{} blocks
 *   so fast Home list flinging never fights or thrashes the reader's active PdfRenderer.
 * - Uses RGB_565 for opaque PDF thumbnails (~38 KB per 120x160 thumbnail; 50% less RAM than ARGB_8888).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PdfRenderCache(
    private val context: Context,
    @Volatile var performanceProfile: DevicePerformanceProfile = DevicePerformanceProfile.detect(context)
) {

    companion object {
        const val LIST_THUMB_WIDTH_PX = 120
        const val LIST_THUMB_HEIGHT_PX = 160
        private const val DISK_CACHE_DIR_NAME = "pdf_thumbs"
        private const val DISK_CACHE_MAX_BYTES = 40L * 1024L * 1024L
        private const val DISK_CACHE_TRIM_TARGET_BYTES = 28L * 1024L * 1024L
        private const val DISK_CACHE_MAX_FILES = 600
        private const val DISK_CACHE_TRIM_TARGET_FILES = 450
        private const val PRUNE_EVERY_N_WRITES = 40
        private const val WEBP_QUALITY = 80

        internal fun buildThumbnailCacheKey(
            pathOrUri: String,
            lastModified: Long,
            fileSizeBytes: Long,
            pageIndex: Int,
            widthPx: Int,
            heightPx: Int,
            configName: String
        ): String = "thumb|$pathOrUri|$lastModified|$fileSizeBytes|$pageIndex|${widthPx}x${heightPx}|$configName"

        internal fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val chars = CharArray(digest.size * 2)
            val hex = "0123456789abcdef"
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                chars[i * 2] = hex[v ushr 4]
                chars[i * 2 + 1] = hex[v and 0x0F]
            }
            return String(chars)
        }
    }

    private data class ActiveRenderer(
        val pathOrUri: String,
        val generation: Long,
        val pfd: ParcelFileDescriptor,
        val renderer: PdfRenderer
    ) {
        fun closeQuietly() {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }

    private var maxSizeKb: Int = performanceProfile.thumbnailCacheMaxKb.coerceAtLeast(6 * 1024)

    private val memoryCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(maxSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val thumbDispatcher = Dispatchers.IO.limitedParallelism(2)
    private val cleanupScope = CoroutineScope(thumbDispatcher)
    private val diskCacheDir: File by lazy { File(context.cacheDir, DISK_CACHE_DIR_NAME) }
    private val diskFilesByPath = ConcurrentHashMap<String, MutableSet<String>>()
    private val diskWriteCounter = AtomicInteger(0)
    private val inFlightThumbs = ConcurrentHashMap<String, Mutex>()

    private val renderMutex = Mutex()
    private val cacheGeneration = AtomicLong(0L)
    private val invalidatedPaths = ConcurrentHashMap.newKeySet<String>()
    private var activeRenderer: ActiveRenderer? = null
    @Volatile private var prefetchJob: kotlinx.coroutines.Job? = null

    private val nightInvertPaint: Paint by lazy {
        val invert = ColorMatrix(
            floatArrayOf(
                -0.88f, 0f, 0f, 0f, 232f,
                0f, -0.88f, 0f, 0f, 234f,
                0f, 0f, -0.86f, 0f, 238f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        Paint().apply { colorFilter = ColorMatrixColorFilter(invert) }
    }

    fun updateProfile(profile: DevicePerformanceProfile) {
        performanceProfile = profile
        maxSizeKb = profile.thumbnailCacheMaxKb.coerceAtLeast(6 * 1024)
        memoryCache.resize(maxSizeKb)
    }

    fun cacheSizeBytes(): Long = memoryCache.size().toLong() * 1024L

    fun cacheMaxBytes(): Long = maxSizeKb.toLong() * 1024L

    fun clearAll() {
        cacheGeneration.incrementAndGet()
        invalidatedPaths.clear()
        memoryCache.evictAll()
        if (renderMutex.tryLock()) {
            try {
                closeActiveRenderer()
            } finally {
                renderMutex.unlock()
            }
        }
    }

    fun trimMemory(level: Int) {
        @Suppress("DEPRECATION")
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                clearAll()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                memoryCache.trimToSize((memoryCache.maxSize() / 3).coerceAtLeast(1))
                tryCloseActiveRendererIfIdle()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                memoryCache.trimToSize((memoryCache.maxSize() / 2).coerceAtLeast(1))
                tryCloseActiveRendererIfIdle()
            }
        }
    }

    private fun tryCloseActiveRendererIfIdle() {
        if (renderMutex.tryLock()) {
            try {
                closeActiveRenderer()
            } finally {
                renderMutex.unlock()
            }
        } else {
            cacheGeneration.incrementAndGet()
        }
    }

    private fun closeActiveRenderer() {
        activeRenderer?.closeQuietly()
        activeRenderer = null
    }

    /**
     * Synchronous L1 memory-cache lookup ONLY. Safe to call during Compose composition
     * with zero disk reads and zero allocations beyond key lookup.
     */
    fun getCachedThumbnail(
        pathOrUri: String,
        pageIndex: Int = 0,
        targetWidthPx: Int = LIST_THUMB_WIDTH_PX,
        lastModified: Long = 0L,
        fileSizeBytes: Long = 0L,
        targetHeightPx: Int = LIST_THUMB_HEIGHT_PX
    ): Bitmap? {
        val profile = performanceProfile
        val effectiveW = targetWidthPx.coerceIn(64, profile.thumbnailWidthPx.coerceAtLeast(LIST_THUMB_WIDTH_PX))
        val effectiveH = if (targetHeightPx > 0) {
            targetHeightPx.coerceIn(64, 280)
        } else {
            (effectiveW * 4f / 3f).roundToInt()
        }
        val key = buildThumbnailCacheKey(
            pathOrUri = pathOrUri,
            lastModified = lastModified,
            fileSizeBytes = fileSizeBytes,
            pageIndex = pageIndex,
            widthPx = effectiveW,
            heightPx = effectiveH,
            configName = profile.thumbnailBitmapConfig.name
        )
        return memoryCache.get(key)?.takeIf { !it.isRecycled }
    }

    fun getCachedPage(
        pathOrUri: String,
        pageIndex: Int,
        targetWidthPx: Int,
        nightMode: Boolean
    ): Bitmap? {
        val profile = performanceProfile
        val effectiveW = targetWidthPx.coerceIn(180, profile.maxReaderPageWidthPx)
        val config = profile.readerBitmapConfig
        val key = "page|$pathOrUri|$pageIndex|$effectiveW|$nightMode|${config.name}"
        return memoryCache.get(key)?.takeIf { !it.isRecycled }
    }

    /**
     * Two-tier thumbnail load executed strictly on a bounded background dispatcher (max 2 parallel).
     * Order: L1 Memory -> L2 Disk (WebP) -> Isolated fixed-size PdfRenderer render -> L2 write + L1 put.
     */
    suspend fun renderThumbnail(
        pathOrUri: String,
        pageIndex: Int = 0,
        targetWidthPx: Int = LIST_THUMB_WIDTH_PX,
        lastModified: Long = 0L,
        fileSizeBytes: Long = 0L,
        targetHeightPx: Int = LIST_THUMB_HEIGHT_PX
    ): Bitmap? = withContext(thumbDispatcher) {
        currentCoroutineContext().ensureActive()
        val profile = performanceProfile
        val effectiveW = targetWidthPx.coerceIn(64, profile.thumbnailWidthPx.coerceAtLeast(LIST_THUMB_WIDTH_PX))
        val effectiveH = if (targetHeightPx > 0) {
            targetHeightPx.coerceIn(64, 280)
        } else {
            (effectiveW * 4f / 3f).roundToInt()
        }
        val key = buildThumbnailCacheKey(
            pathOrUri = pathOrUri,
            lastModified = lastModified,
            fileSizeBytes = fileSizeBytes,
            pageIndex = pageIndex,
            widthPx = effectiveW,
            heightPx = effectiveH,
            configName = profile.thumbnailBitmapConfig.name
        )

        // L1 fast hit
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val keyMutex = inFlightThumbs.computeIfAbsent(key) { Mutex() }
        try {
            keyMutex.withLock {
                currentCoroutineContext().ensureActive()
                // Re-check L1 after acquiring per-key lock (deduplicates concurrent requests)
                memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withLock it }

                // L2 disk cache check
                val diskName = "${sha256Hex(key)}.webp"
                readDiskThumbnail(diskName)?.let { diskBmp ->
                    trackDiskFile(pathOrUri, diskName)
                    memoryCache.put(key, diskBmp)
                    return@withLock diskBmp
                }

                currentCoroutineContext().ensureActive()

                // Fresh downscaled render inside isolated .use{} blocks
                val rendered = renderThumbnailIsolated(
                    pathOrUri = pathOrUri,
                    pageIndex = pageIndex,
                    targetWidthPx = effectiveW,
                    targetHeightPx = effectiveH,
                    bitmapConfig = profile.thumbnailBitmapConfig
                ) ?: return@withLock null

                memoryCache.put(key, rendered)
                // Persist compressed WebP thumbnail to L2 disk cache if coroutine is still active
                if (currentCoroutineContext().isActive) {
                    writeDiskThumbnailAtomic(pathOrUri, diskName, rendered)
                }
                rendered
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            if (!keyMutex.isLocked) {
                inFlightThumbs.remove(key, keyMutex)
            }
        }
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
                if (!currentCoroutineContext().isActive) return@launch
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
        invalidatedPaths.add(pathOrUri)
        memoryCache.snapshot().keys.filter { it.contains(pathOrUri) }.forEach {
            memoryCache.remove(it)
        }
        val trackedDiskFiles = diskFilesByPath.remove(pathOrUri)
        if (!trackedDiskFiles.isNullOrEmpty()) {
            cleanupScope.launch {
                val dir = diskCacheDir
                for (fileName in trackedDiskFiles) {
                    runCatching { File(dir, fileName).delete() }
                }
            }
        }
        if (renderMutex.tryLock()) {
            try {
                if (activeRenderer?.pathOrUri == pathOrUri) {
                    closeActiveRenderer()
                    invalidatedPaths.remove(pathOrUri)
                }
            } finally {
                renderMutex.unlock()
            }
        }
    }

    private fun trackDiskFile(pathOrUri: String, fileName: String) {
        val set = diskFilesByPath.computeIfAbsent(pathOrUri) { ConcurrentHashMap.newKeySet() }
        set.add(fileName)
    }

    private fun readDiskThumbnail(fileName: String): Bitmap? {
        return try {
            val file = File(diskCacheDir, fileName)
            if (!file.exists() || file.length() <= 0L) return null
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inMutable = false
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (decoded == null) {
                runCatching { file.delete() }
            }
            decoded
        } catch (_: OutOfMemoryError) {
            memoryCache.trimToSize((memoryCache.maxSize() / 2).coerceAtLeast(1))
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeDiskThumbnailAtomic(pathOrUri: String, fileName: String, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        try {
            val dir = diskCacheDir
            if (!dir.exists() && !dir.mkdirs()) return
            val target = File(dir, fileName)
            val tmp = File(dir, "$fileName.tmp")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            val written = FileOutputStream(tmp).use { out ->
                bitmap.compress(format, WEBP_QUALITY, out)
            }
            if (written && tmp.length() > 0L) {
                if (target.exists()) target.delete()
                if (tmp.renameTo(target)) {
                    trackDiskFile(pathOrUri, fileName)
                } else {
                    tmp.delete()
                }
            } else {
                tmp.delete()
            }
            if (diskWriteCounter.incrementAndGet() % PRUNE_EVERY_N_WRITES == 0) {
                pruneDiskCacheIfNeeded(dir)
            }
        } catch (_: Throwable) {
            // Disk cache is best-effort; ignore I/O issues gracefully
        }
    }

    private fun pruneDiskCacheIfNeeded(dir: File) {
        runCatching {
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".webp") } ?: return
            var totalBytes = files.sumOf { it.length() }
            if (files.size <= DISK_CACHE_MAX_FILES && totalBytes <= DISK_CACHE_MAX_BYTES) return

            val sorted = files.sortedBy { it.lastModified() }
            var remainingCount = sorted.size
            for (f in sorted) {
                if (remainingCount <= DISK_CACHE_TRIM_TARGET_FILES && totalBytes <= DISK_CACHE_TRIM_TARGET_BYTES) {
                    break
                }
                val len = f.length()
                if (f.delete()) {
                    totalBytes -= len
                    remainingCount--
                }
            }
        }
    }

    private fun renderThumbnailIsolated(
        pathOrUri: String,
        pageIndex: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
        bitmapConfig: Bitmap.Config
    ): Bitmap? {
        var workingBmp: Bitmap? = null
        return try {
            val pfd = openPfd(pathOrUri) ?: return null
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return null
                    renderer.openPage(pageIndex).use { page ->
                        val pageW = page.width.toFloat().coerceAtLeast(1f)
                        val pageH = page.height.toFloat().coerceAtLeast(1f)
                        val w = targetWidthPx.coerceIn(64, 240)
                        val h = targetHeightPx.coerceIn(64, 320)

                        // PdfRenderer requires ARGB_8888. Render directly at the small fixed card
                        // pixel size with top-anchored scale-to-fill so titles stay crisp & centered.
                        val renderBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        workingBmp = renderBmp
                        renderBmp.eraseColor(Color.WHITE)

                        val scale = max(w.toFloat() / pageW, h.toFloat() / pageH)
                        val dx = (w.toFloat() - pageW * scale) * 0.5f
                        val matrix = Matrix().apply {
                            setScale(scale, scale)
                            postTranslate(dx, 0f)
                        }
                        page.render(renderBmp, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        val finalBmp = if (bitmapConfig == Bitmap.Config.RGB_565) {
                            val compact = renderBmp.copy(Bitmap.Config.RGB_565, false)
                            if (compact != null) {
                                renderBmp.recycle()
                                workingBmp = null
                                compact
                            } else {
                                workingBmp = null
                                renderBmp
                            }
                        } else {
                            workingBmp = null
                            renderBmp
                        }
                        finalBmp
                    }
                }
            }
        } catch (_: OutOfMemoryError) {
            workingBmp?.recycle()
            memoryCache.trimToSize((memoryCache.maxSize() / 3).coerceAtLeast(1))
            null
        } catch (_: SecurityException) {
            workingBmp?.recycle()
            null
        } catch (_: Throwable) {
            workingBmp?.recycle()
            null
        } finally {
            workingBmp?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    private fun obtainRendererLocked(pathOrUri: String): PdfRenderer? {
        val gen = cacheGeneration.get()
        val wasInvalidated = invalidatedPaths.remove(pathOrUri)
        val existing = activeRenderer
        if (existing != null && !wasInvalidated && existing.pathOrUri == pathOrUri && existing.generation == gen) {
            return existing.renderer
        }
        closeActiveRenderer()
        val pfd = openPfd(pathOrUri) ?: return null
        return try {
            val renderer = PdfRenderer(pfd)
            activeRenderer = ActiveRenderer(pathOrUri, gen, pfd, renderer)
            renderer
        } catch (t: Throwable) {
            runCatching { pfd.close() }
            throw t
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
        var workingBmp: Bitmap? = null
        try {
            val renderer = obtainRendererLocked(pathOrUri) ?: return@withLock null
            if (pageIndex !in 0 until renderer.pageCount) return@withLock null
            renderer.openPage(pageIndex).use { page ->
                val w = targetWidthPx.coerceIn(120, 2200)
                val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                val h = (w * ratio).roundToInt().coerceIn(120, 3200)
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
        } catch (_: OutOfMemoryError) {
            workingBmp?.recycle()
            closeActiveRenderer()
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
            closeActiveRenderer()
            null
        } catch (_: Throwable) {
            workingBmp?.recycle()
            closeActiveRenderer()
            null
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
                    var returnedSame = false
                    try {
                        renderBmp.eraseColor(Color.WHITE)
                        page.render(renderBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        if (nightMode) {
                            applyNightInversion(renderBmp, bitmapConfig)
                        } else {
                            renderBmp.copy(Bitmap.Config.RGB_565, false) ?: run {
                                returnedSame = true
                                renderBmp
                            }
                        }
                    } finally {
                        if (!returnedSame && !renderBmp.isRecycled) {
                            renderBmp.recycle()
                        }
                    }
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
        Canvas(out).drawBitmap(source, 0f, 0f, nightInvertPaint)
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
