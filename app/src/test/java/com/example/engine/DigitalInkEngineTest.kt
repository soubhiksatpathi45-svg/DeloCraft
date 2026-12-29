package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitalInkEngineTest {

    @Test
    fun simplifyStrokes_removesRedundantMicroJitterWhileKeepingEndpoints() {
        val rawPoints = listOf(
            InkStrokePoint(0f, 0f, 0L),
            InkStrokePoint(0.5f, 0.3f, 5L),
            InkStrokePoint(1.0f, 0.4f, 10L),
            InkStrokePoint(10f, 0f, 20L),
            InkStrokePoint(10.2f, 0.2f, 25L),
            InkStrokePoint(25f, 5f, 40L),
            InkStrokePoint(25.1f, 5.1f, 45L)
        )
        val simplified = DigitalInkEngine.simplifyStrokes(
            listOf(InkStrokeData(rawPoints, strokeWidthPx = 6f)),
            minDistancePx = 2.0f
        )
        assertEquals(1, simplified.size)
        val out = simplified.first().points
        assertTrue("Expected points to be reduced from ${rawPoints.size}", out.size < rawPoints.size)
        assertEquals(rawPoints.first(), out.first())
        assertEquals(rawPoints.last(), out.last())
    }

    @Test
    fun simplifyStrokes_dropsEmptyStrokesAndKeepsSingleDots() {
        val dot = InkStrokeData(listOf(InkStrokePoint(12f, 18f, 100L)))
        val empty = InkStrokeData(emptyList())
        val simplified = DigitalInkEngine.simplifyStrokes(listOf(empty, dot))
        assertEquals(1, simplified.size)
        assertEquals(1, simplified.first().points.size)
    }

    @Test
    fun buildMlKitInk_preservesStrokeAndPointCounts() {
        val s1 = InkStrokeData(
            listOf(
                InkStrokePoint(0f, 0f, 10L),
                InkStrokePoint(15f, 20f, 30L)
            )
        )
        val s2 = InkStrokeData(
            listOf(
                InkStrokePoint(40f, 10f, 50L),
                InkStrokePoint(42f, 40f, 70L),
                InkStrokePoint(60f, 50f, 90L)
            )
        )
        val ink = DigitalInkEngine.buildMlKitInk(listOf(s1, s2))
        assertEquals(2, ink.strokes.size)
        assertEquals(2, ink.strokes[0].pointsInGlobalCoordinates.size)
        assertEquals(3, ink.strokes[1].pointsInGlobalCoordinates.size)
    }

    @Test
    fun supportedLanguages_containsUniqueTags() {
        val tags = DigitalInkEngine.SUPPORTED_LANGUAGES.map { it.tag }
        assertEquals(tags.size, tags.distinct().size)
        assertEquals("English (US)", DigitalInkEngine.languageLabel("en-US"))
        assertEquals("Hindi", DigitalInkEngine.languageLabel("hi"))
    }
}
