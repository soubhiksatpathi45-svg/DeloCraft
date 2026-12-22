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
import com.example.domain.model.PdfDocument
import com.example.domain.model.ScalingOption
import com.example.domain.model.WorkspaceImage
import com.example.engine.ImageProcessingEngine
import com.example.engine.PdfEditorEngine
import com.example.engine.PdfGeneratorEngine
import com.example.engine.SocialLinkHelper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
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
        val scene = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scene)
        canvas.drawColor(Color.rgb(28, 32, 40)) // dark desk
        val pagePaint = android.graphics.Paint().apply { color = Color.rgb(245, 245, 242) }
        // White page occupying [0.15..0.85] x [0.12..0.88]
        canvas.drawRect(45f, 48f, 255f, 352f, pagePaint)

        val corners = imageEngine.autoDetectPageBounds(scene)
        scene.recycle()

        assertEquals(4, corners.size)
        assertTrue("Expected TL.x near 0.15, got ${corners[0].x}", corners[0].x in 0.08f..0.24f)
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
}
