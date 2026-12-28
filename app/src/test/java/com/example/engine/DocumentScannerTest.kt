package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.example.domain.model.NormalizedPoint
import com.example.domain.model.PerformanceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DocumentScannerTest {

    @Test
    fun detectFromBitmap_findsWhiteDocumentOnDarkDesk() {
        val w = 200
        val h = 240
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            bmp.eraseColor(Color.rgb(28, 30, 36))
            for (y in 40 until 200) {
                for (x in 30 until 170) {
                    bmp.setPixel(x, y, Color.rgb(245, 245, 240))
                }
            }
            val result = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected document to be detected", result.isDetected)
            assertEquals(4, result.corners.size)
            assertTrue("Expected confidence >= 0.34, got ${result.confidence}", result.confidence >= 0.34f)
            assertTrue("TL x should be near 0.15, got ${result.corners[0].x}", result.corners[0].x in 0.08f..0.24f)
            assertTrue("BR x should be near 0.85, got ${result.corners[2].x}", result.corners[2].x in 0.76f..0.92f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun rotateNormalizedQuad_mapsAllCardinalAngles() {
        val pt = listOf(NormalizedPoint(0.2f, 0.1f))
        assertEquals(0.2f, DocumentEdgeDetector.rotateNormalizedQuad(pt, 0)[0].x, 0.001f)
        assertEquals(0.1f, DocumentEdgeDetector.rotateNormalizedQuad(pt, 0)[0].y, 0.001f)

        val r90 = DocumentEdgeDetector.rotateNormalizedQuad(pt, 90)[0]
        assertEquals(0.9f, r90.x, 0.001f)
        assertEquals(0.2f, r90.y, 0.001f)

        val r180 = DocumentEdgeDetector.rotateNormalizedQuad(pt, 180)[0]
        assertEquals(0.8f, r180.x, 0.001f)
        assertEquals(0.9f, r180.y, 0.001f)

        val r270 = DocumentEdgeDetector.rotateNormalizedQuad(pt, 270)[0]
        assertEquals(0.1f, r270.x, 0.001f)
        assertEquals(0.8f, r270.y, 0.001f)
    }

    @Test
    fun stabilityTracker_locksOnlyAfterSteadyFrames() {
        val tracker = QuadStabilityTracker(framesToLock = 4)
        val quad = DetectedDocumentQuad(
            corners = listOf(
                NormalizedPoint(0.1f, 0.1f),
                NormalizedPoint(0.9f, 0.1f),
                NormalizedPoint(0.9f, 0.9f),
                NormalizedPoint(0.1f, 0.9f)
            ),
            confidence = 0.85f,
            areaRatio = 0.64f,
            isDetected = true
        )
        assertFalse(tracker.update(quad).isLocked)
        assertFalse(tracker.update(quad).isLocked)
        assertFalse(tracker.update(quad).isLocked)
        val locked = tracker.update(quad)
        assertTrue(locked.isLocked)
        assertEquals(1f, locked.stabilityProgress, 0.001f)
    }

    @Test
    fun adaptiveBw_removesShadowGradientAndKeepsDarkTextCrisp() {
        val w = 160
        val h = 120
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var out: Bitmap? = null
        try {
            // Left side brightly lit white paper (240), right side heavily shadowed paper (125)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val paperLum = (240 - (x.toFloat() / w) * 115f).toInt()
                    src.setPixel(x, y, Color.rgb(paperLum, paperLum, paperLum))
                }
            }
            // Dark ink bar inside shadowed right side (lum 40 vs local paper 145)
            for (y in 50 until 64) {
                for (x in 110 until 136) {
                    src.setPixel(x, y, Color.rgb(40, 40, 40))
                }
            }

            out = ScannerFilterEngine.applyPreset(
                src,
                ScannerFilterParams(preset = ScannerFilterPreset.ADAPTIVE_BW)
            )
            // Paper on shadowed right side must still be bright white (>= 230)
            val shadowedPaperLum = Color.red(out.getPixel(148, 20))
            // Ink bar inside shadowed region must be jet black (<= 25)
            val shadowedInkLum = Color.red(out.getPixel(122, 57))
            assertTrue("Expected shadowed paper to turn white, got $shadowedPaperLum", shadowedPaperLum >= 230)
            assertTrue("Expected shadowed ink to stay black, got $shadowedInkLum", shadowedInkLum <= 25)
        } finally {
            out?.takeIf { it !== src && !it.isRecycled }?.recycle()
            src.recycle()
        }
    }

    @Test
    fun performanceProfile_classifies4GbOctaCoreAsBudgetTier() {
        val profile = DevicePerformanceProfile.fromMetrics(
            mode = PerformanceMode.AUTO,
            isLowRamDevice = false,
            memoryClassMb = 256,
            cpuCores = 8,
            totalRamBytes = 3_950_000_000L
        )
        assertTrue("4GB RAM device should auto-select budget tier", profile.isBudgetTier)
        assertTrue("Budget tier should use temp-file-only PDFBox", profile.useTempFileOnlyForPdfBox)
        assertEquals(Bitmap.Config.RGB_565, profile.readerBitmapConfig)
    }
}
