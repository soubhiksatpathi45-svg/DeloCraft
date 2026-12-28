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
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Two-tier, memory-safe, hardware-profile-tuned PDF cache and thread-safe PdfRenderer wrapper.
 * - L1: In-memory LRU bitmap cache sized to ~10-13% of max heap for instant, zero-flicker binding.
 * - L2: Atomic persistent compressed WebP disk cache under cacheDir/pdf_thumbs with true LRU pruning.
 * - Negative cache prevents retrying corrupted/locked/deleted PDFs on every scroll pass.
 * - Deduplicates concurrent thumbnail requests via ConcurrentHashMap<String, Deferred<Bitmap?>>
 *   running on a bounded background dispatcher (max 2 parallel native PdfRenderer jobs).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PdfRenderCache(
    private val context: Context,
    @Volatile var performanceProfile: DevicePerformanceProfile = DevicePerformanceProfile.detect(context)
) {

    companion object {
        private const val TAG = "PdfRenderCache"
        const val LIST_THUMB_WIDTH_PX = 240
        const val LIST_THUMB_HEIGHT_PX = 320
        const val GRID_THUMB_WIDTH_PX = 360
        const val GRID_THUMB_HEIGHT_PX = 480
        private const val MAX_THUMB_WIDTH_PX = 400
        private const val MAX_THUMB_HEIGHT_PX = 534
        private const val DISK_CACHE_DIR_NAME = "pdf_thumbs"
        private const val DISK_CACHE_MAX_BYTES = 96L * 1024L * 1024L
        private const val DISK_CACHE_TRIM_TARGET_BYTES = 72L * 1024L * 1024L
        private const val DISK_CACHE_MAX_FILES = 900
        private const val DISK_CACHE_TRIM_TARGET_FILES = 700
        private const val PRUNE_EVERY_N_WRITES = 40
        private const val STALE_TMP_AGE_MS = 5L * 60L * 1000L
        private const val WEBP_QUALITY = 90
        private const val MAX_FAILED_CACHE_ENTRIES = 512

        /**
         * Deterministic SHA-256 base thumbnail key stored in Room metadata.
         * Automatically invalidates whenever path/URI, lastModified, or fileSize changes.
         */
        fun computeBaseThumbnailKey(
            pathOrUri: String,
            lastModified: Long,
            fileSizeBytes: Long
        ): String = sha256Hex("$pathOrUri|$lastModified|$fileSizeBytes")

        internal fun buildThumbnailCacheKey(
            pathOrUri: String,
            lastModified: Long,
            fileSizeBytes: Long,
            pageIndex: Int,
            widthPx: Int,
            heightPx: Int,
            configName: String
        ): String = sha256Hex("$pathOrUri|$lastModified|$fileSizeBytes|$pageIndex|${widthPx}x${heightPx}|$configName")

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

    private class InFlightThumb(
        val deferred: Deferred<Bitmap?>,
        val waiters: AtomicInteger = AtomicInteger(0)
    )

    private var thumbMaxSizeKb: Int = computeThumbCacheMaxKb(performanceProfile)
    private var pageMaxSizeKb: Int = computePageCacheMaxKb(performanceProfile)

    // Dedicated L1 cache strictly for tiny Home/Files thumbnails so large reader pages NEVER evict them.
    private val thumbMemoryCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(thumbMaxSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    // Dedicated L1 cache for large PDF reader pages.
    private val pageMemoryCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(pageMaxSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    // Three isolated lanes so fast L2 disk hits NEVER wait behind slow native PdfRenderer or WebP writes.
    private val diskReadDispatcher = Dispatchers.IO.limitedParallelism(2)
    private val nativeRenderDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val diskWriteDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val nativeRenderScope = CoroutineScope(SupervisorJob() + nativeRenderDispatcher)
    private val diskWriteScope = CoroutineScope(SupervisorJob() + diskWriteDispatcher)

    private val diskCacheDir: File by lazy { File(context.cacheDir, DISK_CACHE_DIR_NAME) }
    private val diskHashCache = ConcurrentHashMap<String, String>()
    private val keysByPath = ConcurrentHashMap<String, MutableSet<String>>()
    private val diskFilesByPath = ConcurrentHashMap<String, MutableSet<String>>()
    private val failedKeys = ConcurrentHashMap<String, Long>()
    private val inFlightThumbs = ConcurrentHashMap<String, InFlightThumb>()
    private val diskWriteCounter = AtomicInteger(0)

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

    private fun computeThumbCacheMaxKb(profile: DevicePerformanceProfile): Int {
        val total = profile.thumbnailCacheMaxKb.coerceAtLeast(6 * 1024)
        return if (profile.isBudgetTier) {
            (total * 0.55f).roundToInt().coerceIn(5 * 1024, 12 * 1024)
        } else {
            (total * 0.40f).roundToInt().coerceIn(10 * 1024, 24 * 1024)
        }
    }

    private fun computePageCacheMaxKb(profile: DevicePerformanceProfile): Int {
        val total = profile.thumbnailCacheMaxKb.coerceAtLeast(10 * 1024)
        val thumb = computeThumbCacheMaxKb(profile)
        return (total - thumb).coerceAtLeast(8 * 1024)
    }

    fun updateProfile(profile: DevicePerformanceProfile) {
        performanceProfile = profile
        thumbMaxSizeKb = computeThumbCacheMaxKb(profile)
        pageMaxSizeKb = computePageCacheMaxKb(profile)
        thumbMemoryCache.resize(thumbMaxSizeKb)
        pageMemoryCache.resize(pageMaxSizeKb)
    }

    fun cacheSizeBytes(): Long = (thumbMemoryCache.size().toLong() + pageMemoryCache.size().toLong()) * 1024L

    fun cacheMaxBytes(): Long = (thumbMaxSizeKb.toLong() + pageMaxSizeKb.toLong()) * 1024L

    fun clearAll() {
        cacheGeneration.incrementAndGet()
        invalidatedPaths.clear()
        failedKeys.clear()
        keysByPath.clear()
        diskHashCache.clear()
        thumbMemoryCache.evictAll()
        pageMemoryCache.evictAll()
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
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                clearAll()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                pageMemoryCache.trimToSize((pageMemoryCache.maxSize() / 4).coerceAtLeast(1))
                thumbMemoryCache.trimToSize((thumbMemoryCache.maxSize() / 2).coerceAtLeast(1))
                tryCloseActiveRendererIfIdle()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                pageMemoryCache.trimToSize((pageMemoryCache.maxSize() / 2).coerceAtLeast(1))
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

    private fun resolveThumbDimensions(targetWidthPx: Int, targetHeightPx: Int): Pair<Int, Int> {
        val profile = performanceProfile
        val maxW = profile.thumbnailWidthPx.coerceIn(120, MAX_THUMB_WIDTH_PX)
        val effectiveW = targetWidthPx.coerceIn(64, maxW)
        val effectiveH = if (targetHeightPx > 0) {
            val aspectRatio = targetHeightPx.toFloat() / targetWidthPx.coerceAtLeast(1).toFloat()
            val scaledH = if (effectiveW < targetWidthPx) (effectiveW * aspectRatio).roundToInt() else targetHeightPx
            scaledH.coerceIn(64, MAX_THUMB_HEIGHT_PX)
        } else {
            (effectiveW * 4f / 3f).roundToInt().coerceIn(64, MAX_THUMB_HEIGHT_PX)
        }
        return effectiveW to effectiveH
    }

    private fun buildMemoryThumbKey(
        pathOrUri: String,
        lastModified: Long,
        fileSizeBytes: Long,
        pageIndex: Int,
        widthPx: Int,
        heightPx: Int,
        configName: String
    ): String = "$pathOrUri|$lastModified|$fileSizeBytes|$pageIndex|${widthPx}x${heightPx}|$configName"

    private fun resolveDiskHash(memoryKey: String): String {
        diskHashCache[memoryKey]?.let { return it }
        if (diskHashCache.size > 1024) {
            diskHashCache.clear()
        }
        val hash = sha256Hex(memoryKey)
        diskHashCache[memoryKey] = hash
        return hash
    }

    /**
     * Synchronous L1 memory-cache lookup ONLY. Safe to call during Compose composition
     * with zero disk reads, zero SHA-256 hashing, and zero native calls.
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
        val (effectiveW, effectiveH) = resolveThumbDimensions(targetWidthPx, targetHeightPx)
        val key = buildMemoryThumbKey(
            pathOrUri = pathOrUri,
            lastModified = lastModified,
            fileSizeBytes = fileSizeBytes,
            pageIndex = pageIndex,
            widthPx = effectiveW,
            heightPx = effectiveH,
            configName = profile.thumbnailBitmapConfig.name
        )
        return thumbMemoryCache.get(key)?.takeIf { !it.isRecycled }
    }

    /**
     * Fast L2 persistent disk cache check on its own isolated diskReadDispatcher.
     * NEVER blocked by slow native PdfRenderer renders or background WebP writes.
     */
    suspend fun loadDiskThumbnail(
        pathOrUri: String,
        pageIndex: Int = 0,
        targetWidthPx: Int = LIST_THUMB_WIDTH_PX,
        lastModified: Long = 0L,
        fileSizeBytes: Long = 0L,
        targetHeightPx: Int = LIST_THUMB_HEIGHT_PX
    ): Bitmap? = withContext(diskReadDispatcher) {
        currentCoroutineContext().ensureActive()
        val profile = performanceProfile
        val (effectiveW, effectiveH) = resolveThumbDimensions(targetWidthPx, targetHeightPx)
        val key = buildMemoryThumbKey(
            pathOrUri = pathOrUri,
            lastModified = lastModified,
            fileSizeBytes = fileSizeBytes,
            pageIndex = pageIndex,
            widthPx = effectiveW,
            heightPx = effectiveH,
            configName = profile.thumbnailBitmapConfig.name
        )
        thumbMemoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        if (SecurityCryptoEngine.isSensitiveTempPath(pathOrUri)) return@withContext null
        if (failedKeys.containsKey(key)) return@withContext null

        val diskName = "${resolveDiskHash(key)}.webp"
        val diskBmp = readDiskThumbnail(diskName) ?: return@withContext null
        trackKeyForPath(pathOrUri, key)
        trackDiskFile(pathOrUri, diskName)
        thumbMemoryCache.put(key, diskBmp)
        diskBmp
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
        return pageMemoryCache.get(key)?.takeIf { !it.isRecycled }
    }

    /**
     * Two-tier deduplicated thumbnail load with ref-counted cancellation so scrolled-away
     * items never queue up stale native PdfRenderer renders.
     * Order: L1 Memory -> Negative Cache -> L2 Disk (isolated lane) -> Serialized PdfRenderer -> async L2 write.
     */
    suspend fun renderThumbnail(
        pathOrUri: String,
        pageIndex: Int = 0,
        targetWidthPx: Int = LIST_THUMB_WIDTH_PX,
        lastModified: Long = 0L,
        fileSizeBytes: Long = 0L,
        targetHeightPx: Int = LIST_THUMB_HEIGHT_PX
    ): Bitmap? {
        currentCoroutineContext().ensureActive()
        val profile = performanceProfile
        val (effectiveW, effectiveH) = resolveThumbDimensions(targetWidthPx, targetHeightPx)
        val config = profile.thumbnailBitmapConfig
        val key = buildMemoryThumbKey(
            pathOrUri = pathOrUri,
            lastModified = lastModified,
            fileSizeBytes = fileSizeBytes,
            pageIndex = pageIndex,
            widthPx = effectiveW,
            heightPx = effectiveH,
            configName = config.name
        )

        // L1 fast hit (before touching map or coroutine scheduler)
        thumbMemoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        if (failedKeys.containsKey(key)) return null

        val isSensitive = SecurityCryptoEngine.isSensitiveTempPath(pathOrUri)
        val diskName = "${resolveDiskHash(key)}.webp"
        if (!isSensitive) {
            val diskHit = withContext(diskReadDispatcher) {
                currentCoroutineContext().ensureActive()
                readDiskThumbnail(diskName)
            }
            if (diskHit != null) {
                trackKeyForPath(pathOrUri, key)
                trackDiskFile(pathOrUri, diskName)
                thumbMemoryCache.put(key, diskHit)
                return diskHit
            }
        }

        val entry = inFlightThumbs.compute(key) { _, existing ->
            val current = existing?.takeIf { !it.deferred.isCancelled }
            if (current != null) {
                current.waiters.incrementAndGet()
                current
            } else {
                lateinit var created: InFlightThumb
                val deferred = nativeRenderScope.async(start = CoroutineStart.LAZY) {
                    try {
                        currentCoroutineContext().ensureActive()
                        thumbMemoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return@async it }
                        val rendered = renderThumbnailIsolated(
                            pathOrUri = pathOrUri,
                            pageIndex = pageIndex,
                            targetWidthPx = effectiveW,
                            targetHeightPx = effectiveH,
                            bitmapConfig = config
                        )
                        if (rendered != null) {
                            trackKeyForPath(pathOrUri, key)
                            thumbMemoryCache.put(key, rendered)
                            // Never persist decrypted temp PDF pages to the unencrypted disk cache.
                            if (!isSensitive) {
                                diskWriteScope.launch {
                                    writeDiskThumbnailAtomic(pathOrUri, diskName, rendered)
                                }
                            }
                            rendered
                        } else {
                            trackKeyForPath(pathOrUri, key)
                            recordFailedKey(key)
                            null
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } finally {
                        inFlightThumbs.remove(key, created)
                    }
                }
                created = InFlightThumb(deferred, AtomicInteger(1))
                created
            }
        } ?: return null

        return try {
            entry.deferred.await()
        } catch (ce: CancellationException) {
            if (entry.waiters.decrementAndGet() <= 0) {
                inFlightThumbs.remove(key, entry)
                entry.deferred.cancel()
            }
            throw ce
        }
    }

    suspend fun renderPage(
        pathOrUri: String,
        pageIndex: Int,
        targetWidthPx: Int,
        nightMode: Boolean
    ): Bitmap? = withContext(nativeRenderDispatcher) {
        currentCoroutineContext().ensureActive()
        val profile = performanceProfile
        val effectiveW = targetWidthPx.coerceIn(180, profile.maxReaderPageWidthPx)
        val config = profile.readerBitmapConfig
        val key = "page|$pathOrUri|$pageIndex|$effectiveW|$nightMode|${config.name}"
        pageMemoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val bmp = renderPageInternal(
            pathOrUri = pathOrUri,
            pageIndex = pageIndex,
            targetWidthPx = effectiveW,
            nightMode = nightMode,
            bitmapConfig = config
        )
        if (bmp != null) {
            trackKeyForPath(pathOrUri, key)
            pageMemoryCache.put(key, bmp)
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
        prefetchJob = scope.launch(nativeRenderDispatcher) {
            for (pageIdx in offsets) {
                if (!currentCoroutineContext().isActive) return@launch
                val key = "page|$pathOrUri|$pageIdx|$effectiveW|$nightMode|${config.name}"
                val cached = pageMemoryCache.get(key)?.takeIf { !it.isRecycled }
                if (cached != null) continue
                val bmp = renderPageInternal(
                    pathOrUri = pathOrUri,
                    pageIndex = pageIdx,
                    targetWidthPx = effectiveW,
                    nightMode = nightMode,
                    bitmapConfig = config
                )
                if (bmp != null) {
                    trackKeyForPath(pathOrUri, key)
                    pageMemoryCache.put(key, bmp)
                }
            }
        }
    }

    fun invalidateForDocument(pathOrUri: String) {
        invalidatedPaths.add(pathOrUri)
        val trackedKeys = keysByPath.remove(pathOrUri)
        if (!trackedKeys.isNullOrEmpty()) {
            for (k in trackedKeys) {
                thumbMemoryCache.remove(k)
                pageMemoryCache.remove(k)
                diskHashCache.remove(k)
                failedKeys.remove(k)
            }
        }
        val trackedDiskFiles = diskFilesByPath.remove(pathOrUri)
        if (!trackedDiskFiles.isNullOrEmpty()) {
            diskWriteScope.launch {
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

    private fun trackKeyForPath(pathOrUri: String, key: String) {
        val set = keysByPath.computeIfAbsent(pathOrUri) { ConcurrentHashMap.newKeySet() }
        set.add(key)
    }

    private fun trackDiskFile(pathOrUri: String, fileName: String) {
        val set = diskFilesByPath.computeIfAbsent(pathOrUri) { ConcurrentHashMap.newKeySet() }
        set.add(fileName)
    }

    private fun recordFailedKey(key: String) {
        if (failedKeys.size >= MAX_FAILED_CACHE_ENTRIES) {
            val cutoff = failedKeys.entries.sortedBy { it.value }.take(MAX_FAILED_CACHE_ENTRIES / 4)
            cutoff.forEach { failedKeys.remove(it.key) }
        }
        failedKeys[key] = System.currentTimeMillis()
    }

    private fun readDiskThumbnail(fileName: String): Bitmap? {
        return try {
            val file = File(diskCacheDir, fileName)
            if (!file.exists() || file.length() <= 0L) return null
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = performanceProfile.thumbnailBitmapConfig
                inMutable = false
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (decoded == null) {
                runCatching { file.delete() }
            }
            decoded
        } catch (_: OutOfMemoryError) {
            pageMemoryCache.trimToSize((pageMemoryCache.maxSize() / 3).coerceAtLeast(1))
            thumbMemoryCache.trimToSize((thumbMemoryCache.maxSize() / 2).coerceAtLeast(1))
            null
        } catch (io: IOException) {
            Log.w(TAG, "Disk thumbnail read failed: $fileName", io)
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Corrupted disk thumbnail deleted: $fileName", e)
            runCatching { File(diskCacheDir, fileName).delete() }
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
                val moved = tmp.renameTo(target) || runCatching {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                    target.exists() && target.length() > 0L
                }.getOrDefault(false)
                if (moved) {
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
        } catch (io: IOException) {
            Log.w(TAG, "Disk thumbnail write failed: $fileName", io)
        } catch (se: SecurityException) {
            Log.w(TAG, "Disk thumbnail write denied: $fileName", se)
        }
    }

    private fun pruneDiskCacheIfNeeded(dir: File) {
        try {
            val allEntries = dir.listFiles() ?: return
            val now = System.currentTimeMillis()
            for (entry in allEntries) {
                if (entry.isFile && entry.name.endsWith(".tmp") && (now - entry.lastModified()) > STALE_TMP_AGE_MS) {
                    runCatching { entry.delete() }
                }
            }
            val files = allEntries.filter { it.isFile && it.name.endsWith(".webp") }
            var totalBytes = files.sumOf { it.length() }
            val isBudget = performanceProfile.isBudgetTier
            val maxFiles = if (isBudget) 450 else DISK_CACHE_MAX_FILES
            val trimFiles = if (isBudget) 340 else DISK_CACHE_TRIM_TARGET_FILES
            val maxBytes = if (isBudget) 48L * 1024L * 1024L else DISK_CACHE_MAX_BYTES
            val trimBytes = if (isBudget) 36L * 1024L * 1024L else DISK_CACHE_TRIM_TARGET_BYTES
            if (files.size <= maxFiles && totalBytes <= maxBytes) return

            val sorted = files.sortedBy { it.lastModified() }
            var remainingCount = sorted.size
            for (f in sorted) {
                if (remainingCount <= trimFiles && totalBytes <= trimBytes) {
                    break
                }
                val len = f.length()
                if (f.delete()) {
                    totalBytes -= len
                    remainingCount--
                }
            }
        } catch (io: IOException) {
            Log.w(TAG, "Disk thumbnail prune failed", io)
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
                        val w = targetWidthPx.coerceIn(64, MAX_THUMB_WIDTH_PX)
                        val h = targetHeightPx.coerceIn(64, MAX_THUMB_HEIGHT_PX)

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

                        if (bitmapConfig == Bitmap.Config.RGB_565) {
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
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: OutOfMemoryError) {
            pageMemoryCache.trimToSize((pageMemoryCache.maxSize() / 4).coerceAtLeast(1))
            thumbMemoryCache.trimToSize((thumbMemoryCache.maxSize() / 2).coerceAtLeast(1))
            null
        } catch (_: SecurityException) {
            null
        } catch (_: FileNotFoundException) {
            null
        } catch (io: IOException) {
            Log.w(TAG, "Unable to render PDF thumbnail: $pathOrUri", io)
            null
        } catch (iae: IllegalArgumentException) {
            Log.w(TAG, "Invalid PDF page/args for thumbnail: $pathOrUri", iae)
            null
        } catch (le: LinkageError) {
            Log.w(TAG, "PdfRenderer unavailable for thumbnail: $pathOrUri", le)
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
                val pageW = page.width.toFloat().coerceAtLeast(1f)
                val pageH = page.height.toFloat().coerceAtLeast(1f)
                val desiredW = targetWidthPx.coerceIn(120, 2200).toFloat()
                val uniformScale = kotlin.math.min(desiredW / pageW, 3200f / pageH)
                val w = (pageW * uniformScale).roundToInt().coerceIn(120, 2200)
                val h = (pageH * uniformScale).roundToInt().coerceIn(120, 3200)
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: OutOfMemoryError) {
            workingBmp?.recycle()
            closeActiveRenderer()
            pageMemoryCache.evictAll()
            thumbMemoryCache.trimToSize((thumbMemoryCache.maxSize() / 2).coerceAtLeast(1))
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
        } catch (io: IOException) {
            Log.w(TAG, "Unable to render PDF page $pageIndex: $pathOrUri", io)
            workingBmp?.recycle()
            closeActiveRenderer()
            null
        } catch (iae: IllegalArgumentException) {
            Log.w(TAG, "Invalid PDF page $pageIndex: $pathOrUri", iae)
            workingBmp?.recycle()
            closeActiveRenderer()
            null
        } catch (ise: IllegalStateException) {
            Log.w(TAG, "PdfRenderer state error on page $pageIndex: $pathOrUri", ise)
            workingBmp?.recycle()
            closeActiveRenderer()
            null
        } catch (le: LinkageError) {
            Log.w(TAG, "PdfRenderer unavailable on page $pageIndex: $pathOrUri", le)
            workingBmp?.recycle()
            closeActiveRenderer()
            null
        } finally {
            workingBmp?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    private fun renderPageInternalNoLock(
        pathOrUri: String,
        pageIndex: Int,
        targetWidthPx: Int,
        nightMode: Boolean,
        bitmapConfig: Bitmap.Config
    ): Bitmap? {
        return try {
            val pfd = openPfd(pathOrUri) ?: return null
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return null
                    renderer.openPage(pageIndex).use { page ->
                        val pageW = page.width.toFloat().coerceAtLeast(1f)
                        val pageH = page.height.toFloat().coerceAtLeast(1f)
                        val desiredW = targetWidthPx.coerceIn(120, 1280).toFloat()
                        val uniformScale = kotlin.math.min(desiredW / pageW, 1920f / pageH)
                        val w = (pageW * uniformScale).roundToInt().coerceIn(120, 1280)
                        val h = (pageH * uniformScale).roundToInt().coerceIn(120, 1920)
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
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (io: IOException) {
            Log.w(TAG, "OOM retry page render failed: $pathOrUri", io)
            null
        } catch (_: SecurityException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } catch (le: LinkageError) {
            Log.w(TAG, "PdfRenderer unavailable on OOM retry: $pathOrUri", le)
            null
        }
    }

    private fun applyNightInversion(source: Bitmap, outConfig: Bitmap.Config): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, outConfig)
        Canvas(out).drawBitmap(source, 0f, 0f, nightInvertPaint)
        return out
    }

    private fun openPfd(pathOrUri: String): ParcelFileDescriptor? {
        return try {
            if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
                context.contentResolver.openFileDescriptor(Uri.parse(pathOrUri), "r")
            } else {
                val file = File(pathOrUri)
                if (file.exists() && file.canRead() && file.length() > 0L) {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                } else null
            }
        } catch (_: FileNotFoundException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (iae: IllegalArgumentException) {
            Log.w(TAG, "Invalid URI/path for PDF: $pathOrUri", iae)
            null
        }
    }
}
