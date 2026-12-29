package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineTranslationEngineTest {

    @Test
    fun splitIntoTranslationChunks_splitsLongParagraphSafely() {
        val sentence = "DeloCraft translates documents completely offline on budget devices. "
        val longText = sentence.repeat(20)
        val chunks = OfflineTranslationEngine.splitIntoTranslationChunks(longText, maxChars = 450)
        assertTrue("Expected multiple chunks for long text", chunks.size >= 3)
        chunks.forEach { chunk ->
            assertTrue("Chunk exceeded max size: ${chunk.length}", chunk.length <= 450)
        }
    }

    @Test
    fun splitIntoTranslationChunks_preservesParagraphBoundaries() {
        val text = "First paragraph here.\n\nSecond paragraph here.\n\n\nThird paragraph."
        val chunks = OfflineTranslationEngine.splitIntoTranslationChunks(text, maxChars = 450)
        assertEquals(3, chunks.size)
        assertEquals("First paragraph here.", chunks[0])
        assertEquals("Second paragraph here.", chunks[1])
        assertEquals("Third paragraph.", chunks[2])
    }

    @Test
    fun isTranslatableChunk_skipsNumbersAndPunctuation() {
        assertFalse(OfflineTranslationEngine.isTranslatableChunk("12345 - 67890"))
        assertFalse(OfflineTranslationEngine.isTranslatableChunk("   ---   "))
        assertTrue(OfflineTranslationEngine.isTranslatableChunk("Invoice Total: 500"))
        assertTrue(OfflineTranslationEngine.isTranslatableChunk("नमस्ते दुनिया"))
    }

    @Test
    fun isWinAnsiCompatible_detectsUnicodeScripts() {
        assertTrue(OfflineTranslationEngine.isWinAnsiCompatible("Hello world — café, naïve."))
        assertFalse(OfflineTranslationEngine.isWinAnsiCompatible("नमस्ते भारत"))
        assertFalse(OfflineTranslationEngine.isWinAnsiCompatible("বাংলা অনুবাদ"))
        assertFalse(OfflineTranslationEngine.isWinAnsiCompatible("مرحبا بالعالم"))
        assertFalse(OfflineTranslationEngine.isWinAnsiCompatible("こんにちは世界"))
    }

    @Test
    fun normalizeToTranslateLanguage_mapsValidAndRejectsUndetermined() {
        assertNull(OfflineTranslationEngine.normalizeToTranslateLanguage("und"))
        assertNull(OfflineTranslationEngine.normalizeToTranslateLanguage(""))
        assertNotNull(OfflineTranslationEngine.normalizeToTranslateLanguage("en-US"))
        assertEquals("hi", OfflineTranslationEngine.normalizeToTranslateLanguage("hi-IN"))
        assertEquals("bn", OfflineTranslationEngine.normalizeToTranslateLanguage("bn"))
    }

    @Test
    fun supportedLanguages_containsUniqueCodesAndAutoLabel() {
        val codes = OfflineTranslationEngine.SUPPORTED_LANGUAGES.map { it.code }
        assertEquals(codes.size, codes.distinct().size)
        assertEquals("Auto-Detect", OfflineTranslationEngine.languageLabel(OfflineTranslationEngine.AUTO_DETECT_CODE))
        assertEquals("Hindi", OfflineTranslationEngine.languageLabel("hi"))
    }
}
