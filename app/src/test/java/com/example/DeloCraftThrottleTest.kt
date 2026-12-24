package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DeloCraftDatabase
import com.example.data.local.PdfDocumentEntity
import com.example.data.local.StorageHelper
import com.example.domain.model.ConversionConfig
import com.example.domain.model.ImageEditConfig
import com.example.domain.model.PerformanceMode
import com.example.domain.model.WorkspaceImage
import com.example.engine.DevicePerformanceProfile
import com.example.engine.ImageProcessingEngine
import com.example.engine.PaperWatermarkEngine
import com.example.engine.PdfGeneratorEngine
import com.example.engine.PdfRenderCache
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeloCraftThrottleTest {

    private lateinit var context: Context
    private lateinit var storageHelper: StorageHelper
    private lateinit var imageEngine: ImageProcessingEngine
    private lateinit var watermarkEngine: PaperWatermarkEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        storageHelper = StorageHelper(context)
        imageEngine = ImageProcessingEngine(context)
        watermarkEngine = PaperWatermarkEngine(context, storageHelper)
    }

    private fun createTempJpg(name: String, width: Int = 240, height: Int = 320, color: Int = Color.rgb(220, 230, 245)): File {
        val file = File(storageHelper.tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
        bmp.recycle()
        return file
    }

    private fun createTempPdf(name: String, pageCount: Int = 1): File {
        val file = File(storageHelper.tempDir, name)
        PDDocument().use { pd ->
            repeat(pageCount) { pd.addPage(PDPage()) }
            pd.save(file)
        }
        return file
    }

    private fun percentileMs(samplesNs: List<Long>, p: Double): Double {
        if (samplesNs.isEmpty()) return 0.0
        val sorted = samplesNs.sorted()
        val idx = (ceil(sorted.size * p).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[idx] / 1_000_000.0
    }

    @Test
    fun throttle_performanceProfiles_scaleDownUnderBudgetAndLowRam() {
        val lowRam = DevicePerformanceProfile.fromMetrics(
            mode = PerformanceMode.AUTO,
            isLowRamDevice = true,
            memoryClassMb = 128,
            cpuCores = 2
        )
        val forcedLite = DevicePerformanceProfile.fromMetrics(
            mode = PerformanceMode.LITE,
            isLowRamDevice = false,
            memoryClassMb = 512,
            cpuCores = 8
        )
        val standard = DevicePerformanceProfile.fromMetrics(
            mode = PerformanceMode.AUTO,
            isLowRamDevice = false,
            memoryClassMb = 512,
            cpuCores = 8
        )
        val forcedBalanced = DevicePerformanceProfile.fromMetrics(
            mode = PerformanceMode.BALANCED,
            isLowRamDevice = true,
            memoryClassMb = 128,
            cpuCores = 2
        )

        assertTrue(lowRam.isBudgetTier)
        assertTrue(forcedLite.isBudgetTier)
        assertTrue(!standard.isBudgetTier)
        assertTrue(!forcedBalanced.isBudgetTier)

        assertEquals(1, lowRam.maxParallelWorkers)
        assertEquals(4, standard.maxParallelWorkers)
        assertTrue(lowRam.thumbnailWidthPx < standard.thumbnailWidthPx)
        assertTrue(lowRam.maxReaderPageWidthPx < standard.maxReaderPageWidthPx)
        assertTrue(lowRam.maxExportLongEdgeCapPx < standard.maxExportLongEdgeCapPx)
        assertTrue(lowRam.useTempFileOnlyForPdfBox)
        assertTrue(!standard.useTempFileOnlyForPdfBox)
        assertEquals(Bitmap.Config.RGB_565, lowRam.readerBitmapConfig)
        assertEquals(Bitmap.Config.ARGB_8888, standard.readerBitmapConfig)
        assertTrue(lowRam.coilMemoryCachePercent < standard.coilMemoryCachePercent)
        assertTrue(lowRam.coilDiskCacheBytes < standard.coilDiskCacheBytes)
        assertTrue(lowRam.reducedGlassEffects)
        assertTrue(!standard.reducedGlassEffects)
        assertTrue(lowRam.navTransitionDurationMs <= standard.navTransitionDurationMs)
        println(
            "THROTTLE[Profiles] budget=${lowRam.thumbnailCacheMaxKb}KB/${lowRam.maxParallelWorkers}w " +
                "std=${standard.thumbnailCacheMaxKb}KB/${standard.maxParallelWorkers}w"
        )
    }

    @Test
    @Suppress("DEPRECATION")
    fun throttle_trimMemory_preservesWarmThumbsOnUiHiddenAndClearsOnCritical() = runBlocking {
        val cache = PdfRenderCache(
            context = context,
            performanceProfile = DevicePerformanceProfile.fromMetrics(
                mode = PerformanceMode.BALANCED,
                isLowRamDevice = false,
                memoryClassMb = 256,
                cpuCores = 4
            )
        )
        // Warm L1 cache through real disk thumbnail loader path
        val pdf = createTempPdf("trim_test.pdf", pageCount = 1)
        val thumbBitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.RGB_565).apply { eraseColor(Color.LTGRAY) }
        val key = "${pdf.absolutePath}|${pdf.lastModified()}|${pdf.length()}|0|120x160|${cache.performanceProfile.thumbnailBitmapConfig.name}"
        val diskHash = PdfRenderCache.sha256Hex(key)
        val diskDir = File(context.cacheDir, "pdf_thumbs").apply { mkdirs() }
        val diskFile = File(diskDir, "$diskHash.webp")
        FileOutputStream(diskFile).use { out ->
            thumbBitmap.compress(Bitmap.CompressFormat.WEBP, 80, out)
        }
        thumbBitmap.recycle()

        val loaded = cache.loadDiskThumbnail(
            pathOrUri = pdf.absolutePath,
            pageIndex = 0,
            targetWidthPx = 120,
            lastModified = pdf.lastModified(),
            fileSizeBytes = pdf.length(),
            targetHeightPx = 160
        )
        assertNotNull("Expected warm L1 thumbnail loaded from L2 disk cache", loaded)

        // Switching apps sends TRIM_MEMORY_UI_HIDDEN (20) — MUST keep warm thumbnails in L1
        cache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        val afterUiHidden = cache.getCachedThumbnail(
            pathOrUri = pdf.absolutePath,
            pageIndex = 0,
            targetWidthPx = 120,
            lastModified = pdf.lastModified(),
            fileSizeBytes = pdf.length(),
            targetHeightPx = 160
        )
        assertNotNull(
            "TRIM_MEMORY_UI_HIDDEN (20) wiped warm thumbnails — causes flicker on app resume!",
            afterUiHidden
        )

        // Background (40) should also keep warm thumbnails
        cache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        val afterBackground = cache.getCachedThumbnail(
            pathOrUri = pdf.absolutePath,
            pageIndex = 0,
            targetWidthPx = 120,
            lastModified = pdf.lastModified(),
            fileSizeBytes = pdf.length(),
            targetHeightPx = 160
        )
        assertNotNull("TRIM_MEMORY_BACKGROUND (40) wiped warm thumbnails!", afterBackground)

        // TRIM_MEMORY_RUNNING_CRITICAL (15) MUST clear everything
        cache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertEquals(0L, cache.cacheSizeBytes())

        // Re-warm and verify TRIM_MEMORY_COMPLETE (80) clears everything
        val reloaded = cache.loadDiskThumbnail(
            pathOrUri = pdf.absolutePath,
            pageIndex = 0,
            targetWidthPx = 120,
            lastModified = pdf.lastModified(),
            fileSizeBytes = pdf.length(),
            targetHeightPx = 160
        )
        assertNotNull(reloaded)
        cache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        assertEquals(0L, cache.cacheSizeBytes())

        diskFile.delete()
        pdf.delete()
        println("THROTTLE[TrimMemory] UI_HIDDEN/BACKGROUND kept warm thumbs; CRITICAL/COMPLETE cleared L1")
    }

    @Test
    @Suppress("DEPRECATION")
    fun throttle_renderCache_concurrentStormAndRapidCancellation() = runBlocking {
        val budgetProfile = DevicePerformanceProfile.fromMetrics(
            mode = PerformanceMode.LITE,
            isLowRamDevice = true,
            memoryClassMb = 128,
            cpuCores = 2
        )
        val cache = PdfRenderCache(context = context, performanceProfile = budgetProfile)
        val files = (0 until 20).map { createTempPdf("storm_$it.pdf", pageCount = 1) }

        val startNs = System.nanoTime()
        withTimeout(30_000L) {
            // 200 concurrent requests across 20 files (10x contention per key)
            val jobs = (0 until 200).map { i ->
                val f = files[i % files.size]
                async(Dispatchers.Default) {
                    cache.renderThumbnail(
                        pathOrUri = f.absolutePath,
                        pageIndex = 0,
                        targetWidthPx = 120,
                        lastModified = f.lastModified(),
                        fileSizeBytes = f.length(),
                        targetHeightPx = 160
                    )
                }
            }
            jobs.awaitAll()

            // Rapid fling cancellation storm: start 120, cancel first 100 immediately
            val flingJobs = (0 until 120).map { i ->
                val f = files[i % files.size]
                launch(Dispatchers.Default) {
                    try {
                        cache.renderThumbnail(
                            pathOrUri = f.absolutePath,
                            pageIndex = 0,
                            targetWidthPx = 120,
                            lastModified = f.lastModified(),
                            fileSizeBytes = f.length(),
                            targetHeightPx = 160
                        )
                    } catch (_: CancellationException) {
                        // expected under rapid scroll cancel
                    }
                }
            }
            delay(5)
            flingJobs.take(100).forEach { it.cancel() }
            flingJobs.forEach { it.join() }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        assertTrue(
            "Cache exceeded budget: ${cache.cacheSizeBytes()} > ${cache.cacheMaxBytes()}",
            cache.cacheSizeBytes() <= cache.cacheMaxBytes()
        )
        files.forEach { it.delete() }
        cache.clearAll()
        println("THROTTLE[RenderStorm] 200 concurrent + 120 fling-cancel completed in %.1f ms".format(elapsedMs))
    }

    @Test
    @Suppress("DEPRECATION")
    fun throttle_pdfGeneration_underLiteProfileAndMidRunMemoryTrim() = runBlocking {
        val liteProfile = DevicePerformanceProfile.fromMetrics(
            mode = PerformanceMode.LITE,
            isLowRamDevice = true,
            memoryClassMb = 128,
            cpuCores = 2
        )
        val cache = PdfRenderCache(context = context, performanceProfile = liteProfile)
        val generator = PdfGeneratorEngine(
            imageEngine = imageEngine,
            storageHelper = storageHelper,
            watermarkEngine = watermarkEngine,
            performanceProfileProvider = { liteProfile }
        )

        val imageCount = 100
        val baseImg = createTempJpg("throttle_src.jpg", width = 300, height = 400)
        val images = (0 until imageCount).map { i ->
            WorkspaceImage(
                id = "t_$i",
                sourcePath = baseImg.absolutePath,
                displayName = "page_$i.jpg",
                sizeBytes = baseImg.length(),
                dateAddedMs = 1_700_000_000_000L + i,
                editConfig = ImageEditConfig()
            )
        }

        val lastProgress = AtomicInteger(0)
        val trimCount = AtomicInteger(0)
        val startNs = System.nanoTime()
        val result = generator.generatePdf(
            images = images,
            config = ConversionConfig(fileName = "throttle_100_pages")
        ) { current, total ->
            assertEquals(imageCount, total)
            assertTrue("Progress went backwards: $current < ${lastProgress.get()}", current >= lastProgress.get())
            lastProgress.set(current)
            if (current % 10 == 0) {
                cache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
                trimCount.incrementAndGet()
            } else if (current % 15 == 0) {
                cache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
                trimCount.incrementAndGet()
            }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        assertTrue("Expected success, got ${result.exceptionOrNull()}", result.isSuccess)
        val generated = result.getOrThrow()
        assertEquals(imageCount, generated.pageCount)
        assertTrue(generated.fileSizeBytes > 0L)
        assertTrue("Expected mid-run memory trims to fire", trimCount.get() >= 10)

        val materialized = storageHelper.materializeToTempFile(generated.contentUri ?: generated.filePath)
        assertNotNull(materialized)
        PDDocument.load(materialized).use { pd ->
            assertEquals(imageCount, pd.numberOfPages)
        }
        materialized?.delete()
        baseImg.delete()
        println(
            "THROTTLE[PdfGen100] 100 images under Lite(128MB/2-core) + ${trimCount.get()} mid-run trims " +
                "in %.1f ms (%.1f KB output)".format(elapsedMs, generated.fileSizeBytes / 1024.0)
        )
    }

    @Test
    fun throttle_databaseChurn_concurrentWritesAndQueries() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, DeloCraftDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.pdfDocumentDao()
        try {
            val seed = (1..200).map { i ->
                PdfDocumentEntity(
                    filePath = "/tmp/doc_$i.pdf",
                    contentUri = null,
                    displayName = "Document_$i.pdf",
                    fileSizeBytes = i * 1024L,
                    pageCount = (i % 50) + 1,
                    createdAt = 1_700_000_000_000L + i,
                    modifiedAt = 1_700_000_000_000L + i,
                    isCreatedByApp = i % 2 == 0,
                    isPasswordProtected = false,
                    isCorrupted = false,
                    thumbnailKey = "key_$i"
                )
            }
            dao.insertAllIgnore(seed)

            val latenciesNs = ConcurrentLinkedQueue<Long>()
            val startNs = System.nanoTime()
            val ops = (1..200).map { i ->
                async(Dispatchers.IO) {
                    val t0 = System.nanoTime()
                    if (i % 3 == 0) {
                        dao.setFavorite(i.toLong(), true)
                    } else if (i % 3 == 1) {
                        dao.updateLastReadPage(i.toLong(), i % 10, System.currentTimeMillis())
                    } else {
                        val snap = dao.getAllSnapshot()
                        assertTrue(snap.size >= 200)
                    }
                    latenciesNs.add(System.nanoTime() - t0)
                }
            }
            ops.awaitAll()
            val totalMs = (System.nanoTime() - startNs) / 1_000_000.0
            val samples = latenciesNs.toList()
            val p50 = percentileMs(samples, 0.50)
            val p95 = percentileMs(samples, 0.95)
            val p99 = percentileMs(samples, 0.99)
            val finalSnapshot = dao.getAllSnapshot()
            assertEquals(200, finalSnapshot.size)
            println(
                "THROTTLE[RoomChurn] 200 concurrent ops in %.1f ms (P50=%.2fms P95=%.2fms P99=%.2fms)"
                    .format(totalMs, p50, p95, p99)
            )
        } finally {
            db.close()
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun throttle_frameBudget_l1CacheLookupAndSortFilterLatency() = runBlocking {
        val cache = PdfRenderCache(context = context)
        val pdf = createTempPdf("frame_budget.pdf", pageCount = 1)
        val bmp = Bitmap.createBitmap(120, 160, Bitmap.Config.RGB_565).apply { eraseColor(Color.WHITE) }
        val key = "${pdf.absolutePath}|${pdf.lastModified()}|${pdf.length()}|0|120x160|${cache.performanceProfile.thumbnailBitmapConfig.name}"
        val diskDir = File(context.cacheDir, "pdf_thumbs").apply { mkdirs() }
        val diskFile = File(diskDir, "${PdfRenderCache.sha256Hex(key)}.webp")
        FileOutputStream(diskFile).use { out -> bmp.compress(Bitmap.CompressFormat.WEBP, 80, out) }
        bmp.recycle()
        assertNotNull(
            cache.loadDiskThumbnail(pdf.absolutePath, 0, 120, pdf.lastModified(), pdf.length(), 160)
        )

        // Benchmark 5,000 synchronous L1 lookups (Compose composition hot path)
        val lookupSamples = ArrayList<Long>(5_000)
        repeat(5_000) {
            val t0 = System.nanoTime()
            val hit = cache.getCachedThumbnail(pdf.absolutePath, 0, 120, pdf.lastModified(), pdf.length(), 160)
            lookupSamples.add(System.nanoTime() - t0)
            assertNotNull(hit)
        }
        val lookupP95Ms = percentileMs(lookupSamples, 0.95)
        val lookupP99Ms = percentileMs(lookupSamples, 0.99)
        assertTrue("L1 lookup P95 too slow: ${lookupP95Ms}ms", lookupP95Ms < 2.0)

        // Benchmark 200 filter+sort passes over 1,000 items
        val docs = (1..1_000).map { i ->
            PdfDocumentEntity(
                id = i.toLong(),
                filePath = "/storage/doc_$i.pdf",
                contentUri = null,
                displayName = if (i % 7 == 0) "Invoice_2026_$i.pdf" else "Report_$i.pdf",
                fileSizeBytes = (i * 4096L) % 50_000_000L,
                pageCount = (i % 120) + 1,
                createdAt = 1_700_000_000_000L + i,
                modifiedAt = 1_700_000_000_000L + (1_000 - i),
                isCreatedByApp = i % 3 == 0,
                isPasswordProtected = false,
                isCorrupted = false,
                thumbnailKey = "k_$i"
            )
        }
        val sortSamples = ArrayList<Long>(200)
        repeat(200) {
            val t0 = System.nanoTime()
            val filtered = docs.filter { it.displayName.contains("invoice", ignoreCase = true) }
                .sortedByDescending { it.modifiedAt }
            sortSamples.add(System.nanoTime() - t0)
            assertEquals(142, filtered.size)
        }
        val sortP95Ms = percentileMs(sortSamples, 0.95)
        val sortP99Ms = percentileMs(sortSamples, 0.99)
        assertTrue("Filter+sort P95 exceeded 16ms frame budget: ${sortP95Ms}ms", sortP95Ms < 16.0)

        diskFile.delete()
        pdf.delete()
        println(
            "THROTTLE[FrameBudget] L1_5k(P95=%.4fms P99=%.4fms) FilterSort_1k(P95=%.2fms P99=%.2fms)"
                .format(lookupP95Ms, lookupP99Ms, sortP95Ms, sortP99Ms)
        )
    }
}
