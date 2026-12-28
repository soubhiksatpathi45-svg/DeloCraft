package com.example.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StorageHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PdfOcrEngineTest {

    private lateinit var engine: PdfOcrEngine

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val storageHelper = StorageHelper(context)
        val imageEngine = ImageProcessingEngine(context)
        val editorEngine = PdfEditorEngine(context, storageHelper, imageEngine)
        engine = PdfOcrEngine(context, storageHelper, editorEngine)
    }

    @Test
    fun parsePageSelection_parsesRangesDuplicatesAndClamps() {
        assertEquals(listOf(0, 1, 2, 4, 7), engine.parsePageSelection("1-3, 5, 8, 2", pageCount = 10))
        assertEquals(listOf(0, 1, 2), engine.parsePageSelection("3-1", pageCount = 5))
        assertEquals(listOf(3, 4), engine.parsePageSelection("4-20", pageCount = 5))
        assertTrue(engine.parsePageSelection("   ", pageCount = 5).isEmpty())
        assertTrue(engine.parsePageSelection("1-3", pageCount = 0).isEmpty())
        assertTrue(engine.parsePageSelection("abc, 99", pageCount = 5).isEmpty())
    }

    @Test
    fun countWords_handlesWhitespaceAndEmptyStrings() {
        assertEquals(0, engine.countWords(""))
        assertEquals(0, engine.countWords("   \n\t  "))
        assertEquals(4, engine.countWords("Hello   ML Kit\nOCR"))
        assertEquals(1, engine.countWords("Single"))
    }

    @Test
    fun buildDocumentResult_combinesSingleAndMultiPageText() {
        val singlePage = engine.buildDocumentResult(
            documentName = "Receipt.pdf",
            pages = listOf(OcrPageResult(pageIndex = 0, text = "Total 42.00", blockCount = 1, wordCount = 2))
        )
        assertEquals("Total 42.00", singlePage.fullText)
        assertEquals(2, singlePage.totalWords)
        assertEquals("Total 42.00".length, singlePage.totalCharacters)

        val multiPage = engine.buildDocumentResult(
            documentName = "Contract.pdf",
            pages = listOf(
                OcrPageResult(pageIndex = 0, text = "Page one text", blockCount = 1, wordCount = 3),
                OcrPageResult(pageIndex = 2, text = "", blockCount = 0, wordCount = 0)
            )
        )
        assertTrue(multiPage.fullText.contains("— Page 1 —"))
        assertTrue(multiPage.fullText.contains("Page one text"))
        assertTrue(multiPage.fullText.contains("— Page 3 —"))
        assertTrue(multiPage.fullText.contains("(No text detected)"))
        assertEquals(3, multiPage.totalWords)
        assertEquals("Page one text".length, multiPage.totalCharacters)
    }
}
