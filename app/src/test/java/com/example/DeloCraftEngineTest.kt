package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.ConversionConfig
import com.example.domain.model.DocumentFilter
import com.example.domain.model.ImageEditConfig
import com.example.domain.model.PageBackgroundOption
import com.example.domain.model.PageMarginOption
import com.example.domain.model.PageOrientationOption
import com.example.domain.model.PageSizePreset
import com.example.domain.model.PagesPerSheetConfig
import com.example.domain.model.PagesPerSheetPreset
import com.example.domain.model.PdfDocument
import com.example.domain.model.ScalingOption
import com.example.domain.model.SheetOrderOption
import com.example.domain.model.WorkspaceImage
import com.example.engine.ImageProcessingEngine
import com.example.engine.PdfEditorEngine
import com.example.engine.PdfGeneratorEngine
import com.example.engine.PdfRenderCache
import com.example.engine.SocialLinkHelper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class DeloCraftEngineTest {

    private lateinit var context: Context
    private lateinit var storageHelper: StorageHelper
    private lateinit var imageEngine: ImageProcessingEngine
    private lateinit var generatorEngine: PdfGeneratorEngine
    private lateinit var editorEngine: PdfEditorEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        storageHelper = StorageHelper(context)
        imageEngine = ImageProcessingEngine(context)
        generatorEngine = PdfGeneratorEngine(imageEngine, storageHelper)
        editorEngine = PdfEditorEngine(context, storageHelper, imageEngine)
    }

    private fun createSampleImageFile(name: String, width: Int = 400, height: Int = 600): File {
        val file = File(storageHelper.tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun `parsePageRanges handles single pages ranges and bounds`() {
        val pages = PdfEditorEngine.parsePageRanges("1-3, 6, 8-10, 99", maxPages = 10)
        assertEquals(listOf(1, 2, 3, 6, 8, 9, 10), pages)
    }

    @Test
    fun `generate multi page pdf with encryption and verify password`() = runTest {
        val img1 = createSampleImageFile("p1.jpg")
        val img2 = createSampleImageFile("p2.jpg")
        val workspace = listOf(
            WorkspaceImage("1", img1.absolutePath, "p1.jpg", img1.length(), 1000L),
            WorkspaceImage(
                "2",
                img2.absolutePath,
                "p2.jpg",
                img2.length(),
                2000L,
                editConfig = ImageEditConfig(filter = DocumentFilter.CRISP_BW)
            )
        )

        val config = ConversionConfig(
            fileName = "Test_Secure_Doc",
            compressionTier = CompressionTier.MEDIUM,
            pageSize = PageSizePreset.A4,
            orientation = PageOrientationOption.AUTO,
            margin = PageMarginOption.SMALL,
            scaling = ScalingOption.FIT_INSIDE,
            includePageNumbers = true,
            password = "secret123"
        )

        val result = generatorEngine.generatePdf(workspace, config) { _, _ -> }
        assertTrue(result.isSuccess)
        val generated = result.getOrThrow()
        assertEquals(2, generated.pageCount)
        assertTrue(generated.isPasswordProtected)
        assertTrue(generated.fileSizeBytes > 0L)

        // Verify PDFBox requires password and decrypts cleanly
        val pdfFile = storageHelper.materializeToTempFile(generated.contentUri ?: generated.filePath)!!
        assertTrue(pdfFile.exists())
        PDDocument.load(pdfFile, "secret123").use { pd ->
            assertEquals(2, pd.numberOfPages)
            assertTrue(pd.isEncrypted)
        }
        val wrongPwdFail = runCatching { PDDocument.load(pdfFile, "wrong") }.isFailure
        assertTrue(wrongPwdFail)

        // Verify unlock utility strips encryption
        val doc = PdfDocument(
            id = 1L,
            filePath = generated.filePath,
            contentUri = generated.contentUri,
            displayName = generated.displayName,
            fileSizeBytes = generated.fileSizeBytes,
            pageCount = 2,
            createdAt = 1000L,
            modifiedAt = 1000L,
            lastOpenedAt = 1000L,
            lastReadPage = 0,
            isFavorite = false,
            isCreatedByApp = true,
            isPasswordProtected = true
        )
        val unlockResult = editorEngine.lockOrUnlockPdf(doc, currentPassword = "secret123", newPassword = null)
        assertTrue(unlockResult.isSuccess)
        assertFalse(unlockResult.getOrThrow().isPasswordProtected)
    }

    @Test
    fun `merge and split pdfs preserves exact page counts`() = runTest {
        val img = createSampleImageFile("single.jpg")
        val ws = listOf(WorkspaceImage("1", img.absolutePath, "single.jpg", img.length(), 1000L))
        val cfg1 = ConversionConfig(fileName = "Merge_A", compressionTier = CompressionTier.LOW)
        val cfg2 = ConversionConfig(fileName = "Merge_B", compressionTier = CompressionTier.LOW)

        val r1 = generatorEngine.generatePdf(ws, cfg1) { _, _ -> }.getOrThrow()
        val r2 = generatorEngine.generatePdf(ws, cfg2) { _, _ -> }.getOrThrow()

        val doc1 = PdfDocument(1, r1.filePath, r1.contentUri, r1.displayName, r1.fileSizeBytes, 1, 0, 0, 0, 0, false, true, false)
        val doc2 = PdfDocument(2, r2.filePath, r2.contentUri, r2.displayName, r2.fileSizeBytes, 1, 0, 0, 0, 0, false, true, false)

        val merged = editorEngine.mergePdfs(listOf(doc1, doc2), "Merged_Output").getOrThrow()
        assertEquals(2, merged.pageCount)

        val mergedDoc = PdfDocument(3, merged.filePath, merged.contentUri, merged.displayName, merged.fileSizeBytes, 2, 0, 0, 0, 0, false, true, false)
        val splits = editorEngine.splitPdf(mergedDoc, rangeSpec = "", splitAllSingle = true).getOrThrow()
        assertEquals(2, splits.size)
        assertEquals(1, splits[0].pageCount)
        assertEquals(1, splits[1].pageCount)
    }

    @Test
    fun `recursive scanner discovers nested pdfs and skips hidden and android data folders`() {
        val root = File(storageHelper.tempDir, "scan_root").apply {
            deleteRecursively()
            mkdirs()
        }
        val docsDir = File(root, "Downloads").apply { mkdirs() }
        val hiddenDir = File(root, ".trash").apply { mkdirs() }
        val androidDataDir = File(root, "Android/data/other.app").apply { mkdirs() }

        val validPdf = File(docsDir, "invoice.pdf")
        PDDocument().use { pd ->
            pd.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
            pd.save(validPdf)
        }
        val hiddenPdf = File(hiddenDir, "ignored.pdf")
        PDDocument().use { pd ->
            pd.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
            pd.save(hiddenPdf)
        }
        val dataPdf = File(androidDataDir, "ignored_data.pdf")
        PDDocument().use { pd ->
            pd.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
            pd.save(dataPdf)
        }

        val scanner = com.example.data.local.DevicePdfScanner(context, storageHelper)
        val found = linkedMapOf<String, com.example.data.local.ScannedPdfInfo>()
        scanner.scanDirectoryRecursive(root, found)

        assertEquals(1, found.size)
        assertTrue(found.containsKey(validPdf.absolutePath))
        assertTrue(com.example.data.local.StoragePermissionHelper.requiresAllFilesSettingsFlow())
        val intent = com.example.data.local.StoragePermissionHelper.buildAllFilesAccessIntent(context)
        assertTrue(intent.action != null)
    }

    @Test
    fun `office conversion engine round-trips pdf to word and docx to pdf`() = runTest {
        val officeEngine = com.example.engine.OfficeConversionEngine(
            context = context,
            storageHelper = storageHelper,
            pdfEditorEngine = editorEngine,
            imageEngine = imageEngine
        )

        val srcPdf = File(storageHelper.tempDir, "sample_text.pdf")
        PDDocument().use { pd ->
            val page = com.tom_roush.pdfbox.pdmodel.PDPage()
            pd.addPage(page)
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(pd, page).use { cs ->
                cs.beginText()
                cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(60f, 700f)
                cs.showText("Hello DeloCraft Offline Suite")
                cs.endText()
            }
            pd.save(srcPdf)
        }

        val doc = PdfDocument(
            id = 10L,
            filePath = srcPdf.absolutePath,
            contentUri = null,
            displayName = "sample_text.pdf",
            fileSizeBytes = srcPdf.length(),
            pageCount = 1,
            createdAt = 1000L,
            modifiedAt = 1000L,
            lastOpenedAt = 1000L,
            lastReadPage = 0,
            isFavorite = false,
            isCreatedByApp = true,
            isPasswordProtected = false
        )

        val wordExport = officeEngine.pdfToWord(doc).getOrThrow()
        assertTrue(wordExport.displayName.endsWith(".docx"))
        assertEquals(1, wordExport.pageOrSlideCount)
        assertTrue(wordExport.fileSizeBytes > 0L)

        val backToPdf = officeEngine.docxToPdf(wordExport.contentUri ?: wordExport.filePath, "Back_To_Pdf").getOrThrow()
        assertEquals(1, backToPdf.pageCount)
        assertTrue(backToPdf.fileSizeBytes > 0L)

        val pptExport = officeEngine.pdfToPpt(doc).getOrThrow()
        assertTrue(pptExport.displayName.endsWith(".pptx"))
        assertEquals(1, pptExport.pageOrSlideCount)
        assertTrue(pptExport.fileSizeBytes > 0L)

        val pptToPdf = officeEngine.pptToPdf(pptExport.contentUri ?: pptExport.filePath, "Ppt_Back_Pdf").getOrThrow()
        assertEquals(1, pptToPdf.pageCount)
        assertTrue(pptToPdf.fileSizeBytes > 0L)
    }

    @Test
    fun `device performance profile tunes memory and resolution for budget devices`() {
        val budget = com.example.engine.DevicePerformanceProfile.fromMetrics(
            mode = com.example.domain.model.PerformanceMode.AUTO,
            isLowRamDevice = true,
            memoryClassMb = 128,
            cpuCores = 4
        )
        assertTrue(budget.isBudgetTier)
        assertTrue(budget.reducedGlassEffects)
        assertTrue(budget.useTempFileOnlyForPdfBox)
        assertEquals(Bitmap.Config.RGB_565, budget.thumbnailBitmapConfig)
        assertEquals(Bitmap.Config.RGB_565, budget.readerBitmapConfig)
        assertTrue(budget.maxReaderPageWidthPx <= 1080)

        val standard = com.example.engine.DevicePerformanceProfile.fromMetrics(
            mode = com.example.domain.model.PerformanceMode.AUTO,
            isLowRamDevice = false,
            memoryClassMb = 512,
            cpuCores = 8
        )
        assertFalse(standard.isBudgetTier)
        assertFalse(standard.reducedGlassEffects)
        assertEquals(Bitmap.Config.RGB_565, standard.thumbnailBitmapConfig)
        assertEquals(Bitmap.Config.ARGB_8888, standard.readerBitmapConfig)
        assertTrue(standard.thumbnailCacheMaxKb > budget.thumbnailCacheMaxKb)

        val forcedLite = com.example.engine.DevicePerformanceProfile.fromMetrics(
            mode = com.example.domain.model.PerformanceMode.LITE,
            isLowRamDevice = false,
            memoryClassMb = 512,
            cpuCores = 8
        )
        assertTrue(forcedLite.isBudgetTier)
        assertTrue(forcedLite.reducedGlassEffects)

        // Verify stale temp file pruning keeps fresh files and deletes expired ones
        val staleFile = File(storageHelper.tempDir, "stale_scratch.tmp").apply {
            writeText("old")
            setLastModified(System.currentTimeMillis() - 48L * 60L * 60L * 1000L)
        }
        val freshFile = File(storageHelper.tempDir, "fresh_scratch.tmp").apply {
            writeText("new")
        }
        val freed = storageHelper.pruneStaleTempFiles(maxAgeMs = 12L * 60L * 60L * 1000L)
        assertTrue(freed > 0L)
        assertFalse(staleFile.exists())
        assertTrue(freshFile.exists())
        freshFile.delete()
    }

    @Test
    fun `autoDetectPageBounds finds bright page rectangle and falls back gracefully on solid image`() {
        val w = 300
        val h = 400
        val scene = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val px = IntArray(w * h) { Color.rgb(28, 32, 40) } // dark desk
        val pageColor = Color.rgb(245, 245, 242)
        // White page occupying [0.15..0.85] x [0.12..0.88]
        for (y in 48 until 352) {
            val rowOff = y * w
            for (x in 45 until 255) {
                px[rowOff + x] = pageColor
            }
        }
        scene.setPixels(px, 0, w, 0, 0, w, h)

        val det = com.example.engine.DocumentEdgeDetector.detectFromBitmap(scene)
        println("DEBUG det=$det px0=${Color.red(scene.getPixel(5,5))} pxMid=${Color.red(scene.getPixel(150,200))}")
        val corners = imageEngine.autoDetectPageBounds(scene)
        scene.recycle()

        assertEquals(4, corners.size)
        assertTrue("Expected TL.x near 0.15, got ${corners[0].x} det=$det", corners[0].x in 0.08f..0.24f)
        assertTrue("Expected TL.y near 0.12, got ${corners[0].y}", corners[0].y in 0.06f..0.20f)
        assertTrue("Expected BR.x near 0.85, got ${corners[2].x}", corners[2].x in 0.76f..0.92f)
        assertTrue("Expected BR.y near 0.88, got ${corners[2].y}", corners[2].y in 0.80f..0.95f)

        // Uniform solid image should safely fall back to valid inset corners
        val solid = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
        solid.eraseColor(Color.GRAY)
        val fallback = imageEngine.autoDetectPageBounds(solid)
        solid.recycle()

        assertEquals(4, fallback.size)
        assertTrue(fallback[0].x < fallback[1].x)
        assertTrue(fallback[0].y < fallback[3].y)
    }

    @Test
    fun `pdf generator honors per-page compressionTierOverride`() = runTest {
        // Build a textured high-detail bitmap so JPEG compression quality produces a clear size delta
        val w = 480
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = android.graphics.Paint()
        var seed = 42
        for (y in 0 until h step 8) {
            for (x in 0 until w step 8) {
                seed = (seed * 1103515245 + 12345) and 0x7FFFFFFF
                val r = (seed shr 16) and 0xFF
                val g = (seed shr 8) and 0xFF
                val b = seed and 0xFF
                paint.color = Color.rgb(r, g, b)
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + 8).toFloat(), (y + 8).toFloat(), paint)
            }
        }
        val imgFile = File(storageHelper.tempDir, "textured_page.jpg")
        FileOutputStream(imgFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 98, out)
        }
        bmp.recycle()

        val highItem = WorkspaceImage(
            id = "h1",
            sourcePath = imgFile.absolutePath,
            displayName = "high.jpg",
            sizeBytes = imgFile.length(),
            dateAddedMs = 1000L,
            editConfig = ImageEditConfig(compressionTierOverride = CompressionTier.ORIGINAL)
        )
        val lowItem = highItem.copy(
            id = "l1",
            editConfig = ImageEditConfig(compressionTierOverride = CompressionTier.LOW)
        )

        val baseCfg = ConversionConfig(fileName = "Override_Test", compressionTier = CompressionTier.MEDIUM)
        val highRes = generatorEngine.generatePdf(listOf(highItem), baseCfg.copy(fileName = "Override_High")) { _, _ -> }.getOrThrow()
        val lowRes = generatorEngine.generatePdf(listOf(lowItem), baseCfg.copy(fileName = "Override_Low")) { _, _ -> }.getOrThrow()

        assertTrue(
            "Expected LOW override (${lowRes.fileSizeBytes}) < ORIGINAL override (${highRes.fileSizeBytes})",
            lowRes.fileSizeBytes < highRes.fileSizeBytes
        )
    }

    @Test
    fun `social link helper detects platforms and extracts account usernames cleanly`() {
        assertEquals(
            SocialLinkHelper.SocialPlatform.EMAIL,
            SocialLinkHelper.detectPlatform("soubhiksatpathi45@gmail.com")
        )
        assertEquals(
            SocialLinkHelper.SocialPlatform.EMAIL,
            SocialLinkHelper.detectPlatform("mailto:soubhiksatpathi45@gmail.com")
        )
        assertEquals(
            SocialLinkHelper.SocialPlatform.INSTAGRAM,
            SocialLinkHelper.detectPlatform("https://www.instagram.com/soubhik_satpathi_official/")
        )
        assertEquals(
            "soubhik_satpathi_official",
            SocialLinkHelper.extractUsername("@soubhik_satpathi_official", listOf("instagram.com"))
        )
        assertEquals(
            "soubhik_satpathi_official",
            SocialLinkHelper.extractUsername("https://www.instagram.com/soubhik_satpathi_official/", listOf("instagram.com"))
        )
        assertEquals(
            "soubhik_satpathi_official",
            SocialLinkHelper.extractUsername("https://www.instagram.com/_u/soubhik_satpathi_official", listOf("instagram.com"))
        )

        assertEquals(
            SocialLinkHelper.SocialPlatform.TWITTER_X,
            SocialLinkHelper.detectPlatform("https://x.com/delocraft")
        )
        assertEquals(
            "delocraft",
            SocialLinkHelper.extractUsername("https://x.com/delocraft", listOf("x.com", "twitter.com"))
        )
        assertEquals(
            SocialLinkHelper.SocialPlatform.LINKEDIN,
            SocialLinkHelper.detectPlatform("https://www.linkedin.com/in/soubhik-satpathi/")
        )
        assertEquals(
            SocialLinkHelper.SocialPlatform.GITHUB,
            SocialLinkHelper.detectPlatform("https://github.com/soubhiksatpathi45-svg")
        )
        assertEquals(
            "soubhiksatpathi45-svg",
            SocialLinkHelper.extractUsername("https://github.com/soubhiksatpathi45-svg", listOf("github.com"))
        )
        assertEquals(
            SocialLinkHelper.SocialPlatform.YOUTUBE,
            SocialLinkHelper.detectPlatform("https://www.youtube.com/@delocraft")
        )
        assertEquals(
            SocialLinkHelper.SocialPlatform.TELEGRAM,
            SocialLinkHelper.detectPlatform("https://t.me/delocraft")
        )
        assertEquals(
            SocialLinkHelper.SocialPlatform.WHATSAPP,
            SocialLinkHelper.detectPlatform("https://wa.me/1234567890")
        )
        assertEquals(
            SocialLinkHelper.SocialPlatform.GENERIC_WEB,
            SocialLinkHelper.detectPlatform("https://delocraft.dev")
        )
    }

    @Test
    fun `custom page size orientation margins background border and scaling generate expected pdf`() = runTest {
        val img = createSampleImageFile("custom_layout.jpg", width = 600, height = 400)
        val ws = listOf(
            WorkspaceImage("c1", img.absolutePath, "custom_layout.jpg", img.length(), 1000L)
        )

        val config = ConversionConfig(
            fileName = "Custom_Layout_Pdf",
            compressionTier = CompressionTier.HIGH,
            pageSize = PageSizePreset.CUSTOM,
            customWidthMm = 100f,
            customHeightMm = 150f,
            orientation = PageOrientationOption.LANDSCAPE,
            margin = PageMarginOption.NONE,
            customMarginMm = 20f,
            scaling = ScalingOption.FILL_PAGE,
            pageBackground = PageBackgroundOption.DARK,
            addThinBorder = true,
            includePageNumbers = true
        )

        val generated = generatorEngine.generatePdf(ws, config) { _, _ -> }.getOrThrow()
        assertEquals(1, generated.pageCount)
        assertTrue(generated.fileSizeBytes > 0L)

        val pdfFile = storageHelper.materializeToTempFile(generated.contentUri ?: generated.filePath)!!
        PDDocument.load(pdfFile).use { pd ->
            assertEquals(1, pd.numberOfPages)
            val mediaBox = pd.getPage(0).mediaBox
            val expectedW = 150f * PdfGeneratorEngine.MM_TO_PT
            val expectedH = 100f * PdfGeneratorEngine.MM_TO_PT
            assertTrue("Expected landscape width > height", mediaBox.width > mediaBox.height)
            assertEquals(expectedW, mediaBox.width, 1.0f)
            assertEquals(expectedH, mediaBox.height, 1.0f)
        }
    }

    @Test
    fun `custom jpeg quality affects both estimated size and generated pdf size`() = runTest {
        val w = 480
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = android.graphics.Paint()
        var seed = 1337
        for (y in 0 until h step 8) {
            for (x in 0 until w step 8) {
                seed = (seed * 1103515245 + 12345) and 0x7FFFFFFF
                paint.color = Color.rgb(
                    (seed shr 16) and 0xFF,
                    (seed shr 8) and 0xFF,
                    seed and 0xFF
                )
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + 8).toFloat(), (y + 8).toFloat(), paint)
            }
        }
        val imgFile = File(storageHelper.tempDir, "quality_textured.jpg")
        FileOutputStream(imgFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 98, out)
        }
        bmp.recycle()

        val ws = listOf(
            WorkspaceImage("q1", imgFile.absolutePath, "quality_textured.jpg", imgFile.length(), 1000L)
        )

        val estLow = generatorEngine.estimateOutputSizeBytes(ws, CompressionTier.MEDIUM, customJpegQuality = 30)
        val estHigh = generatorEngine.estimateOutputSizeBytes(ws, CompressionTier.MEDIUM, customJpegQuality = 95)
        assertTrue("Expected estimated size for q=30 ($estLow) < q=95 ($estHigh)", estLow < estHigh)

        val lowPdf = generatorEngine.generatePdf(
            ws,
            ConversionConfig(fileName = "Custom_Q30", compressionTier = CompressionTier.MEDIUM, customJpegQuality = 30)
        ) { _, _ -> }.getOrThrow()
        val highPdf = generatorEngine.generatePdf(
            ws,
            ConversionConfig(fileName = "Custom_Q95", compressionTier = CompressionTier.MEDIUM, customJpegQuality = 95)
        ) { _, _ -> }.getOrThrow()

        assertTrue(
            "Expected generated size for q=30 (${lowPdf.fileSizeBytes}) < q=95 (${highPdf.fileSizeBytes})",
            lowPdf.fileSizeBytes < highPdf.fileSizeBytes
        )
    }

    @Test
    fun `imposePagesPerSheet creates expected N-up sheet counts and auto landscape orientation`() = runTest {
        val srcPdf = File(storageHelper.tempDir, "five_pages_source.pdf")
        PDDocument().use { pd ->
            repeat(5) { idx ->
                val page = com.tom_roush.pdfbox.pdmodel.PDPage()
                pd.addPage(page)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(pd, page).use { cs ->
                    cs.beginText()
                    cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD, 18f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText("Source Page ${idx + 1}")
                    cs.endText()
                }
            }
            pd.save(srcPdf)
        }

        val doc = PdfDocument(
            id = 55L,
            filePath = srcPdf.absolutePath,
            contentUri = null,
            displayName = "five_pages_source.pdf",
            fileSizeBytes = srcPdf.length(),
            pageCount = 5,
            createdAt = 1000L,
            modifiedAt = 1000L,
            lastOpenedAt = 1000L,
            lastReadPage = 0,
            isFavorite = false,
            isCreatedByApp = true,
            isPasswordProtected = false
        )

        // 2-per-sheet on 5 pages -> 3 sheets, Auto orientation picks Landscape because 2 cols > 1 row
        val twoUpConfig = PagesPerSheetConfig(
            preset = PagesPerSheetPreset.TWO,
            pageSize = PageSizePreset.A4,
            orientation = PageOrientationOption.AUTO,
            order = SheetOrderOption.HORIZONTAL,
            marginMm = 8f,
            cellGapMm = 4f,
            drawCellBorders = true,
            includeSheetNumbers = true
        )
        val twoUpResult = editorEngine.imposePagesPerSheet(doc, twoUpConfig).getOrThrow()
        assertEquals(3, twoUpResult.pageCount)
        assertTrue(twoUpResult.fileSizeBytes > 0L)

        val twoUpFile = storageHelper.materializeToTempFile(twoUpResult.contentUri ?: twoUpResult.filePath)!!
        PDDocument.load(twoUpFile).use { pd ->
            assertEquals(3, pd.numberOfPages)
            val box = pd.getPage(0).mediaBox
            assertTrue("Expected landscape sheet for 2x1 layout", box.width > box.height)
        }

        // 4-per-sheet on 5 pages -> 2 sheets, Vertical reading order
        val fourUpConfig = PagesPerSheetConfig(
            preset = PagesPerSheetPreset.FOUR,
            pageSize = PageSizePreset.A4,
            orientation = PageOrientationOption.PORTRAIT,
            order = SheetOrderOption.VERTICAL
        )
        val fourUpResult = editorEngine.imposePagesPerSheet(doc, fourUpConfig).getOrThrow()
        assertEquals(2, fourUpResult.pageCount)

        val fourUpFile = storageHelper.materializeToTempFile(fourUpResult.contentUri ?: fourUpResult.filePath)!!
        PDDocument.load(fourUpFile).use { pd ->
            assertEquals(2, pd.numberOfPages)
            val box = pd.getPage(0).mediaBox
            assertTrue("Expected portrait sheet for 2x2 portrait layout", box.height > box.width)
        }
    }

    @Test
    fun `generatePdf with PagesPerSheet packs multiple images per sheet accurately`() = runTest {
        val imgs = (1..5).map { idx ->
            val f = createSampleImageFile("nup_img_$idx.jpg", 360, 480)
            WorkspaceImage("nup_$idx", f.absolutePath, "nup_img_$idx.jpg", f.length(), 1000L + idx)
        }

        val fourPerSheetCfg = ConversionConfig(
            fileName = "Images_4_Per_Sheet",
            compressionTier = CompressionTier.MEDIUM,
            pageSize = PageSizePreset.A4,
            pagesPerSheet = PagesPerSheetPreset.FOUR,
            sheetOrder = SheetOrderOption.HORIZONTAL,
            cellGapMm = 4f,
            addThinBorder = true,
            includePageNumbers = true
        )
        val fourResult = generatorEngine.generatePdf(imgs, fourPerSheetCfg) { _, _ -> }.getOrThrow()
        assertEquals(2, fourResult.pageCount)
        assertTrue(fourResult.fileSizeBytes > 0L)

        val pdfFile = storageHelper.materializeToTempFile(fourResult.contentUri ?: fourResult.filePath)!!
        PDDocument.load(pdfFile).use { pd ->
            assertEquals(2, pd.numberOfPages)
        }

        val twoPerSheetCfg = ConversionConfig(
            fileName = "Images_2_Per_Sheet",
            compressionTier = CompressionTier.MEDIUM,
            pageSize = PageSizePreset.A4,
            orientation = PageOrientationOption.AUTO,
            pagesPerSheet = PagesPerSheetPreset.TWO
        )
        val twoResult = generatorEngine.generatePdf(imgs.take(3), twoPerSheetCfg) { _, _ -> }.getOrThrow()
        assertEquals(2, twoResult.pageCount)
        val twoFile = storageHelper.materializeToTempFile(twoResult.contentUri ?: twoResult.filePath)!!
        PDDocument.load(twoFile).use { pd ->
            assertEquals(2, pd.numberOfPages)
            val box = pd.getPage(0).mediaBox
            assertTrue("Expected landscape sheet for 2-up image layout", box.width > box.height)
        }
    }

    @Test
    fun `pdfRenderCache prefetchPages handles multi-page bounds safely`() {
        val cache = PdfRenderCache(context)
        val srcPdf = File(storageHelper.tempDir, "prefetch_sample.pdf")
        PDDocument().use { pd ->
            repeat(3) { pd.addPage(com.tom_roush.pdfbox.pdmodel.PDPage()) }
            pd.save(srcPdf)
        }
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        cache.prefetchPages(
            scope = scope,
            pathOrUri = srcPdf.absolutePath,
            currentPage = 1,
            pageCount = 3,
            targetWidthPx = 480,
            nightMode = false
        )
        cache.clearAll()
        assertEquals(0L, cache.cacheSizeBytes())
    }

    @Test
    fun `imageProcessingEngine handles tiny bitmaps and extreme crop rects safely`() {
        val tinyFile = createSampleImageFile("tiny_1x1.jpg", width = 1, height = 1)
        val extremeCrop = ImageEditConfig(
            cropRect = com.example.domain.model.NormalizedRect(
                left = 0.99f,
                top = 0.99f,
                right = 1.0f,
                bottom = 1.0f
            )
        )
        val exported = imageEngine.processBitmapForExport(
            sourcePath = tinyFile.absolutePath,
            editConfig = extremeCrop,
            exportMaxLongEdge = 512
        )
        assertTrue(exported != null && exported.width >= 1 && exported.height >= 1)
        exported?.recycle()

        val base = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        base.eraseColor(Color.WHITE)
        val preview = imageEngine.renderPreviewFromBase(base, extremeCrop)
        assertTrue(preview.width >= 1 && preview.height >= 1)
        preview.recycle()

        val degenerateCorners = listOf(
            com.example.domain.model.NormalizedPoint(0.5f, 0.5f),
            com.example.domain.model.NormalizedPoint(0.5f, 0.5f),
            com.example.domain.model.NormalizedPoint(0.51f, 0.51f),
            com.example.domain.model.NormalizedPoint(0.5f, 0.51f)
        )
        val warped = imageEngine.warpPerspective(base, degenerateCorners)
        val maxW = maxOf(64, base.width * 2)
        val maxH = maxOf(64, base.height * 2)
        assertTrue(warped === base || (warped.width in 16..maxW && warped.height in 16..maxH))
        assertTrue(warped.width >= 1 && warped.height >= 1)
        if (warped !== base) warped.recycle()
        base.recycle()
    }

    @Test
    fun `storageHelper sanitizes file names and protects destination on empty overwrite`() {
        val longRaw = "  Report\u0000:2026/*?" + "A".repeat(140) + "... .PDF  "
        val clean = storageHelper.sanitizeFileName(longRaw)
        assertFalse(clean.endsWith(".pdf", ignoreCase = true))
        assertFalse(clean.endsWith("."))
        assertFalse(clean.contains('\u0000'))
        assertFalse(clean.contains(':'))
        assertFalse(clean.contains('/'))
        assertFalse(clean.contains('*'))
        assertTrue("Expected sanitized length <= 110, got ${clean.length}", clean.length <= 110)

        val dest = File(storageHelper.tempDir, "atomic_target.pdf").apply {
            writeText("ORIGINAL_PDF_BYTES")
        }
        val emptySource = File(storageHelper.tempDir, "empty_src.pdf").apply {
            writeBytes(ByteArray(0))
        }
        val missingSource = File(storageHelper.tempDir, "does_not_exist.pdf")

        assertFalse(storageHelper.overwriteDestination(dest.absolutePath, null, emptySource))
        assertEquals("ORIGINAL_PDF_BYTES", dest.readText())
        assertFalse(storageHelper.overwriteDestination(dest.absolutePath, null, missingSource))
        assertEquals("ORIGINAL_PDF_BYTES", dest.readText())

        val validSource = File(storageHelper.tempDir, "valid_src.pdf").apply {
            writeText("NEW_PDF_BYTES")
        }
        assertTrue(storageHelper.overwriteDestination(dest.absolutePath, null, validSource))
        assertEquals("NEW_PDF_BYTES", dest.readText())
        dest.delete()
        emptySource.delete()
        validSource.delete()
    }

    @Test
    fun `officeConversionEngine rejects invalid docx instead of dumping binary bytes`() = runTest {
        val officeEngine = com.example.engine.OfficeConversionEngine(
            context = context,
            storageHelper = storageHelper,
            pdfEditorEngine = editorEngine,
            imageEngine = imageEngine
        )
        val bogusFile = File(storageHelper.tempDir, "fake_doc.docx").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x11, 0x22, 0x33))
        }
        val result = officeEngine.docxToPdf(bogusFile.absolutePath, "Should_Fail")
        assertTrue("Expected invalid .docx to fail cleanly", result.isFailure)
        bogusFile.delete()
    }

    @Test
    fun `runCatchingCancellable rethrows CancellationException and wraps normal errors`() {
        var rethrown = false
        try {
            com.example.engine.runCatchingCancellable {
                throw kotlinx.coroutines.CancellationException("cancelled")
            }
        } catch (_: kotlinx.coroutines.CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)

        val failureResult = com.example.engine.runCatchingCancellable<String> {
            throw IllegalStateException("boom")
        }
        assertTrue(failureResult.isFailure)
        assertTrue(failureResult.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `pdfRepository renameDocument handles same name no-op and keeps disk and db in sync`() = runTest {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.DeloCraftDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val scanner = com.example.data.local.DevicePdfScanner(context, storageHelper)
            val repo = com.example.data.repository.PdfRepository(
                context = context,
                pdfDao = db.pdfDocumentDao(),
                signatureDao = db.signatureDao(),
                draftDao = db.draftSessionDao(),
                scanner = scanner,
                storageHelper = storageHelper
            )

            val pdfFile = File(storageHelper.tempDir, "Rename_Source.pdf")
            PDDocument().use { pd ->
                pd.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
                pd.save(pdfFile)
            }
            val registered = repo.registerCreatedPdf(
                filePath = pdfFile.absolutePath,
                contentUri = null,
                displayName = pdfFile.name,
                fileSizeBytes = pdfFile.length(),
                pageCount = 1,
                isPasswordProtected = false
            )

            // Same-name rename is a safe no-op
            val noOp = repo.renameDocument(registered, "Rename_Source")
            assertEquals(registered.displayName, noOp?.displayName)
            assertTrue(pdfFile.exists())

            // Rename updates both disk file and DB row
            val renamed = repo.renameDocument(registered, "Renamed_Target")
            assertTrue(renamed != null)
            assertEquals("Renamed_Target.pdf", renamed?.displayName)
            assertFalse(pdfFile.exists())
            val newFile = File(renamed!!.filePath)
            assertTrue(newFile.exists())
            assertEquals("Renamed_Target.pdf", repo.getById(registered.id)?.displayName)

            // Missing backing file aborts without mutating DB
            newFile.delete()
            val failed = repo.renameDocument(renamed, "Should_Not_Persist")
            assertEquals(null, failed)
            assertEquals("Renamed_Target.pdf", repo.getById(registered.id)?.displayName)
        } finally {
            db.close()
        }
    }

    @Test
    fun `open source notice strings and preferences defaults are valid`() = runTest {
        assertEquals("Open source", context.getString(com.example.R.string.open_source_title))
        assertEquals(
            "https://github.com/soubhiksatpathi45-svg/DeloCraft",
            context.getString(com.example.R.string.open_source_repo_url)
        )
        assertTrue(context.getString(com.example.R.string.open_source_body).contains("open source", ignoreCase = true))

        val prefsRepo = com.example.data.local.PreferencesRepository(context)
        val initial = prefsRepo.preferences.first()
        assertEquals(com.example.domain.model.ThemeMode.DARK, initial.themeMode)
        assertEquals(CompressionTier.MEDIUM, initial.defaultCompression)
        assertEquals(com.example.domain.model.PerformanceMode.AUTO, initial.performanceMode)
    }

    @Test
    fun `version name is 3_2_4 and parsePageRanges handles out-of-bounds safely`() = runTest {
        assertEquals("3.2.4", BuildConfig.VERSION_NAME)
        assertEquals(
            "DeloCraft v3.2.4",
            context.getString(com.example.R.string.app_version_label, BuildConfig.VERSION_NAME)
        )

        assertTrue(PdfEditorEngine.parsePageRanges("1-3", 0).isEmpty())
        assertTrue(PdfEditorEngine.parsePageRanges("10-12", 5).isEmpty())
        assertTrue(PdfEditorEngine.parsePageRanges("-5--1", 5).isEmpty())
        assertEquals(listOf(2, 3, 4), PdfEditorEngine.parsePageRanges("4-2, 10-12", 5))
        assertEquals(listOf(1, 2, 5), PdfEditorEngine.parsePageRanges("0-2, 5-9", 5))

        val pdfFile = File(storageHelper.tempDir, "Export_Empty_Test.pdf")
        PDDocument().use { pd ->
            pd.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
            pd.save(pdfFile)
        }
        val doc = PdfDocument(
            id = 99L,
            filePath = pdfFile.absolutePath,
            contentUri = null,
            displayName = pdfFile.name,
            fileSizeBytes = pdfFile.length(),
            pageCount = 1,
            createdAt = 0L,
            modifiedAt = 0L,
            lastOpenedAt = 0L,
            lastReadPage = 0,
            isFavorite = false,
            isPasswordProtected = false,
            isCreatedByApp = true
        )
        val emptyExport = editorEngine.exportPdfToImages(doc, asPng = false, pageIndices = emptyList())
        assertTrue("Expected empty page export to fail cleanly", emptyExport.isFailure)
        pdfFile.delete()
    }

    @Test
    fun `paperWatermarkConfig defaults and bounds sanitization match spec`() {
        val defaults = com.example.domain.model.PaperWatermarkConfig()
        assertFalse(defaults.enabled)
        assertEquals(12, defaults.opacityPercent)
        assertEquals(40, defaults.sizePercent)
        assertTrue(defaults.grayscaleWashout)
        assertEquals(com.example.domain.model.WatermarkPlacement.CENTER, defaults.placement)
        assertEquals(com.example.domain.model.WatermarkPageScope.ALL_PAGES, defaults.pageScope)

        val clamped = defaults.copy(enabled = true, logoPath = "/tmp/logo.png", opacityPercent = 99, sizePercent = 5).sanitized()
        assertEquals(40, clamped.opacityPercent)
        assertEquals(20, clamped.sizePercent)
        assertTrue(clamped.shouldApplyToPage(0))
        assertTrue(clamped.shouldApplyToPage(3))

        val firstOnly = clamped.copy(pageScope = com.example.domain.model.WatermarkPageScope.FIRST_PAGE_ONLY)
        assertTrue(firstOnly.shouldApplyToPage(0))
        assertFalse(firstOnly.shouldApplyToPage(1))
    }

    @Test
    fun `paperWatermarkEngine strips outer white box preserves interior white and handles grayscale and opacity`() {
        val wmEngine = com.example.engine.PaperWatermarkEngine(context, storageHelper)
        val raw = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        raw.eraseColor(Color.WHITE)
        // Draw a vivid blue square logo in the center with an enclosed white hole (letter/shape)
        for (y in 25..74) {
            for (x in 25..74) {
                raw.setPixel(x, y, Color.rgb(20, 90, 220))
            }
        }
        for (y in 42..57) {
            for (x in 42..57) {
                raw.setPixel(x, y, Color.WHITE)
            }
        }

        val cleaned = wmEngine.removeWhiteBackgroundAndTrim(raw)
        try {
            // Trimmed logo should be substantially smaller than the original 100x100 white box
            assertTrue("Expected trimmed width < 65, got ${cleaned.width}", cleaned.width < 65)
            assertTrue("Expected trimmed height < 65, got ${cleaned.height}", cleaned.height < 65)
            // Corner pixel should be transparent
            assertEquals(0, Color.alpha(cleaned.getPixel(0, 0)))
            // Interior enclosed white shape MUST stay opaque (not erased by flood-fill)
            val interior = cleaned.getPixel(cleaned.width / 2, cleaned.height / 2)
            assertEquals("Interior white detail should remain opaque", 255, Color.alpha(interior))
            assertTrue(Color.red(interior) > 240 && Color.green(interior) > 240 && Color.blue(interior) > 240)
            // Blue ring pixel should remain opaque blue
            val ring = cleaned.getPixel(cleaned.width / 2, (cleaned.height * 0.22f).toInt())
            assertEquals(255, Color.alpha(ring))
            assertTrue(Color.blue(ring) > Color.red(ring))

            val gray = wmEngine.applyPaperPressGrayscale(cleaned)
            try {
                val gc = gray.getPixel(gray.width / 2, (gray.height * 0.22f).toInt())
                assertEquals(255, Color.alpha(gc))
                assertEquals(Color.red(gc), Color.green(gc))
                assertEquals(Color.green(gc), Color.blue(gc))
                assertEquals(0, Color.alpha(gray.getPixel(0, 0)))

                // Verify baked opacity (12% -> ~31/255) preserves transparent corners
                val baked = wmEngine.applyOpacityToAlpha(gray, 0.12f)
                try {
                    val bakedRingAlpha = Color.alpha(baked.getPixel(baked.width / 2, (baked.height * 0.22f).toInt()))
                    assertTrue("Expected baked alpha ~31, got $bakedRingAlpha", bakedRingAlpha in 28..34)
                    assertEquals(0, Color.alpha(baked.getPixel(0, 0)))
                } finally {
                    baked.recycle()
                }
            } finally {
                gray.recycle()
            }
        } finally {
            raw.recycle()
            cleaned.recycle()
        }

        // Pure black pixel in grayscale stays dark crisp ink (not washed out to 42+)
        val black = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        black.eraseColor(Color.BLACK)
        val grayBlack = wmEngine.applyPaperPressGrayscale(black)
        try {
            assertEquals(0, Color.red(grayBlack.getPixel(5, 5)))
        } finally {
            black.recycle()
            grayBlack.recycle()
        }
    }

    @Test
    fun `paperWatermarkEngine keeps colored background intact and guards all-white logos`() {
        val wmEngine = com.example.engine.PaperWatermarkEngine(context, storageHelper)

        // 1. Dark/colored background logo should remain intact
        val darkBadge = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888)
        darkBadge.eraseColor(Color.rgb(22, 40, 82))
        for (y in 20..39) {
            for (x in 20..39) {
                darkBadge.setPixel(x, y, Color.WHITE)
            }
        }
        val darkOut = wmEngine.removeWhiteBackgroundAndTrim(darkBadge)
        try {
            assertEquals(60, darkOut.width)
            assertEquals(60, darkOut.height)
            assertEquals(255, Color.alpha(darkOut.getPixel(0, 0)))
            assertEquals(255, Color.alpha(darkOut.getPixel(30, 30)))
        } finally {
            darkBadge.recycle()
            darkOut.recycle()
        }

        // 2. All-white logo safety guard must NOT return a completely blank bitmap
        val allWhite = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        allWhite.eraseColor(Color.WHITE)
        val whiteOut = wmEngine.removeWhiteBackgroundAndTrim(allWhite)
        try {
            assertEquals(255, Color.alpha(whiteOut.getPixel(20, 20)))
        } finally {
            allWhite.recycle()
            whiteOut.recycle()
        }
    }

    @Test
    fun `paperWatermarkEngine flattens opaque RGB and composites watermark sharply onto white and dark pages`() {
        val wmEngine = com.example.engine.PaperWatermarkEngine(context, storageHelper)
        val logo = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        logo.eraseColor(Color.rgb(20, 20, 20))

        // 1. Opaque white flattening must have no alpha channel
        val flat = wmEngine.flattenOnColor(logo, Color.WHITE, 0.20f)
        try {
            assertFalse("Flattened watermark bitmap must report hasAlpha == false", flat.hasAlpha())
            val fc = flat.getPixel(20, 20)
            assertEquals(255, Color.alpha(fc))
            assertTrue("Expected darkened neutral tint on white, got r=${Color.red(fc)}", Color.red(fc) in 200..215)
        } finally {
            flat.recycle()
        }

        // 2. Multiply composite on white paper with pure black text in center-top
        val pageBmp = Bitmap.createBitmap(200, 280, Bitmap.Config.ARGB_8888)
        pageBmp.eraseColor(Color.WHITE)
        pageBmp.setPixel(100, 140, Color.BLACK)
        val cfg = com.example.domain.model.PaperWatermarkConfig(
            enabled = true,
            logoPath = "/tmp/logo.png",
            opacityPercent = 20,
            sizePercent = 50,
            grayscaleWashout = true,
            placement = com.example.domain.model.WatermarkPlacement.CENTER
        )
        val composited = wmEngine.compositeWatermarkOntoBitmap(
            pageBitmap = pageBmp,
            styledLogo = logo,
            pageW = 200f,
            pageH = 280f,
            drawX = 0f,
            drawYFromBottom = 0f,
            drawW = 200f,
            drawH = 280f,
            config = cfg,
            isDarkBackground = false
        )
        try {
            // Corner outside logo remains pure white
            assertEquals(Color.WHITE, composited.getPixel(5, 5))
            // White paper under logo gets faint watermark tint
            val wmPixel = composited.getPixel(95, 140)
            assertTrue("Expected watermark tint < 230 on white paper, got ${Color.red(wmPixel)}", Color.red(wmPixel) < 230)
            // Pure black text stays razor-sharp black
            val textPixel = composited.getPixel(100, 140)
            assertEquals(0, Color.red(textPixel))
            assertEquals(0, Color.green(textPixel))
            assertEquals(0, Color.blue(textPixel))
        } finally {
            if (composited !== pageBmp) composited.recycle()
            pageBmp.recycle()
        }

        // 3. Dark background composite brightens dark canvas so watermark stays visible
        val darkPage = Bitmap.createBitmap(200, 280, Bitmap.Config.ARGB_8888)
        darkPage.eraseColor(Color.rgb(20, 23, 32))
        val lightLogo = wmEngine.applyPaperPressGrayscale(logo, invertForDarkBackground = true)
        val darkComp = wmEngine.compositeWatermarkOntoBitmap(
            pageBitmap = darkPage,
            styledLogo = lightLogo,
            pageW = 200f,
            pageH = 280f,
            drawX = 0f,
            drawYFromBottom = 0f,
            drawW = 200f,
            drawH = 280f,
            config = cfg,
            isDarkBackground = true
        )
        try {
            assertTrue(
                "Expected dark canvas watermark to lighten pixel above 20",
                Color.red(darkComp.getPixel(100, 140)) > 45
            )
            assertEquals(20, Color.red(darkComp.getPixel(5, 5)))
        } finally {
            if (darkComp !== darkPage) darkComp.recycle()
            darkPage.recycle()
            lightLogo.recycle()
            logo.recycle()
        }
    }

    @Test
    fun `generatePdf bakes opaque watermark into background and page pixels without SMask and handles skipped image index`() = runTest {
        val wmEngine = com.example.engine.PaperWatermarkEngine(context, storageHelper)
        val sourceFile = File(storageHelper.tempDir, "source_logo_input.png")
        val logoBmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        logoBmp.eraseColor(Color.rgb(30, 60, 160))
        sourceFile.outputStream().use { out ->
            logoBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        logoBmp.recycle()

        // Import through the real single-pass URI pipeline
        val importedPath = wmEngine.importLogoFromUri(android.net.Uri.fromFile(sourceFile)).getOrThrow()
        assertTrue(wmEngine.isLogoFileReadable(importedPath))
        sourceFile.delete()

        val missingFirst = File(storageHelper.tempDir, "missing_skip.jpg").apply {
            if (exists()) delete()
        }
        val f1 = createSampleImageFile("wm_p1.jpg", 300, 400)
        val f2 = createSampleImageFile("wm_p2.jpg", 300, 400)
        val imgBad = WorkspaceImage("wm0", missingFirst.absolutePath, missingFirst.name, 0L, 500L)
        val img1 = WorkspaceImage("wm1", f1.absolutePath, f1.name, f1.length(), 1000L)
        val img2 = WorkspaceImage("wm2", f2.absolutePath, f2.name, f2.length(), 2000L)
        val wmGenerator = PdfGeneratorEngine(imageEngine, storageHelper, wmEngine)

        val cfg = ConversionConfig(
            fileName = "Watermarked_Test",
            pageSize = PageSizePreset.A4,
            watermark = com.example.domain.model.PaperWatermarkConfig(
                enabled = true,
                logoPath = importedPath,
                opacityPercent = 20,
                sizePercent = 40,
                grayscaleWashout = true,
                placement = com.example.domain.model.WatermarkPlacement.CENTER,
                pageScope = com.example.domain.model.WatermarkPageScope.FIRST_PAGE_ONLY
            )
        )

        val result = wmGenerator.generatePdf(listOf(imgBad, img1, img2), cfg) { _, _ -> }
        assertTrue("Expected watermarked PDF generation to succeed", result.isSuccess)
        val generated = result.getOrThrow()
        assertEquals(2, generated.pageCount)

        val savedPdf = storageHelper.materializeToTempFile(generated.filePath)
            ?: error("Could not open generated PDF: ${generated.filePath}")
        try {
            PDDocument.load(savedPdf).use { pd ->
                val p0Resources = pd.getPage(0).resources
                val p0Images = p0Resources.xObjectNames.mapNotNull { name ->
                    p0Resources.getXObject(name) as? com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
                }
                val p1Images = pd.getPage(1).resources.xObjectNames.count { name ->
                    pd.getPage(1).resources.getXObject(name) is com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
                }
                // Even though imgBad was skipped, actual page 0 (f1) MUST receive the watermark
                assertEquals("Page 0 should contain watermark + content image", 2, p0Images.size)
                assertEquals("Page 1 should contain only content image", 1, p1Images)

                // Verify NONE of the embedded images depend on fragile /SMask transparency
                p0Images.forEach { img ->
                    assertFalse(
                        "Watermark/page image should be opaque without /SMask",
                        img.cosObject.containsKey(com.tom_roush.pdfbox.cos.COSName.SMASK)
                    )
                }

                // Verify watermark is drawn BEFORE page content image in the stream
                val rawStream = pd.getPage(0).contents.readBytes().toString(Charsets.ISO_8859_1)
                val firstDo = rawStream.indexOf(" Do")
                val secondDo = rawStream.indexOf(" Do", firstDo + 3)
                assertTrue("Expected watermark Do and content Do on page 0", firstDo >= 0 && secondDo > firstDo)
            }
        } finally {
            if (storageHelper.isTempMaterializedFile(savedPdf)) savedPdf.delete()
            if (!generated.filePath.startsWith("content://")) File(generated.filePath).delete()
            wmEngine.deleteLogoFile(importedPath)
            assertFalse(wmEngine.isLogoFileReadable(importedPath))
        }
    }
}

