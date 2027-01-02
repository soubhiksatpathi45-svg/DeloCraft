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
    fun allScannerPresets_andUpscale2x_produceValidCrispBitmapsWithoutMutatingSource() {
        val w = 120
        val h = 160
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var upscaled: Bitmap? = null
        try {
            for (y in 0 until h) {
                for (x in 0 until w) {
                    src.setPixel(x, y, Color.rgb(225, 222, 212))
                }
            }
            // Isolated single-pixel dust speck (should be removed by OCR_CLEAR)
            src.setPixel(30, 30, Color.rgb(10, 10, 10))
            // Solid dark text bar (should stay dark across enhancement presets)
            for (y in 70 until 86) {
                for (x in 24 until 96) {
                    src.setPixel(x, y, Color.rgb(35, 42, 60))
                }
            }

            ScannerFilterPreset.entries.forEach { preset ->
                val filtered = ScannerFilterEngine.applyPreset(src, ScannerFilterParams(preset = preset))
                try {
                    assertEquals("${preset.name} width mismatch", w, filtered.width)
                    assertEquals("${preset.name} height mismatch", h, filtered.height)
                    assertTrue("Source bitmap must not be recycled by ${preset.name}", !src.isRecycled)
                    if (preset == ScannerFilterPreset.OCR_CLEAR) {
                        val speckLum = Color.red(filtered.getPixel(30, 30))
                        assertTrue("OCR_CLEAR should remove isolated speck, got $speckLum", speckLum >= 240)
                        val inkLum = Color.red(filtered.getPixel(60, 78))
                        assertTrue("OCR_CLEAR should keep text dark, got $inkLum", inkLum <= 30)
                    }
                } finally {
                    if (filtered !== src && !filtered.isRecycled) filtered.recycle()
                }
            }

            upscaled = ScannerFilterEngine.upscaleDocument2x(src, maxLongEdgePx = 2400)
            assertEquals(w * 2, upscaled.width)
            assertEquals(h * 2, upscaled.height)
            assertTrue("Source bitmap must stay valid after upscaleDocument2x", !src.isRecycled)
        } finally {
            upscaled?.takeIf { it !== src && !it.isRecycled }?.recycle()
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

    private fun fillRect(px: IntArray, w: Int, h: Int, x0f: Float, y0f: Float, x1f: Float, y1f: Float, color: Int) {
        val x0 = (x0f * w).toInt().coerceIn(0, w)
        val x1 = (x1f * w).toInt().coerceIn(0, w)
        val y0 = (y0f * h).toInt().coerceIn(0, h)
        val y1 = (y1f * h).toInt().coerceIn(0, h)
        for (y in y0 until y1) {
            val row = y * w
            for (x in x0 until x1) px[row + x] = color
        }
    }

    private fun fillCircle(px: IntArray, w: Int, h: Int, cxf: Float, cyf: Float, rPx: Float, color: Int) {
        val cx = cxf * w
        val cy = cyf * h
        val r2 = rPx * rPx
        for (y in ((cy - rPx).toInt().coerceAtLeast(0))..((cy + rPx).toInt().coerceAtMost(h - 1))) {
            val dy = y - cy
            val row = y * w
            for (x in ((cx - rPx).toInt().coerceAtLeast(0))..((cx + rPx).toInt().coerceAtMost(w - 1))) {
                val dx = x - cx
                if (dx * dx + dy * dy <= r2) px[row + x] = color
            }
        }
    }

    private fun pointInConvexQuad(px: Float, py: Float, quad: List<NormalizedPoint>): Boolean {
        var pos = 0
        var neg = 0
        for (i in 0 until 4) {
            val a = quad[i]
            val b = quad[(i + 1) % 4]
            val cross = (b.x - a.x) * (py - a.y) - (b.y - a.y) * (px - a.x)
            if (cross > 0f) pos++ else if (cross < 0f) neg++
        }
        return pos == 0 || neg == 0
    }

    @Test
    fun detectFromBitmap_handlesTiltedPerspectiveQuadAccurately() {
        val w = 320
        val h = 400
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = listOf(
                NormalizedPoint(0.24f, 0.14f),
                NormalizedPoint(0.78f, 0.18f),
                NormalizedPoint(0.88f, 0.84f),
                NormalizedPoint(0.12f, 0.78f)
            )
            val desk = Color.rgb(34, 38, 44)
            val paper = Color.rgb(244, 242, 236)
            val px = IntArray(w * h) { desk }
            for (y in 0 until h) {
                val ny = y.toFloat() / h
                val row = y * w
                for (x in 0 until w) {
                    if (pointInConvexQuad(x.toFloat() / w, ny, expected)) px[row + x] = paper
                }
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val result = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected tilted page to be detected", result.isDetected)
            for (i in 0 until 4) {
                val err = kotlin.math.hypot(result.corners[i].x - expected[i].x, result.corners[i].y - expected[i].y)
                assertTrue("Corner $i error too high: $err (got ${result.corners[i]} vs ${expected[i]})", err < 0.045f)
            }
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_ignoresBrightGlareAndClutterOutsidePage() {
        val w = 300
        val h = 380
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h) { Color.rgb(32, 30, 34) }
            fillRect(px, w, h, 0.22f, 0.22f, 0.78f, 0.78f, Color.rgb(242, 242, 238))
            // Stray bright glare/coin spots far outside top-left and bottom-right
            fillCircle(px, w, h, 0.06f, 0.06f, 10f, Color.rgb(255, 255, 255))
            fillCircle(px, w, h, 0.93f, 0.92f, 9f, Color.rgb(255, 255, 255))
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val result = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected page to be detected despite clutter", result.isDetected)
            assertTrue("TL.x should ignore stray glare, got ${result.corners[0].x}", result.corners[0].x in 0.17f..0.27f)
            assertTrue("TL.y should ignore stray glare, got ${result.corners[0].y}", result.corners[0].y in 0.17f..0.27f)
            assertTrue("BR.x should ignore stray glare, got ${result.corners[2].x}", result.corners[2].x in 0.73f..0.83f)
            assertTrue("BR.y should ignore stray glare, got ${result.corners[2].y}", result.corners[2].y in 0.73f..0.83f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_findsPageWithEqualBrightnessColorContrast() {
        val w = 260
        val h = 340
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            // Warm terracotta/tan desk (lum ~186) vs cool cyan-white paper (lum ~186) — identical brightness!
            val px = IntArray(w * h) { Color.rgb(230, 175, 130) }
            fillRect(px, w, h, 0.16f, 0.14f, 0.84f, 0.86f, Color.rgb(155, 198, 225))
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val result = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected color-contrast page to be detected", result.isDetected)
            assertTrue("TL.x near 0.16, got ${result.corners[0].x}", result.corners[0].x in 0.11f..0.21f)
            assertTrue("BR.x near 0.84, got ${result.corners[2].x}", result.corners[2].x in 0.79f..0.89f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_findsPageUnderStrongDiagonalShadowAndTextNoise() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h)
            val rng = java.util.Random(42)
            val left = (0.17f * w).toInt()
            val right = (0.83f * w).toInt()
            val top = (0.15f * h).toInt()
            val bot = (0.85f * h).toInt()
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val isPaper = x in left..right && y in top..bot
                    val shadow = 1f - 0.45f * ((x.toFloat() / w) * 0.6f + (y.toFloat() / h) * 0.4f)
                    val isTextLine = isPaper && x in (left + 22)..(right - 22) &&
                        y in (top + 28)..(bot - 28) && (y % 18 in 0..3)
                    val noise = rng.nextInt(15) - 7
                    val baseR = when { isTextLine -> 45f; isPaper -> 248f; else -> 92f }
                    val baseG = when { isTextLine -> 45f; isPaper -> 246f; else -> 78f }
                    val baseB = when { isTextLine -> 48f; isPaper -> 240f; else -> 66f }
                    px[y * w + x] = Color.rgb(
                        (baseR * shadow + noise).toInt().coerceIn(0, 255),
                        (baseG * shadow + noise).toInt().coerceIn(0, 255),
                        (baseB * shadow + noise).toInt().coerceIn(0, 255)
                    )
                }
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val result = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected shadowed text page to be detected", result.isDetected)
            assertTrue("TL.x near 0.17, got ${result.corners[0].x}", result.corners[0].x in 0.11f..0.23f)
            assertTrue("TL.y near 0.15, got ${result.corners[0].y}", result.corners[0].y in 0.09f..0.21f)
            assertTrue("BR.x near 0.83, got ${result.corners[2].x}", result.corners[2].x in 0.77f..0.89f)
            assertTrue("BR.y near 0.85, got ${result.corners[2].y}", result.corners[2].y in 0.79f..0.91f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_findsDarkCardOnLightDeskAndFallsBackToFullFrameOnSolid() {
        val w = 260
        val h = 220
        val cardBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val solidBmp = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h) { Color.rgb(235, 235, 230) }
            fillRect(px, w, h, 0.18f, 0.20f, 0.82f, 0.80f, Color.rgb(34, 42, 58))
            cardBmp.setPixels(px, 0, w, 0, 0, w, h)

            val cardRes = DocumentEdgeDetector.detectFromBitmap(cardBmp)
            assertTrue("Expected dark card on light desk to be detected", cardRes.isDetected)
            assertTrue("TL.x near 0.18, got ${cardRes.corners[0].x}", cardRes.corners[0].x in 0.13f..0.23f)
            assertTrue("BR.x near 0.82, got ${cardRes.corners[2].x}", cardRes.corners[2].x in 0.77f..0.87f)

            solidBmp.eraseColor(Color.GRAY)
            val solidRes = DocumentEdgeDetector.detectFromBitmap(solidBmp)
            assertFalse("Solid image must not claim detection", solidRes.isDetected)
            assertEquals(0f, solidRes.corners[0].x, 0.001f)
            assertEquals(0f, solidRes.corners[0].y, 0.001f)
            assertEquals(1f, solidRes.corners[2].x, 0.001f)
            assertEquals(1f, solidRes.corners[2].y, 0.001f)
        } finally {
            cardBmp.recycle()
            solidBmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_andLiveLumaPlane_meetSpeedAndMultiRunAccuracyBudget() {
        val w = 360
        val h = 480
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = listOf(
                NormalizedPoint(0.14f, 0.12f),
                NormalizedPoint(0.86f, 0.16f),
                NormalizedPoint(0.82f, 0.88f),
                NormalizedPoint(0.18f, 0.84f)
            )
            val px = IntArray(w * h) { Color.rgb(48, 44, 40) }
            for (y in 0 until h) {
                val ny = y.toFloat() / h
                val row = y * w
                for (x in 0 until w) {
                    if (pointInConvexQuad(x.toFloat() / w, ny, expected)) {
                        px[row + x] = Color.rgb(240, 238, 232)
                    }
                }
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            // Warmup + 25 runs on full-color still bitmap
            DocumentEdgeDetector.detectFromBitmap(bmp)
            val t0 = System.nanoTime()
            var last: DetectedDocumentQuad? = null
            var maxCornerErr = 0f
            repeat(25) {
                val r = DocumentEdgeDetector.detectFromBitmap(bmp)
                last = r
                if (r.isDetected) {
                    for (i in 0 until 4) {
                        val err = kotlin.math.hypot(r.corners[i].x - expected[i].x, r.corners[i].y - expected[i].y)
                        if (err > maxCornerErr) maxCornerErr = err
                    }
                }
            }
            val avgStillMs = (System.nanoTime() - t0) / 1e6 / 25.0
            println("BENCHMARK DocumentEdgeDetector still(360x480) 25x avg=${"%.1f".format(avgStillMs)}ms maxCornerErr=${"%.4f".format(maxCornerErr)} conf=${last?.confidence}")
            assertTrue("Expected consistent detection across 25 runs", last?.isDetected == true)
            assertTrue("Corner drift too high across 25 runs: $maxCornerErr", maxCornerErr < 0.035f)
            assertTrue("Still detection too slow on JVM: ${avgStillMs}ms", avgStillMs < 200.0)

            // Warmup + 50 runs on live CameraX Y-plane buffer (640x480)
            val lw = 640
            val lh = 480
            val yBytes = ByteArray(lw * lh) { 38.toByte() }
            for (y in 72 until 408) {
                val row = y * lw
                for (x in 96 until 544) yBytes[row + x] = 232.toByte()
            }
            DocumentEdgeDetector.detectFromLumaPlane(yBytes, lw, lh, lw, 1, 0)
            val t1 = System.nanoTime()
            var liveLast: DetectedDocumentQuad? = null
            repeat(50) {
                liveLast = DocumentEdgeDetector.detectFromLumaPlane(yBytes, lw, lh, lw, 1, 0)
            }
            val avgLiveMs = (System.nanoTime() - t1) / 1e6 / 50.0
            println("BENCHMARK DocumentEdgeDetector live(640x480) 50x avg=${"%.1f".format(avgLiveMs)}ms conf=${liveLast?.confidence}")
            assertTrue("Expected live Y-plane detection to succeed", liveLast?.isDetected == true)
            assertTrue("Live detection too slow on JVM: ${avgLiveMs}ms", avgLiveMs < 60.0)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_selectsOuterPageOverInnerPrintedTableBox() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h) { Color.rgb(42, 46, 52) }
            // Outer white page
            fillRect(px, w, h, 0.12f, 0.10f, 0.88f, 0.90f, Color.rgb(246, 245, 242))
            // Heavy dark rectangular form/table border printed inside the page
            val tx0 = (0.24f * w).toInt()
            val tx1 = (0.76f * w).toInt()
            val ty0 = (0.24f * h).toInt()
            val ty1 = (0.74f * h).toInt()
            for (y in ty0..ty1) {
                val row = y * w
                for (x in tx0..tx1) {
                    val onBorder = (x - tx0) < 5 || (tx1 - x) < 5 || (y - ty0) < 5 || (ty1 - y) < 5
                    if (onBorder) px[row + x] = Color.rgb(24, 24, 24)
                }
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected outer page to be detected", res.isDetected)
            assertTrue("TL.x should lock onto outer page (~0.12), got ${res.corners[0].x}", res.corners[0].x < 0.18f)
            assertTrue("TL.y should lock onto outer page (~0.10), got ${res.corners[0].y}", res.corners[0].y < 0.16f)
            assertTrue("BR.x should lock onto outer page (~0.88), got ${res.corners[2].x}", res.corners[2].x > 0.82f)
            assertTrue("BR.y should lock onto outer page (~0.90), got ${res.corners[2].y}", res.corners[2].y > 0.84f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_findsCreamReceiptOnTexturedWoodDesk() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h)
            val left = (0.18f * w).toInt()
            val right = (0.82f * w).toInt()
            val top = (0.14f * h).toInt()
            val bot = (0.86f * h).toInt()
            for (y in 0 until h) {
                val grain = (kotlin.math.sin(y * 0.35) * 14.0 + kotlin.math.sin(y * 0.09) * 10.0).toInt()
                val row = y * w
                for (x in 0 until w) {
                    if (x in left..right && y in top..bot) {
                        px[row + x] = Color.rgb(242, 238, 224)
                    } else {
                        val ripple = (kotlin.math.sin(x * 0.07 + y * 0.28) * 6.0).toInt()
                        px[row + x] = Color.rgb(
                            (182 + grain + ripple).coerceIn(0, 255),
                            (146 + grain + ripple).coerceIn(0, 255),
                            (108 + grain + ripple).coerceIn(0, 255)
                        )
                    }
                }
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected cream page on wood desk to be detected", res.isDetected)
            assertTrue("TL.x near 0.18, got ${res.corners[0].x}", res.corners[0].x in 0.13f..0.23f)
            assertTrue("TL.y near 0.14, got ${res.corners[0].y}", res.corners[0].y in 0.09f..0.19f)
            assertTrue("BR.x near 0.82, got ${res.corners[2].x}", res.corners[2].x in 0.77f..0.87f)
            assertTrue("BR.y near 0.86, got ${res.corners[2].y}", res.corners[2].y in 0.81f..0.91f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_resistsFingerOccludingLeftEdge() {
        val w = 300
        val h = 400
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h) { Color.rgb(34, 38, 44) }
            fillRect(px, w, h, 0.16f, 0.14f, 0.84f, 0.86f, Color.rgb(244, 244, 240))
            // Simulate a thumb encroaching from the left edge ~6% into the middle of the page
            fillRect(px, w, h, 0.0f, 0.44f, 0.25f, 0.54f, Color.rgb(192, 138, 112))
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected page to be detected despite thumb occlusion", res.isDetected)
            assertTrue("TL.x should stay near 0.16, got ${res.corners[0].x}", res.corners[0].x in 0.10f..0.23f)
            assertTrue("BL.x should stay near 0.16, got ${res.corners[3].x}", res.corners[3].x in 0.10f..0.23f)
            assertTrue("BR.x should stay near 0.84, got ${res.corners[2].x}", res.corners[2].x in 0.78f..0.90f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_handlesSteepRotatedPageWithinSubThreePercentError() {
        val w = 360
        val h = 460
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            // Rotated ~22 degrees + perspective keystone
            val expected = listOf(
                NormalizedPoint(0.28f, 0.12f),
                NormalizedPoint(0.84f, 0.24f),
                NormalizedPoint(0.70f, 0.88f),
                NormalizedPoint(0.14f, 0.72f)
            )
            val px = IntArray(w * h) { Color.rgb(36, 40, 48) }
            for (y in 0 until h) {
                val ny = y.toFloat() / h
                val row = y * w
                for (x in 0 until w) {
                    if (pointInConvexQuad(x.toFloat() / w, ny, expected)) {
                        px[row + x] = Color.rgb(245, 243, 238)
                    }
                }
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected steeply rotated page to be detected", res.isDetected)
            for (i in 0 until 4) {
                val err = kotlin.math.hypot(res.corners[i].x - expected[i].x, res.corners[i].y - expected[i].y)
                assertTrue("Corner $i error too high: $err (got ${res.corners[i]} vs ${expected[i]})", err < 0.035f)
            }
        } finally {
            bmp.recycle()
        }
    }

    private fun drawHandwrittenLine(
        px: IntArray,
        w: Int,
        h: Int,
        x0: Int,
        x1: Int,
        yBase: Int,
        inkColor: Int,
        seed: Int
    ) {
        val rng = java.util.Random(seed.toLong())
        var x = x0
        while (x < x1) {
            val wordLen = 10 + rng.nextInt(18)
            val end = (x + wordLen).coerceAtMost(x1)
            for (wx in x until end) {
                val wave = (kotlin.math.sin(wx * 0.55 + seed) * 2.0 + rng.nextInt(3) - 1).toInt()
                val py = (yBase + wave).coerceIn(0, h - 1)
                px[py * w + wx] = inkColor
                if (py + 1 < h) px[(py + 1) * w + wx] = inkColor
            }
            x = end + 6 + rng.nextInt(8)
        }
    }

    @Test
    fun detectFromBitmap_findsRuledNotebookIgnoringRulesAndRedMargin() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h) { Color.rgb(64, 52, 44) }
            val left = (0.12f * w).toInt()
            val right = (0.88f * w).toInt()
            val top = (0.10f * h).toInt()
            val bot = (0.90f * h).toInt()
            val marginX = left + (0.14f * (right - left)).toInt()
            for (y in top..bot) {
                val row = y * w
                val isRuled = y >= top + 28 && (y - top) % 16 in 0..1
                for (x in left..right) {
                    val isRedMargin = x in (marginX - 1)..(marginX + 1)
                    px[row + x] = when {
                        isRedMargin -> Color.rgb(210, 68, 72)
                        isRuled -> Color.rgb(168, 194, 224)
                        else -> Color.rgb(248, 246, 238)
                    }
                }
            }
            // Write notes both left of the red margin ("Q1", "Q2") and across main body
            val ink = Color.rgb(28, 36, 78)
            for (lineIdx in 0 until 15) {
                val yBase = top + 38 + lineIdx * 18
                if (yBase > bot - 16) break
                if (lineIdx % 3 == 0) {
                    drawHandwrittenLine(px, w, h, left + 8, marginX - 6, yBase, ink, lineIdx * 17)
                }
                drawHandwrittenLine(px, w, h, marginX + 10, right - 14, yBase, ink, lineIdx * 31 + 7)
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected ruled notebook page to be detected", res.isDetected)
            assertTrue("TL.x must stay at page edge (~0.12), not red margin (~0.23): got ${res.corners[0].x}", res.corners[0].x in 0.08f..0.16f)
            assertTrue("TL.y must stay at top page edge (~0.10): got ${res.corners[0].y}", res.corners[0].y in 0.06f..0.14f)
            assertTrue("BR.x must stay at right page edge (~0.88): got ${res.corners[2].x}", res.corners[2].x in 0.84f..0.92f)
            assertTrue("BR.y must stay at bottom page edge (~0.90): got ${res.corners[2].y}", res.corners[2].y in 0.86f..0.94f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_findsSpiralNotebookWithoutCuttingOffNotes() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h) { Color.rgb(38, 42, 48) }
            val left = (0.14f * w).toInt()
            val right = (0.88f * w).toInt()
            val top = (0.10f * h).toInt()
            val bot = (0.90f * h).toInt()
            fillRect(px, w, h, 0.14f, 0.10f, 0.88f, 0.90f, Color.rgb(248, 247, 242))
            // Metallic spiral binding rings along left border + punched holes
            for (ry in (top + 16)..(bot - 16) step 20) {
                fillRect(px, w, h, 0.10f, (ry - 3).toFloat() / h, 0.17f, (ry + 3).toFloat() / h, Color.rgb(30, 32, 36))
                fillCircle(px, w, h, 0.175f, ry.toFloat() / h, 3.5f, Color.rgb(42, 44, 50))
            }
            val ink = Color.rgb(26, 30, 38)
            for (lineIdx in 0 until 14) {
                val yBase = top + 30 + lineIdx * 22
                if (yBase > bot - 18) break
                drawHandwrittenLine(px, w, h, left + 26, right - 18, yBase, ink, lineIdx * 19 + 3)
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected spiral notebook to be detected", res.isDetected)
            // Must include all notes (starting around x=0.22) and stay close to spiral edge (0.14)
            assertTrue("TL.x must not cut off left notes (got ${res.corners[0].x})", res.corners[0].x in 0.08f..0.21f)
            assertTrue("TL.y near 0.10 (got ${res.corners[0].y})", res.corners[0].y in 0.06f..0.15f)
            assertTrue("BR.x near 0.88 (got ${res.corners[2].x})", res.corners[2].x in 0.83f..0.93f)
            assertTrue("BR.y near 0.90 (got ${res.corners[2].y})", res.corners[2].y in 0.85f..0.95f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_ignoresDarkHeaderAndFooterRulesNearPageEdge() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h) { Color.rgb(122, 108, 96) }
            val left = (0.14f * w).toInt()
            val right = (0.86f * w).toInt()
            val top = (0.12f * h).toInt()
            val bot = (0.88f * h).toInt()
            fillRect(px, w, h, 0.14f, 0.12f, 0.86f, 0.88f, Color.rgb(248, 246, 240))
            // Strong dark horizontal header & footer underlines sitting only 12px inside the outer page edge!
            fillRect(px, w, h, 0.16f, (top + 11).toFloat() / h, 0.84f, (top + 15).toFloat() / h, Color.rgb(22, 22, 24))
            fillRect(px, w, h, 0.16f, (bot - 15).toFloat() / h, 0.84f, (bot - 11).toFloat() / h, Color.rgb(22, 22, 24))
            val ink = Color.rgb(34, 34, 38)
            for (lineIdx in 0 until 10) {
                val yBase = top + 38 + lineIdx * 26
                if (yBase > bot - 28) break
                drawHandwrittenLine(px, w, h, left + 18, right - 18, yBase, ink, lineIdx * 23 + 11)
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected notebook page to be detected", res.isDetected)
            // Must stay at true outer edges (~0.12, ~0.88) and NOT jump inward onto dark rules (~0.15, ~0.85)
            assertTrue("TL.y must stay near outer edge 0.12, not header rule: got ${res.corners[0].y}", res.corners[0].y in 0.09f..0.138f)
            assertTrue("BR.y must stay near outer edge 0.88, not footer rule: got ${res.corners[2].y}", res.corners[2].y in 0.862f..0.91f)
            assertTrue("TL.x near 0.14 (got ${res.corners[0].x})", res.corners[0].x in 0.10f..0.18f)
            assertTrue("BR.x near 0.86 (got ${res.corners[2].x})", res.corners[2].x in 0.82f..0.90f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_findsCloseUpNotebookOnLightWoodDeskWithNotes() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val px = IntArray(w * h)
            val left = (0.06f * w).toInt()
            val right = (0.94f * w).toInt()
            val top = (0.05f * h).toInt()
            val bot = (0.95f * h).toInt()
            for (y in 0 until h) {
                val grain = (kotlin.math.sin(y * 0.28) * 10.0).toInt()
                val row = y * w
                for (x in 0 until w) {
                    if (x in left..right && y in top..bot) {
                        val isRuled = y >= top + 24 && (y - top) % 18 == 0
                        px[row + x] = if (isRuled) Color.rgb(185, 204, 226) else Color.rgb(248, 246, 238)
                    } else {
                        px[row + x] = Color.rgb(
                            (186 + grain).coerceIn(0, 255),
                            (152 + grain).coerceIn(0, 255),
                            (118 + grain).coerceIn(0, 255)
                        )
                    }
                }
            }
            val ink = Color.rgb(24, 34, 68)
            for (lineIdx in 0 until 16) {
                val yBase = top + 34 + lineIdx * 20
                if (yBase > bot - 16) break
                drawHandwrittenLine(px, w, h, left + 16, right - 16, yBase, ink, lineIdx * 29 + 5)
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected close-up notebook to be detected", res.isDetected)
            assertTrue("TL.x near 0.06 (got ${res.corners[0].x})", res.corners[0].x in 0.02f..0.11f)
            assertTrue("TL.y near 0.05 (got ${res.corners[0].y})", res.corners[0].y in 0.01f..0.10f)
            assertTrue("BR.x near 0.94 (got ${res.corners[2].x})", res.corners[2].x in 0.89f..0.98f)
            assertTrue("BR.y near 0.95 (got ${res.corners[2].y})", res.corners[2].y in 0.90f..0.99f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun detectFromBitmap_findsTiltedRuledNotebookUnderWarmLampShadow() {
        val w = 340
        val h = 440
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = listOf(
                NormalizedPoint(0.18f, 0.12f),
                NormalizedPoint(0.84f, 0.17f),
                NormalizedPoint(0.80f, 0.88f),
                NormalizedPoint(0.12f, 0.82f)
            )
            val px = IntArray(w * h)
            val rng = java.util.Random(101)
            for (y in 0 until h) {
                val ny = y.toFloat() / h
                val row = y * w
                for (x in 0 until w) {
                    val nx = x.toFloat() / w
                    val shadow = 1f - 0.36f * (nx * 0.55f + ny * 0.45f)
                    if (pointInConvexQuad(nx, ny, expected)) {
                        val isRule = (y % 18 == 0)
                        val isInk = (y % 18 in 5..7) && nx in 0.24f..0.72f && ((x / 11 + y / 18) % 5 != 0) && rng.nextInt(3) > 0
                        val r = when { isInk -> 38f; isRule -> 175f; else -> 248f }
                        val g = when { isInk -> 44f; isRule -> 196f; else -> 245f }
                        val b = when { isInk -> 84f; isRule -> 225f; else -> 236f }
                        px[row + x] = Color.rgb(
                            (r * shadow).toInt().coerceIn(0, 255),
                            (g * shadow).toInt().coerceIn(0, 255),
                            (b * shadow).toInt().coerceIn(0, 255)
                        )
                    } else {
                        px[row + x] = Color.rgb(
                            (84f * shadow).toInt().coerceIn(0, 255),
                            (66f * shadow).toInt().coerceIn(0, 255),
                            (54f * shadow).toInt().coerceIn(0, 255)
                        )
                    }
                }
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            assertTrue("Expected tilted ruled notebook under shadow to be detected", res.isDetected)
            for (i in 0 until 4) {
                val err = kotlin.math.hypot(res.corners[i].x - expected[i].x, res.corners[i].y - expected[i].y)
                assertTrue("Corner $i error too high: $err (got ${res.corners[i]} vs ${expected[i]})", err < 0.045f)
            }
        } finally {
            bmp.recycle()
        }
    }
}
