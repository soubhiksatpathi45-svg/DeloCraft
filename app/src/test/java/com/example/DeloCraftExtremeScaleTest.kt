package com.example

import android.content.Context
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DeloCraftDatabase
import com.example.data.local.DevicePdfScanner
import com.example.data.local.StorageHelper
import com.example.data.repository.PdfRepository
import com.example.domain.model.CompressionTier
import com.example.domain.model.ConversionConfig
import com.example.domain.model.DocumentFilter
import com.example.domain.model.ImageEditConfig
import com.example.domain.model.PageSizePreset
import com.example.domain.model.PagesPerSheetPreset
import com.example.domain.model.PaperWatermarkConfig
import com.example.domain.model.PerformanceMode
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
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeloCraftExtremeScaleTest {

    companion object {
        private const val ONE_GB = 1024L * 1024L * 1024L
        private const val HUNDRED_FIVE_GB = 105L * ONE_GB
        private const val ONE_TB = 1024L * ONE_GB
        private const val LARGE_IMAGE_COUNT = 2050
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
        val tempFileOnlyProfile = DevicePerformanceProfile.fromMetrics(
            mode = PerformanceMode.LITE,
            isLowRamDevice = true,
            memoryClassMb = 128,
            cpuCores = 4
        )
        generatorEngine = PdfGeneratorEngine(
            imageEngine = imageEngine,
            storageHelper = storageHelper,
            watermarkEngine = watermarkEngine,
            performanceProfileProvider = { tempFileOnlyProfile }
        )
        editorEngine = PdfEditorEngine(context, storageHelper, imageEngine)
        officeEngine = OfficeConversionEngine(context, storageHelper, editorEngine, imageEngine)
    }

    private fun createTinyJpg(name: String, width: Int = 24, height: Int = 32, color: Int = Color.WHITE): File {
        val file = File(storageHelper.tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun `convert 2050 images into a single valid PDF with temp-file-only memory`() = runBlocking {
        val sharedImg = createTinyJpg("scale_2050_src.jpg", 24, 32, Color.rgb(245, 248, 255))
        val images = List(LARGE_IMAGE_COUNT) { idx ->
            WorkspaceImage(
                id = "img_$idx",
                sourcePath = sharedImg.absolutePath,
                displayName = "page_$idx.jpg",
                sizeBytes = sharedImg.length(),
                dateAddedMs = 1_700_000_000_000L + idx
            )
        }
        try {
            val estBytes = generatorEngine.estimateOutputSizeBytes(images, CompressionTier.LOW)
            assertTrue("Expected positive size estimate for 2050 images, got $estBytes", estBytes > 0L)

            val lastProgress = AtomicInteger(0)
            val result = generatorEngine.generatePdf(
                images = images,
                config = ConversionConfig(
                    fileName = "Scale_2050_Images",
                    compressionTier = CompressionTier.LOW,
                    pageSize = PageSizePreset.A4,
                    includePageNumbers = true
                )
            ) { current, total ->
                assertEquals(LARGE_IMAGE_COUNT, total)
                lastProgress.set(current)
            }

            assertTrue("Expected 2050-image PDF generation to succeed", result.isSuccess)
            val generated = result.getOrThrow()
            assertEquals(LARGE_IMAGE_COUNT, generated.pageCount)
            assertEquals(LARGE_IMAGE_COUNT, lastProgress.get())
            assertTrue(generated.fileSizeBytes > 0L)

            val pdfFile = storageHelper.materializeToTempFile(generated.contentUri ?: generated.filePath)
                ?: error("Could not materialize generated 2050-page PDF")
            try {
                PDDocument.load(pdfFile).use { pd ->
                    assertEquals(LARGE_IMAGE_COUNT, pd.numberOfPages)
                }
            } finally {
                if (storageHelper.isTempMaterializedFile(pdfFile)) pdfFile.delete()
                else if (!generated.filePath.startsWith("content://")) pdfFile.delete()
            }
        } finally {
            sharedImg.delete()
        }
    }

    @Test
    fun `convert 2050 images into 4-per-sheet N-up PDF producing 513 sheets`() = runBlocking {
        val sharedImg = createTinyJpg("scale_2050_nup_src.jpg", 20, 28, Color.WHITE)
        val images = List(LARGE_IMAGE_COUNT) { idx ->
            WorkspaceImage(
                id = "nup_$idx",
                sourcePath = sharedImg.absolutePath,
                displayName = "nup_$idx.jpg",
                sizeBytes = sharedImg.length(),
                dateAddedMs = 1_700_000_000_000L + idx
            )
        }
        try {
            val result = generatorEngine.generatePdf(
                images = images,
                config = ConversionConfig(
                    fileName = "Scale_2050_FourUp",
                    compressionTier = CompressionTier.LOW,
                    pageSize = PageSizePreset.A4,
                    pagesPerSheet = PagesPerSheetPreset.FOUR,
                    includePageNumbers = true
                )
            ) { _, _ -> }

            assertTrue("Expected 2050-image 4-up PDF generation to succeed", result.isSuccess)
            val generated = result.getOrThrow()
            val expectedSheets = (LARGE_IMAGE_COUNT + 3) / 4 // 513
            assertEquals(expectedSheets, generated.pageCount)
            assertTrue(generated.fileSizeBytes > 0L)

            val pdfFile = storageHelper.materializeToTempFile(generated.contentUri ?: generated.filePath)
                ?: error("Could not materialize generated 513-sheet PDF")
            try {
                PDDocument.load(pdfFile).use { pd ->
                    assertEquals(expectedSheets, pd.numberOfPages)
                }
            } finally {
                if (storageHelper.isTempMaterializedFile(pdfFile)) pdfFile.delete()
                else if (!generated.filePath.startsWith("content://")) pdfFile.delete()
            }
        } finally {
            sharedImg.delete()
        }
    }

    @Test
    fun `100GB plus and 1TB file metadata overflow guards and materialize protection`() = runBlocking {
        // 1. Formatting 100GB+, 1TB+, and boundary values
        assertEquals("105.0 GB", StorageHelper.formatFileSize(HUNDRED_FIVE_GB))
        assertEquals("1.0 TB", StorageHelper.formatFileSize(ONE_TB))
        assertEquals("0 B", StorageHelper.formatFileSize(-100L))
        assertTrue(StorageHelper.formatFileSize(Long.MAX_VALUE).endsWith("TB"))

        // 2. hasSufficientStorage must NEVER overflow on Long.MAX_VALUE or 100GB+
        assertFalse(storageHelper.hasSufficientStorage(-1L))
        assertFalse(storageHelper.hasSufficientStorage(Long.MAX_VALUE))
        assertFalse(storageHelper.hasSufficientStorage(Long.MAX_VALUE - 1024L))
        assertFalse(storageHelper.hasSufficientStorage(ONE_TB * 1024L))

        // 3. materializeToTempFile refuses content:// URI reporting a huge size exceeding free disk
        val authority = "com.example.mock.hugeprovider"
        val hugeUri = Uri.parse("content://$authority/documents/huge_105gb.pdf")
        val reportedOversize = maxOf(HUNDRED_FIVE_GB, context.filesDir.usableSpace + ONE_GB)
        val provider = HugeSizeContentProvider(reportedOversize).apply { onCreate() }
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, provider)
        val shadowResolver = Shadows.shadowOf(context.contentResolver)
        shadowResolver.registerInputStream(hugeUri, java.io.ByteArrayInputStream(byteArrayOf(0x25, 0x50, 0x44, 0x46)))
        assertNull(
            "Expected materializeToTempFile to refuse an oversized content URI when free disk is smaller",
            storageHelper.materializeToTempFile(hugeUri.toString())
        )

        // 4. PdfRenderCache key determinism for 105 GB file metadata without Int overflow
        val cache = PdfRenderCache(context)
        val keyA = PdfRenderCache.computeBaseThumbnailKey("/storage/huge_105gb.pdf", 1_700_000_000_000L, HUNDRED_FIVE_GB)
        val keyB = PdfRenderCache.computeBaseThumbnailKey("/storage/huge_105gb.pdf", 1_700_000_000_000L, HUNDRED_FIVE_GB)
        assertEquals(keyA, keyB)
        assertNull(cache.getCachedThumbnail("/storage/huge_105gb.pdf", 0, 120, 1_700_000_000_000L, HUNDRED_FIVE_GB, 160))
        cache.clearAll()

        // 5. Room DB preserves 105 GB Long size and 100,000 page count with zero truncation
        val db = Room.inMemoryDatabaseBuilder(context, DeloCraftDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = PdfRepository(
                context = context,
                pdfDao = db.pdfDocumentDao(),
                signatureDao = db.signatureDao(),
                draftDao = db.draftSessionDao(),
                scanner = DevicePdfScanner(context, storageHelper),
                storageHelper = storageHelper
            )
            val created = repo.registerCreatedPdf(
                filePath = "/storage/huge_105gb.pdf",
                contentUri = null,
                displayName = "huge_105gb.pdf",
                fileSizeBytes = HUNDRED_FIVE_GB,
                pageCount = 100_000,
                isPasswordProtected = false
            )
            val reloaded = repo.getById(created.id)
            assertNotNull(reloaded)
            assertEquals(HUNDRED_FIVE_GB, reloaded!!.fileSizeBytes)
            assertEquals(100_000, reloaded.pageCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `extreme edge cases across page ranges watermark image aspects and office tools`() = runBlocking {
        // 1. 100,000-page PDF range parsing
        val parsed = PdfEditorEngine.parsePageRanges("1, 500-505, 99999-100005", maxPages = 100_000)
        assertEquals(listOf(1, 500, 501, 502, 503, 504, 505, 99999, 100000), parsed)

        // 2. Watermark scope on page index 99,999
        val wmAll = PaperWatermarkConfig(enabled = true, logoPath = "/tmp/l.png", pageScope = WatermarkPageScope.ALL_PAGES)
        val wmFirst = wmAll.copy(pageScope = WatermarkPageScope.FIRST_PAGE_ONLY)
        assertTrue(wmAll.shouldApplyToPage(99_999))
        assertFalse(wmFirst.shouldApplyToPage(99_999))

        // 3. Tiled watermark composite on extreme aspect ratio bitmap (1000x16)
        val wide = Bitmap.createBitmap(1000, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val logo = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(40, 80, 180)) }
        val tiledCfg = PaperWatermarkConfig(
            enabled = true,
            logoPath = "/tmp/l.png",
            opacityPercent = 18,
            sizePercent = 40,
            placement = WatermarkPlacement.TILED
        )
        val compWide = watermarkEngine.compositeWatermarkOntoBitmap(
            pageBitmap = wide,
            styledLogo = logo,
            pageW = 1000f,
            pageH = 16f,
            drawX = 0f,
            drawYFromBottom = 0f,
            drawW = 1000f,
            drawH = 16f,
            config = tiledCfg,
            isDarkBackground = false
        )
        try {
            assertEquals(1000, compWide.width)
            assertEquals(16, compWide.height)
        } finally {
            if (compWide !== wide) compWide.recycle()
            wide.recycle()
            logo.recycle()
        }

        // 4. Image engine on tall extreme aspect ratio (16x1000) across all filters
        val tall = Bitmap.createBitmap(16, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(220, 225, 230)) }
        try {
            DocumentFilter.entries.forEach { filter ->
                val out = imageEngine.renderPreviewFromBase(tall, ImageEditConfig(filter = filter))
                assertTrue(out.width >= 1 && out.height >= 1)
                out.recycle()
            }
        } finally {
            tall.recycle()
        }

        // 5. Office conversion graceful failure on missing/empty files
        val emptyDocx = File(storageHelper.tempDir, "empty_extreme.docx").apply { writeBytes(ByteArray(0)) }
        val emptyPptx = File(storageHelper.tempDir, "empty_extreme.pptx").apply { writeBytes(ByteArray(0)) }
        try {
            assertTrue(officeEngine.docxToPdf(emptyDocx.absolutePath, "EmptyDoc").isFailure)
            assertTrue(officeEngine.pptToPdf(emptyPptx.absolutePath, "EmptyPpt").isFailure)
        } finally {
            emptyDocx.delete()
            emptyPptx.delete()
        }
    }

    @Test
    fun `real 1_2TB sparse PDF survives scanner storage guards render cache and Room DB without OOM or hang`() = runBlocking {
        val targetBytes = 1200L * ONE_GB // 1,288,490,188,800 bytes (~1.2 TB)
        val scanRoot = File(storageHelper.tempDir, "sparse_1tb_root").apply {
            deleteRecursively()
            mkdirs()
        }
        val sparsePdf = File(scanRoot, "one_point_two_tb.pdf")
        val cache = PdfRenderCache(context)
        val db = Room.inMemoryDatabaseBuilder(context, DeloCraftDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            // Write a valid minimal PDF header and extend logical file size to 1.2 TB as a sparse file
            java.io.RandomAccessFile(sparsePdf, "rw").use { raf ->
                raf.write("%PDF-1.4\n% DeloCraft 1.2TB sparse stress file\n".toByteArray(Charsets.US_ASCII))
                raf.setLength(targetBytes)
            }
            assertEquals("Sparse file must report real 1.2 TB logical length", targetBytes, sparsePdf.length())

            // 1. StorageHelper formatting and free-space guard on the real file length
            assertEquals("1.2 TB", StorageHelper.formatFileSize(sparsePdf.length()))
            assertFalse(storageHelper.hasSufficientStorage(sparsePdf.length()))
            assertNull(
                "materializeToTempFile must refuse file:// 1.2 TB file instead of copying it",
                storageHelper.materializeToTempFile(Uri.fromFile(sparsePdf).toString())
            )

            // 2. DevicePdfScanner must discover it quickly without reading 1.2 TB into PDFBox/RAM
            val scanner = DevicePdfScanner(context, storageHelper)
            val discovered = linkedMapOf<String, com.example.data.local.ScannedPdfInfo>()
            val scanStartMs = System.currentTimeMillis()
            scanner.scanDirectoryRecursive(scanRoot, discovered)
            val scanElapsedMs = System.currentTimeMillis() - scanStartMs
            assertEquals(1, discovered.size)
            val info = discovered[sparsePdf.absolutePath]
            assertNotNull(info)
            assertEquals(targetBytes, info!!.fileSizeBytes)
            assertTrue("Expected fast scanner guard (< 5000ms), took ${scanElapsedMs}ms", scanElapsedMs < 5000L)

            // 3. PdfRenderCache thumbnail & full-page render attempts must fail gracefully without OOM/hang
            kotlinx.coroutines.withTimeout(10_000L) {
                val thumb = cache.renderThumbnail(
                    pathOrUri = sparsePdf.absolutePath,
                    pageIndex = 0,
                    targetWidthPx = 120,
                    lastModified = info.modifiedAt,
                    fileSizeBytes = info.fileSizeBytes,
                    targetHeightPx = 160
                )
                assertNull(thumb)
                val page = cache.renderPage(
                    pathOrUri = sparsePdf.absolutePath,
                    pageIndex = 0,
                    targetWidthPx = 720,
                    nightMode = false
                )
                assertNull(page)
            }

            // 4. Room DB persists & retrieves the real 1.2 TB file size accurately
            val repo = PdfRepository(
                context = context,
                pdfDao = db.pdfDocumentDao(),
                signatureDao = db.signatureDao(),
                draftDao = db.draftSessionDao(),
                scanner = scanner,
                storageHelper = storageHelper
            )
            val saved = repo.registerCreatedPdf(
                filePath = sparsePdf.absolutePath,
                contentUri = null,
                displayName = sparsePdf.name,
                fileSizeBytes = sparsePdf.length(),
                pageCount = 1,
                isPasswordProtected = false
            )
            val reloaded = repo.getById(saved.id)
            assertNotNull(reloaded)
            assertEquals(targetBytes, reloaded!!.fileSizeBytes)
        } finally {
            cache.clearAll()
            db.close()
            sparsePdf.delete()
            scanRoot.deleteRecursively()
        }
    }
}

private class HugeSizeContentProvider(private val reportedSizeBytes: Long) : android.content.ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): android.database.Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
        addRow(arrayOf<Any>("huge_105gb.pdf", reportedSizeBytes))
    }
    override fun getType(uri: Uri): String = "application/pdf"
    override fun insert(uri: Uri, values: android.content.ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: android.content.ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
