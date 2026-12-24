package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DeloCraftDatabase
import com.example.data.local.DevicePdfScanner
import com.example.data.local.ScannedPdfInfo
import com.example.data.local.StorageHelper
import com.example.data.repository.PdfRepository
import com.example.domain.model.CompressionTier
import com.example.domain.model.ConversionConfig
import com.example.domain.model.DocumentFilter
import com.example.domain.model.ImageEditConfig
import com.example.domain.model.NormalizedPoint
import com.example.domain.model.NormalizedRect
import com.example.domain.model.PageMarginOption
import com.example.domain.model.PageOrientationOption
import com.example.domain.model.PageSizePreset
import com.example.domain.model.PagesPerSheetConfig
import com.example.domain.model.PagesPerSheetPreset
import com.example.domain.model.PaperWatermarkConfig
import com.example.domain.model.PdfDocument
import com.example.domain.model.PerformanceMode
import com.example.domain.model.ScalingOption
import com.example.domain.model.SheetOrderOption
import com.example.domain.model.WatermarkPageScope
import com.example.domain.model.WatermarkPlacement
import com.example.domain.model.WorkspaceImage
import com.example.engine.DevicePerformanceProfile
import com.example.engine.ImageProcessingEngine
import com.example.engine.OfficeConversionEngine
import com.example.engine.PaperWatermarkEngine
import com.example.engine.PdfEditorEngine
import com.example.engine.PdfGeneratorEngine
import com.example.engine.PdfRenderCache
import com.example.engine.SocialLinkHelper
import com.example.engine.runCatchingCancellable
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeloCraftStress100xTest {

    companion object {
        private const val ITERATIONS = 100
    }

    private lateinit var context: Context
    private lateinit var storageHelper: StorageHelper
    private lateinit var imageEngine: ImageProcessingEngine
    private lateinit var watermarkEngine: PaperWatermarkEngine
    private lateinit var generatorEngine: PdfGeneratorEngine
    private lateinit var editorEngine: PdfEditorEngine
    private lateinit var officeEngine: OfficeConversionEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        storageHelper = StorageHelper(context)
        imageEngine = ImageProcessingEngine(context)
        watermarkEngine = PaperWatermarkEngine(context, storageHelper)
        generatorEngine = PdfGeneratorEngine(imageEngine, storageHelper, watermarkEngine)
        editorEngine = PdfEditorEngine(context, storageHelper, imageEngine)
        officeEngine = OfficeConversionEngine(context, storageHelper, editorEngine, imageEngine)
    }

    private fun createTempJpg(name: String, width: Int = 120, height: Int = 160, color: Int = Color.WHITE): File {
        val file = File(storageHelper.tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        bmp.recycle()
        return file
    }

    private fun createTempPdf(name: String, pageCount: Int = 1, textPrefix: String? = null): File {
        val file = File(storageHelper.tempDir, name)
        PDDocument().use { pd ->
            repeat(pageCount) { idx ->
                val page = PDPage()
                pd.addPage(page)
                if (textPrefix != null) {
                    PDPageContentStream(pd, page).use { cs ->
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 12f)
                        cs.newLineAtOffset(50f, 700f)
                        cs.showText("$textPrefix ${idx + 1}")
                        cs.endText()
                    }
                }
            }
            pd.save(file)
        }
        return file
    }

    @Test
    fun `pdfRenderCache key stability profile switch trim and clear 100x`() {
        val cache = PdfRenderCache(context)
        val budget = DevicePerformanceProfile.fromMetrics(PerformanceMode.LITE, true, 128, 4)
        val standard = DevicePerformanceProfile.fromMetrics(PerformanceMode.BALANCED, false, 512, 8)
        var lastBaseKey: String? = null

        repeat(ITERATIONS) { i ->
            val baseKey = PdfRenderCache.computeBaseThumbnailKey("/docs/sample.pdf", 1700000000L, 42000L)
            if (lastBaseKey != null) {
                assertEquals("Base thumbnail key drifted on iteration $i", lastBaseKey, baseKey)
            }
            lastBaseKey = baseKey

            val fullKeyA = PdfRenderCache.buildThumbnailCacheKey(
                "/docs/file_$i.pdf", 1000L + i, 2000L + i, 0, 120, 160, "RGB_565"
            )
            val fullKeyB = PdfRenderCache.buildThumbnailCacheKey(
                "/docs/file_$i.pdf", 1000L + i, 2000L + i, 0, 120, 160, "RGB_565"
            )
            assertEquals(fullKeyA, fullKeyB)
            assertEquals(64, fullKeyA.length)

            cache.updateProfile(if (i % 2 == 0) budget else standard)
            assertTrue("Cache max bytes must stay positive on iteration $i", cache.cacheMaxBytes() > 0L)

            assertNull(cache.getCachedThumbnail("/docs/missing_$i.pdf", 0, 120, 1000L, 500L, 160))
            assertNull(cache.getCachedPage("/docs/missing_$i.pdf", 0, 720, i % 2 == 0))

            @Suppress("DEPRECATION")
            val trimLevel = when (i % 3) {
                0 -> ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
                1 -> ComponentCallbacks2.TRIM_MEMORY_MODERATE
                else -> ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
            }
            cache.trimMemory(trimLevel)
            cache.invalidateForDocument("/docs/missing_$i.pdf")
        }

        cache.clearAll()
        assertEquals(0L, cache.cacheSizeBytes())
    }

    @Test
    fun `pdfRenderCache concurrent renderThumbnail dedup and cancellation 100x`() = runBlocking {
        val cache = PdfRenderCache(context)
        val validPdf = createTempPdf("concurrent_thumb.pdf", pageCount = 2)
        try {
            withTimeout(15_000L) {
                repeat(ITERATIONS) { iter ->
                    val target = if (iter % 3 == 0) "/nonexistent/stress_$iter.pdf" else validPdf.absolutePath
                    val jobs = (0 until 4).map { worker ->
                        async(Dispatchers.Default) {
                            runCatchingCancellable {
                                cache.renderThumbnail(
                                    pathOrUri = target,
                                    pageIndex = iter % 2,
                                    targetWidthPx = 120,
                                    lastModified = 1000L + (iter % 5),
                                    fileSizeBytes = validPdf.length(),
                                    targetHeightPx = 160
                                )
                            }.getOrNull()
                        }
                    }
                    // Cancel one waiter mid-flight to exercise ref-counted inFlightThumbs cleanup
                    if (iter % 2 == 0) {
                        jobs[0].cancel()
                    }
                    val results = jobs.map { job ->
                        try {
                            job.await()
                        } catch (_: CancellationException) {
                            null
                        }
                    }
                    // Must never crash, deadlock, or leave corrupted state
                    assertEquals(4, results.size)
                    if (iter % 25 == 0) {
                        cache.invalidateForDocument(target)
                    }
                }
            }
        } finally {
            cache.clearAll()
            validPdf.delete()
        }
    }

    @Test
    fun `devicePdfScanner recursive discovery skip rules and key determinism 100x`() {
        val root = File(storageHelper.tempDir, "stress_scan_root").apply {
            deleteRecursively()
            mkdirs()
        }
        val validDir = File(root, "Documents").apply { mkdirs() }
        val hiddenDir = File(root, ".secret").apply { mkdirs() }
        val dataDir = File(root, "Android/data/foo.bar").apply { mkdirs() }
        val obbDir = File(root, "Android/obb/foo.bar").apply { mkdirs() }
        val mediaDir = File(root, "Android/media/foo.bar").apply { mkdirs() }

        val validPdf = createTempPdf("stress_scan_root/Documents/valid.pdf", 1)
        createTempPdf("stress_scan_root/.secret/skip1.pdf", 1)
        createTempPdf("stress_scan_root/Android/data/foo.bar/skip2.pdf", 1)
        createTempPdf("stress_scan_root/Android/obb/foo.bar/skip3.pdf", 1)
        createTempPdf("stress_scan_root/Android/media/foo.bar/skip4.pdf", 1)

        val scanner = DevicePdfScanner(context, storageHelper)
        var baselineKey: String? = null
        var baselineMod: Long? = null
        try {
            repeat(ITERATIONS) { i ->
                val found = linkedMapOf<String, ScannedPdfInfo>()
                scanner.scanDirectoryRecursive(root, found)
                assertEquals("Iteration $i should find exactly 1 PDF", 1, found.size)
                val info = found[validPdf.absolutePath]
                assertNotNull(info)
                if (baselineKey == null) {
                    baselineKey = info!!.thumbnailKey
                    baselineMod = info.modifiedAt
                } else {
                    assertEquals("thumbnailKey changed on iteration $i", baselineKey, info!!.thumbnailKey)
                    assertEquals("modifiedAt changed on iteration $i", baselineMod, info.modifiedAt)
                }
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `pdfEditorEngine parsePageRanges edge cases 100x`() {
        repeat(ITERATIONS) { i ->
            assertEquals(listOf(1, 2, 3, 6, 8, 9, 10), PdfEditorEngine.parsePageRanges("1-3, 6, 8-10, 99", 10))
            assertTrue(PdfEditorEngine.parsePageRanges("1-3", 0).isEmpty())
            assertTrue(PdfEditorEngine.parsePageRanges("10-12", 5).isEmpty())
            assertTrue(PdfEditorEngine.parsePageRanges("-5--1", 5).isEmpty())
            assertTrue(PdfEditorEngine.parsePageRanges("", 10).isEmpty())
            assertEquals(listOf(2, 3, 4), PdfEditorEngine.parsePageRanges("4-2, 10-12", 5))
            assertEquals(listOf(1, 2, 5), PdfEditorEngine.parsePageRanges("0-2, 5-9, 5", 5))
            val dynamicMax = (i % 20) + 1
            val single = ((i % dynamicMax) + 1)
            assertEquals(listOf(single), PdfEditorEngine.parsePageRanges(" $single ", dynamicMax))
        }
    }

    @Test
    fun `storageHelper sanitizeFileName and atomic overwrite safety 100x`() {
        val dest = File(storageHelper.tempDir, "stress_atomic_dest.pdf")
        val emptySrc = File(storageHelper.tempDir, "stress_empty_src.pdf")
        val missingSrc = File(storageHelper.tempDir, "stress_missing_src.pdf")
        val validSrc = File(storageHelper.tempDir, "stress_valid_src.pdf")
        try {
            emptySrc.writeBytes(ByteArray(0))
            repeat(ITERATIONS) { i ->
                val raw = "  Doc\u0000:2026/*?_$i" + "X".repeat(140) + "... .PDF  "
                val clean = storageHelper.sanitizeFileName(raw)
                assertFalse(clean.endsWith(".pdf", ignoreCase = true))
                assertFalse(clean.endsWith("."))
                assertFalse(clean.contains('\u0000'))
                assertFalse(clean.contains(':'))
                assertFalse(clean.contains('/'))
                assertFalse(clean.contains('*'))
                assertTrue("Length ${clean.length} > 110 on iter $i", clean.length <= 110)

                val original = "ORIG_$i"
                val updated = "NEW_$i"
                dest.writeText(original)
                validSrc.writeText(updated)

                assertFalse(storageHelper.overwriteDestination(dest.absolutePath, null, emptySrc))
                assertEquals(original, dest.readText())
                assertFalse(storageHelper.overwriteDestination(dest.absolutePath, null, missingSrc))
                assertEquals(original, dest.readText())
                assertTrue(storageHelper.overwriteDestination(dest.absolutePath, null, validSrc))
                assertEquals(updated, dest.readText())
            }
        } finally {
            dest.delete()
            emptySrc.delete()
            validSrc.delete()
        }
    }

    @Test
    fun `socialLinkHelper and devicePerformanceProfile invariants 100x`() {
        val modes = PerformanceMode.entries
        repeat(ITERATIONS) { i ->
            assertEquals(SocialLinkHelper.SocialPlatform.EMAIL, SocialLinkHelper.detectPlatform("user$i@example.com"))
            assertEquals(SocialLinkHelper.SocialPlatform.INSTAGRAM, SocialLinkHelper.detectPlatform("https://www.instagram.com/user_$i/"))
            assertEquals("user_$i", SocialLinkHelper.extractUsername("https://www.instagram.com/_u/user_$i", listOf("instagram.com")))
            assertEquals(SocialLinkHelper.SocialPlatform.TWITTER_X, SocialLinkHelper.detectPlatform("https://x.com/handle$i"))
            assertEquals("handle$i", SocialLinkHelper.extractUsername("https://x.com/handle$i", listOf("x.com", "twitter.com")))
            assertEquals(SocialLinkHelper.SocialPlatform.LINKEDIN, SocialLinkHelper.detectPlatform("https://www.linkedin.com/in/member-$i/"))
            assertEquals(SocialLinkHelper.SocialPlatform.GITHUB, SocialLinkHelper.detectPlatform("https://github.com/dev$i"))
            assertEquals(SocialLinkHelper.SocialPlatform.YOUTUBE, SocialLinkHelper.detectPlatform("https://www.youtube.com/@chan$i"))
            assertEquals(SocialLinkHelper.SocialPlatform.TELEGRAM, SocialLinkHelper.detectPlatform("https://t.me/tg$i"))
            assertEquals(SocialLinkHelper.SocialPlatform.WHATSAPP, SocialLinkHelper.detectPlatform("https://wa.me/9199999$i"))
            assertEquals(SocialLinkHelper.SocialPlatform.GENERIC_WEB, SocialLinkHelper.detectPlatform("https://site$i.dev"))

            val mode = modes[i % modes.size]
            val lowRam = i % 2 == 0
            val memMb = 64 + (i % 8) * 64
            val cores = 2 + (i % 8)
            val profile = DevicePerformanceProfile.fromMetrics(mode, lowRam, memMb, cores)
            assertTrue(profile.maxReaderPageWidthPx in 480..2400)
            assertTrue(profile.thumbnailCacheMaxKb > 0)
            if (mode == PerformanceMode.LITE) {
                assertTrue(profile.isBudgetTier)
                assertTrue(profile.reducedGlassEffects)
            }
        }
    }

    @Test
    fun `paperWatermark config and pixel pipeline 100x`() {
        repeat(ITERATIONS) { i ->
            val rawOpacity = (i * 3) - 10
            val rawSize = (i * 2) - 5
            val placement = WatermarkPlacement.entries[i % WatermarkPlacement.entries.size]
            val scope = WatermarkPageScope.entries[i % WatermarkPageScope.entries.size]
            val cfg = PaperWatermarkConfig(
                enabled = true,
                logoPath = "/tmp/logo_$i.png",
                opacityPercent = rawOpacity,
                sizePercent = rawSize,
                grayscaleWashout = i % 2 == 0,
                placement = placement,
                pageScope = scope
            ).sanitized()
            assertTrue(cfg.opacityPercent in 5..40)
            assertTrue(cfg.sizePercent in 20..70)
            assertTrue(cfg.shouldApplyToPage(0))
            assertEquals(scope == WatermarkPageScope.ALL_PAGES, cfg.shouldApplyToPage(1))

            val raw = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
            raw.eraseColor(Color.WHITE)
            for (y in 12..35) {
                for (x in 12..35) {
                    raw.setPixel(x, y, Color.rgb(30, 80, 200))
                }
            }
            for (y in 20..27) {
                for (x in 20..27) {
                    raw.setPixel(x, y, Color.WHITE)
                }
            }
            val cleaned = watermarkEngine.removeWhiteBackgroundAndTrim(raw)
            val gray = watermarkEngine.applyPaperPressGrayscale(cleaned, invertForDarkBackground = i % 2 == 1)
            val baked = watermarkEngine.applyOpacityToAlpha(gray, cfg.opacityPercent / 100f)
            val flat = watermarkEngine.flattenOnColor(cleaned, Color.WHITE, cfg.opacityPercent / 100f)
            val page = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888)
            page.eraseColor(if (i % 2 == 0) Color.WHITE else Color.rgb(20, 23, 32))
            val composited = watermarkEngine.compositeWatermarkOntoBitmap(
                pageBitmap = page,
                styledLogo = gray,
                pageW = 80f,
                pageH = 100f,
                drawX = 0f,
                drawYFromBottom = 0f,
                drawW = 80f,
                drawH = 100f,
                config = cfg,
                isDarkBackground = i % 2 == 1
            )
            try {
                assertTrue(cleaned.width in 1..48 && cleaned.height in 1..48)
                assertFalse(flat.hasAlpha())
                assertEquals(255, Color.alpha(flat.getPixel(flat.width / 2, flat.height / 2)))
                assertEquals(80, composited.width)
                assertEquals(100, composited.height)
            } finally {
                if (composited !== page) composited.recycle()
                page.recycle()
                flat.recycle()
                baked.recycle()
                gray.recycle()
                cleaned.recycle()
                raw.recycle()
            }
        }
    }

    @Test
    fun `imageProcessingEngine crop warp and autoDetectPageBounds 100x`() {
        val tiny = createTempJpg("stress_tiny.jpg", width = 1, height = 1)
        try {
            repeat(ITERATIONS) { i ->
                val scene = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(scene)
                canvas.drawColor(Color.rgb(25, 30, 40))
                val paint = Paint().apply { color = Color.rgb(245, 245, 242) }
                canvas.drawRect(18f, 20f, 102f, 140f, paint)
                val corners = imageEngine.autoDetectPageBounds(scene)
                assertEquals(4, corners.size)
                assertTrue(corners[0].x < corners[1].x)
                assertTrue(corners[0].y < corners[3].y)

                val crop = ImageEditConfig(
                    filter = DocumentFilter.entries[i % DocumentFilter.entries.size],
                    cropRect = NormalizedRect(0.95f, 0.95f, 1.0f, 1.0f)
                )
                val preview = imageEngine.renderPreviewFromBase(scene, crop)
                val degenerate = listOf(
                    NormalizedPoint(0.5f, 0.5f),
                    NormalizedPoint(0.5f, 0.5f),
                    NormalizedPoint(0.51f, 0.51f),
                    NormalizedPoint(0.5f, 0.51f)
                )
                val warped = imageEngine.warpPerspective(scene, degenerate)
                val exported = if (i % 10 == 0) {
                    imageEngine.processBitmapForExport(tiny.absolutePath, crop, exportMaxLongEdge = 256)
                } else null
                try {
                    assertTrue(preview.width >= 1 && preview.height >= 1)
                    assertTrue(warped.width >= 1 && warped.height >= 1)
                    if (i % 10 == 0) assertTrue(exported != null && exported.width >= 1)
                } finally {
                    exported?.recycle()
                    if (warped !== scene) warped.recycle()
                    preview.recycle()
                    scene.recycle()
                }
            }
        } finally {
            tiny.delete()
        }
    }

    @Test
    fun `pdfGeneratorEngine and editorEngine generate watermark encrypt merge split 100x`() = runBlocking {
        val srcImg1 = createTempJpg("stress_gen_1.jpg", 120, 160, Color.rgb(250, 250, 250))
        val srcImg2 = createTempJpg("stress_gen_2.jpg", 120, 160, Color.rgb(245, 248, 252))
        val logoFile = createTempJpg("stress_logo.png", 36, 36, Color.rgb(30, 60, 160))
        val importedLogo = watermarkEngine.importLogoFromUri(Uri.fromFile(logoFile)).getOrThrow()
        val ws = listOf(
            WorkspaceImage("s1", srcImg1.absolutePath, srcImg1.name, srcImg1.length(), 1000L),
            WorkspaceImage("s2", srcImg2.absolutePath, srcImg2.name, srcImg2.length(), 2000L)
        )
        try {
            repeat(ITERATIONS) { i ->
                val withWatermark = i % 2 == 0
                val withPassword = i % 10 == 0
                val nUp = if (i % 5 == 0) PagesPerSheetPreset.TWO else PagesPerSheetPreset.ONE
                val cfg = ConversionConfig(
                    fileName = "Stress_Pdf_$i",
                    compressionTier = CompressionTier.LOW,
                    pageSize = PageSizePreset.A4,
                    orientation = PageOrientationOption.AUTO,
                    margin = PageMarginOption.SMALL,
                    scaling = ScalingOption.FIT_INSIDE,
                    pagesPerSheet = nUp,
                    includePageNumbers = i % 3 == 0,
                    password = if (withPassword) "pw$i" else "",
                    watermark = PaperWatermarkConfig(
                        enabled = withWatermark,
                        logoPath = if (withWatermark) importedLogo else null,
                        opacityPercent = 12 + (i % 20),
                        sizePercent = 35,
                        grayscaleWashout = true,
                        placement = WatermarkPlacement.CENTER,
                        pageScope = WatermarkPageScope.ALL_PAGES
                    )
                )
                val gen = generatorEngine.generatePdf(ws, cfg) { _, _ -> }.getOrThrow()
                val expectedPages = if (nUp == PagesPerSheetPreset.TWO) 1 else 2
                assertEquals("Wrong page count on iter $i", expectedPages, gen.pageCount)
                assertEquals(withPassword, gen.isPasswordProtected)
                assertTrue("Empty PDF on iter $i", gen.fileSizeBytes > 0L)

                val genFile = storageHelper.materializeToTempFile(gen.contentUri ?: gen.filePath)
                    ?: error("Could not materialize generated PDF: ${gen.contentUri ?: gen.filePath}")
                try {
                    if (i % 10 == 0) {
                        val pwd = if (withPassword) "pw$i" else ""
                        PDDocument.load(genFile, pwd).use { pd ->
                            assertEquals(expectedPages, pd.numberOfPages)
                            if (withWatermark && nUp == PagesPerSheetPreset.ONE) {
                                val res = pd.getPage(0).resources
                                val imgs = res.xObjectNames.mapNotNull { res.getXObject(it) as? PDImageXObject }
                                assertTrue("Expected watermark + content images on iter $i", imgs.size >= 2)
                                imgs.forEach { img ->
                                    assertFalse(img.cosObject.containsKey(COSName.SMASK))
                                }
                            }
                        }
                    }

                    // Merge + split + N-up every 20th run
                    if (i % 20 == 0 && !withPassword) {
                        val doc = PdfDocument(
                            id = i.toLong() + 1L,
                            filePath = gen.filePath,
                            contentUri = gen.contentUri,
                            displayName = gen.displayName,
                            fileSizeBytes = gen.fileSizeBytes,
                            pageCount = gen.pageCount,
                            createdAt = 1000L,
                            modifiedAt = 1000L,
                            lastOpenedAt = 1000L,
                            lastReadPage = 0,
                            isFavorite = false,
                            isCreatedByApp = true,
                            isPasswordProtected = false
                        )
                        val merged = editorEngine.mergePdfs(listOf(doc, doc), "Stress_Merge_$i").getOrThrow()
                        assertEquals(expectedPages * 2, merged.pageCount)
                        val mergedDoc = doc.copy(
                            filePath = merged.filePath,
                            contentUri = merged.contentUri,
                            displayName = merged.displayName,
                            fileSizeBytes = merged.fileSizeBytes,
                            pageCount = merged.pageCount
                        )
                        val splits = editorEngine.splitPdf(mergedDoc, rangeSpec = "", splitAllSingle = true).getOrThrow()
                        assertEquals(merged.pageCount, splits.size)
                        val imposed = editorEngine.imposePagesPerSheet(
                            mergedDoc,
                            PagesPerSheetConfig(preset = PagesPerSheetPreset.TWO, order = SheetOrderOption.HORIZONTAL)
                        ).getOrThrow()
                        assertEquals((merged.pageCount + 1) / 2, imposed.pageCount)

                        if (!merged.filePath.startsWith("content://")) File(merged.filePath).delete()
                        splits.forEach { if (!it.filePath.startsWith("content://")) File(it.filePath).delete() }
                        if (!imposed.filePath.startsWith("content://")) File(imposed.filePath).delete()
                    }
                } finally {
                    if (storageHelper.isTempMaterializedFile(genFile)) genFile.delete()
                    else if (!gen.filePath.startsWith("content://")) File(gen.filePath).delete()
                }
            }
        } finally {
            watermarkEngine.deleteLogoFile(importedLogo)
            srcImg1.delete()
            srcImg2.delete()
            logoFile.delete()
        }
    }

    @Test
    fun `room database and pdfRepository CRUD rename favorite delete 100x`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, DeloCraftDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val scanner = DevicePdfScanner(context, storageHelper)
            val repo = PdfRepository(
                context = context,
                pdfDao = db.pdfDocumentDao(),
                signatureDao = db.signatureDao(),
                draftDao = db.draftSessionDao(),
                scanner = scanner,
                storageHelper = storageHelper
            )
            repeat(ITERATIONS) { i ->
                val f = createTempPdf("repo_stress_$i.pdf", pageCount = 1)
                val reg = repo.registerCreatedPdf(
                    filePath = f.absolutePath,
                    contentUri = null,
                    displayName = f.name,
                    fileSizeBytes = f.length(),
                    pageCount = 1,
                    isPasswordProtected = false
                )
                repo.setFavorite(reg.id, true)
                repo.markOpened(reg.id)
                repo.updateLastReadPage(reg.id, 0)
                val loaded = repo.getById(reg.id)
                assertNotNull(loaded)
                assertTrue(loaded!!.isFavorite)

                val sameNoOp = repo.renameDocument(loaded, "repo_stress_$i")
                assertEquals(loaded.displayName, sameNoOp?.displayName)

                val renamed = repo.renameDocument(loaded, "repo_renamed_$i")
                assertNotNull(renamed)
                assertEquals("repo_renamed_$i.pdf", renamed!!.displayName)
                assertTrue(File(renamed.filePath).exists())

                repo.deleteDocuments(listOf(renamed))
                assertNull(repo.getById(reg.id))
                assertFalse(File(renamed.filePath).exists())
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `officeConversionEngine invalid docx rejection and cancellation helper 100x`() = runBlocking {
        val bogusDocx = File(storageHelper.tempDir, "stress_bogus.docx").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x11, 0x22, 0x33))
        }
        try {
            repeat(ITERATIONS) { i ->
                var rethrown = false
                try {
                    runCatchingCancellable {
                        throw CancellationException("cancel_$i")
                    }
                } catch (_: CancellationException) {
                    rethrown = true
                }
                assertTrue("CancellationException swallowed on iter $i", rethrown)

                val err = runCatchingCancellable<Unit> {
                    throw IllegalStateException("boom_$i")
                }
                assertTrue(err.isFailure)

                if (i % 10 == 0) {
                    val bad = officeEngine.docxToPdf(bogusDocx.absolutePath, "Bad_$i")
                    assertTrue("Expected bogus docx to fail cleanly on iter $i", bad.isFailure)
                }
            }
        } finally {
            bogusDocx.delete()
        }
    }
}
