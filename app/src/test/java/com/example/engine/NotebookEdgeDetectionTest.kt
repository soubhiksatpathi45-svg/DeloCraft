package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.example.domain.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Random
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Comprehensive real-world notebook photo accuracy suite covering:
 * - Graph / grid math notebooks
 * - Yellow / cream legal pads with top binding & red margin
 * - Patterned / cluttered desk with pen next to notebook
 * - Heavy cast phone/hand shadow bisecting notes
 * - Open notebook double-page spread with center spine crease
 * - Very low-contrast white page on light gray desk with faint notes
 * - Dense notes right near all 4 borders on textured dark bedsheet
 * - Thick stacked notebook pages (parallel outer edges)
 * - 50x multi-run notebook determinism & latency stress test
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NotebookEdgeDetectionTest {

    private fun maxCornerErr(got: List<NormalizedPoint>, expected: List<NormalizedPoint>): Float {
        var maxErr = 0f
        for (i in 0 until 4) {
            val e = hypot(got[i].x - expected[i].x, got[i].y - expected[i].y)
            if (e > maxErr) maxErr = e
        }
        return maxErr
    }

    private fun rectQuad(x0: Float, y0: Float, x1: Float, y1: Float) = listOf(
        NormalizedPoint(x0, y0),
        NormalizedPoint(x1, y0),
        NormalizedPoint(x1, y1),
        NormalizedPoint(x0, y1)
    )

    private fun pointInQuad(px: Float, py: Float, quad: List<NormalizedPoint>): Boolean {
        var pos = 0
        var neg = 0
        for (i in 0 until 4) {
            val a = quad[i]
            val b = quad[(i + 1) % 4]
            val c = (b.x - a.x) * (py - a.y) - (b.y - a.y) * (px - a.x)
            if (c > 0f) pos++ else if (c < 0f) neg++
        }
        return pos == 0 || neg == 0
    }

    private fun drawNotes(
        px: IntArray,
        w: Int,
        h: Int,
        x0: Int,
        x1: Int,
        y0: Int,
        y1: Int,
        lineGap: Int,
        inkColor: Int,
        seed: Int,
        thickness: Int = 2
    ) {
        val rng = Random(seed.toLong())
        var y = y0
        var lineIdx = 0
        while (y < y1) {
            var x = x0
            while (x < x1 - 8) {
                val wordLen = 10 + rng.nextInt(20)
                val end = (x + wordLen).coerceAtMost(x1)
                for (wx in x until end) {
                    val wave = (sin(wx * 0.5 + lineIdx * 1.7 + seed) * 2.2).toInt()
                    val py = (y + wave).coerceIn(0, h - 1)
                    for (t in 0 until thickness) {
                        val yy = (py + t).coerceIn(0, h - 1)
                        px[yy * w + wx] = inkColor
                    }
                }
                x = end + 6 + rng.nextInt(9)
            }
            y += lineGap
            lineIdx++
        }
    }

    private fun report(name: String, res: DetectedDocumentQuad, expected: List<NormalizedPoint>, ms: Double) {
        val err = maxCornerErr(res.corners, expected)
        println(
            "NOTEBOOK_TEST %-32s detected=%-5s conf=%.3f maxErr=%.4f (%.1f%%) time=%.1fms corners=%s"
                .format(name, res.isDetected, res.confidence, err, err * 100f, ms, res.corners.map { "(%.2f,%.2f)".format(it.x, it.y) })
        )
    }

    private fun assertNotebookDetected(
        name: String,
        res: DetectedDocumentQuad,
        expected: List<NormalizedPoint>,
        maxAllowedErr: Float,
        ms: Double
    ) {
        report(name, res, expected, ms)
        assertTrue("[$name] Expected notebook page to be detected (conf=${res.confidence})", res.isDetected)
        assertEquals("[$name] Expected 4 corners", 4, res.corners.size)
        assertTrue("[$name] Confidence must be finite", res.confidence.isFinite())
        val err = maxCornerErr(res.corners, expected)
        assertTrue("[$name] Max corner error $err exceeded $maxAllowedErr (got ${res.corners} vs $expected)", err <= maxAllowedErr)
    }

    @Test
    fun graphMathNotebook_ignoresGridLinesAndKeepsEquations() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = rectQuad(0.13f, 0.11f, 0.87f, 0.89f)
            val l = (0.13f * w).toInt(); val r = (0.87f * w).toInt()
            val t = (0.11f * h).toInt(); val b = (0.89f * h).toInt()
            val px = IntArray(w * h) { Color.rgb(54, 48, 42) }
            for (y in t..b) {
                val row = y * w
                val hGrid = (y - t) % 14 == 0
                for (x in l..r) {
                    val vGrid = (x - l) % 14 == 0
                    px[row + x] = if (hGrid || vGrid) Color.rgb(176, 198, 222) else Color.rgb(248, 248, 244)
                }
            }
            drawNotes(px, w, h, l + 16, r - 16, t + 24, b - 20, 22, Color.rgb(30, 34, 48), seed = 11)
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            assertNotebookDetected("graph_math_notebook", res, expected, 0.040f, ms)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun yellowLegalPad_withTopBindingAndRedMargin() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = rectQuad(0.15f, 0.10f, 0.85f, 0.90f)
            val l = (0.15f * w).toInt(); val r = (0.85f * w).toInt()
            val t = (0.10f * h).toInt(); val b = (0.90f * h).toInt()
            val marginX = l + ((r - l) * 0.15f).toInt()
            val px = IntArray(w * h) { Color.rgb(66, 54, 44) }
            for (y in t..b) {
                val row = y * w
                val isBinding = y < t + 16
                val isRule = y >= t + 32 && (y - t) % 16 == 0
                for (x in l..r) {
                    px[row + x] = when {
                        isBinding -> Color.rgb(52, 34, 28)
                        x in (marginX - 1)..(marginX + 1) -> Color.rgb(206, 72, 72)
                        isRule -> Color.rgb(186, 198, 138)
                        else -> Color.rgb(246, 238, 168)
                    }
                }
            }
            // Margin note + body notes
            drawNotes(px, w, h, l + 6, marginX - 4, t + 42, b - 24, 32, Color.rgb(26, 32, 68), seed = 21)
            drawNotes(px, w, h, marginX + 10, r - 12, t + 42, b - 24, 16, Color.rgb(26, 32, 68), seed = 22)
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            // Legal pad binding strip merges with dark desk, so allow top y down to t+16px (+0.038)
            val writingAreaExpected = rectQuad(0.15f, 0.138f, 0.85f, 0.90f)
            assertNotebookDetected("yellow_legal_pad", res, writingAreaExpected, 0.055f, ms)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun patternedDeskWithPenBesideNotebook_locksOntoPage() {
        val w = 340
        val h = 440
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = rectQuad(0.14f, 0.12f, 0.82f, 0.88f)
            val l = (0.14f * w).toInt(); val r = (0.82f * w).toInt()
            val t = (0.12f * h).toInt(); val b = (0.88f * h).toInt()
            val px = IntArray(w * h)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val checker = ((x / 20) + (y / 20)) % 2 == 0
                    px[row + x] = if (checker) Color.rgb(86, 72, 60) else Color.rgb(62, 50, 42)
                }
            }
            // Notebook page
            for (y in t..b) {
                val row = y * w
                val isRule = y >= t + 26 && (y - t) % 18 == 0
                for (x in l..r) {
                    px[row + x] = if (isRule) Color.rgb(172, 196, 224) else Color.rgb(248, 246, 238)
                }
            }
            drawNotes(px, w, h, l + 16, r - 14, t + 36, b - 18, 18, Color.rgb(28, 36, 80), seed = 33)
            // Stray pen lying outside the right side of the notebook
            val penX0 = (0.89f * w).toInt()
            val penX1 = (0.93f * w).toInt()
            for (y in (0.24f * h).toInt()..(0.74f * h).toInt()) {
                val row = y * w
                for (x in penX0..penX1) px[row + x] = Color.rgb(220, 224, 232)
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            assertNotebookDetected("patterned_desk_with_pen", res, expected, 0.045f, ms)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun heavyCastShadowAcrossHalfPage_doesNotLockOntoShadowLine() {
        val w = 340
        val h = 440
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = rectQuad(0.14f, 0.12f, 0.86f, 0.88f)
            val l = (0.14f * w).toInt(); val r = (0.86f * w).toInt()
            val t = (0.12f * h).toInt(); val b = (0.88f * h).toInt()
            val px = IntArray(w * h)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val inShadow = (x.toFloat() / w) * 0.7f + (y.toFloat() / h) * 0.3f > 0.56f
                    val mult = if (inShadow) 0.52f else 1.0f
                    val onPage = x in l..r && y in t..b
                    val isRule = onPage && y >= t + 28 && (y - t) % 18 == 0
                    val br = when { isRule -> 175f; onPage -> 248f; else -> 66f }
                    val bg = when { isRule -> 196f; onPage -> 246f; else -> 54f }
                    val bb = when { isRule -> 224f; onPage -> 238f; else -> 46f }
                    px[row + x] = Color.rgb(
                        (br * mult).toInt().coerceIn(0, 255),
                        (bg * mult).toInt().coerceIn(0, 255),
                        (bb * mult).toInt().coerceIn(0, 255)
                    )
                }
            }
            drawNotes(px, w, h, l + 16, r - 16, t + 36, b - 20, 18, Color.rgb(24, 28, 42), seed = 44)
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            assertNotebookDetected("heavy_cast_shadow", res, expected, 0.045f, ms)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun denseNotesNearAllBorders_onDarkTexturedBedsheet() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = rectQuad(0.10f, 0.08f, 0.90f, 0.92f)
            val l = (0.10f * w).toInt(); val r = (0.90f * w).toInt()
            val t = (0.08f * h).toInt(); val b = (0.92f * h).toInt()
            val px = IntArray(w * h)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val wrinkle = (sin(x * 0.09 + y * 0.06) * 14.0).toInt()
                    px[row + x] = Color.rgb(
                        (44 + wrinkle).coerceIn(0, 255),
                        (52 + wrinkle).coerceIn(0, 255),
                        (68 + wrinkle).coerceIn(0, 255)
                    )
                }
            }
            for (y in t..b) {
                val row = y * w
                val isRule = y >= t + 16 && (y - t) % 15 == 0
                for (x in l..r) {
                    px[row + x] = if (isRule) Color.rgb(174, 198, 224) else Color.rgb(248, 246, 240)
                }
            }
            // Dense notes starting very close to all 4 edges (8px margin)
            drawNotes(px, w, h, l + 8, r - 8, t + 16, b - 10, 15, Color.rgb(24, 30, 56), seed = 55)
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            assertNotebookDetected("dense_notes_bedsheet", res, expected, 0.045f, ms)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun lowContrastWhiteNotebookOnLightGrayDesk_withFaintNotes() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = rectQuad(0.15f, 0.13f, 0.85f, 0.87f)
            val l = (0.15f * w).toInt(); val r = (0.85f * w).toInt()
            val t = (0.13f * h).toInt(); val b = (0.87f * h).toInt()
            // Subtle contrast: desk is light gray (205, 200, 194) vs white page (248, 248, 246)
            val px = IntArray(w * h) { Color.rgb(205, 200, 194) }
            for (y in t..b) {
                val row = y * w
                val isRule = y >= t + 28 && (y - t) % 18 == 0
                for (x in l..r) {
                    px[row + x] = if (isRule) Color.rgb(202, 214, 228) else Color.rgb(248, 248, 246)
                }
            }
            // Faint pencil/blue-ballpoint notes
            drawNotes(px, w, h, l + 16, r - 16, t + 36, b - 20, 18, Color.rgb(112, 122, 152), seed = 66)
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            assertNotebookDetected("low_contrast_light_desk", res, expected, 0.045f, ms)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun openNotebookSpread_withCenterSpineCrease() {
        val w = 440
        val h = 320
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = rectQuad(0.10f, 0.12f, 0.90f, 0.88f)
            val l = (0.10f * w).toInt(); val r = (0.90f * w).toInt()
            val t = (0.12f * h).toInt(); val b = (0.88f * h).toInt()
            val midX = w / 2
            val px = IntArray(w * h) { Color.rgb(52, 46, 40) }
            for (y in t..b) {
                val row = y * w
                val isRule = y >= t + 22 && (y - t) % 16 == 0
                for (x in l..r) {
                    val distMid = abs(x - midX)
                    val creaseShade = if (distMid < 12) 0.55f + 0.45f * (distMid / 12f) else 1f
                    val br = if (isRule) 174f else 248f
                    val bg = if (isRule) 196f else 246f
                    val bb = if (isRule) 224f else 238f
                    px[row + x] = Color.rgb(
                        (br * creaseShade).toInt().coerceIn(0, 255),
                        (bg * creaseShade).toInt().coerceIn(0, 255),
                        (bb * creaseShade).toInt().coerceIn(0, 255)
                    )
                }
            }
            // Notes on BOTH left and right pages
            drawNotes(px, w, h, l + 16, midX - 20, t + 30, b - 18, 16, Color.rgb(28, 34, 68), seed = 77)
            drawNotes(px, w, h, midX + 20, r - 16, t + 30, b - 18, 16, Color.rgb(28, 34, 68), seed = 78)
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            assertNotebookDetected("open_notebook_spread", res, expected, 0.050f, ms)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun thickStackedNotebook_withParallelOuterPageEdges() {
        val w = 320
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val expected = rectQuad(0.14f, 0.12f, 0.84f, 0.86f)
            val l = (0.14f * w).toInt(); val r = (0.84f * w).toInt()
            val t = (0.12f * h).toInt(); val b = (0.86f * h).toInt()
            val px = IntArray(w * h) { Color.rgb(58, 48, 40) }
            // Underlying stacked pages slightly offset right & bottom
            for (y in (t + 4)..(b + 14)) {
                val row = y * w
                for (x in (l + 4)..(r + 12)) {
                    val stripe = if ((x + y) % 3 == 0) 205 else 182
                    px[row + x] = Color.rgb(stripe, stripe - 4, stripe - 10)
                }
            }
            // Crisp top writing sheet
            for (y in t..b) {
                val row = y * w
                val isRule = y >= t + 26 && (y - t) % 18 == 0
                for (x in l..r) {
                    px[row + x] = if (isRule) Color.rgb(174, 198, 224) else Color.rgb(248, 247, 242)
                }
            }
            drawNotes(px, w, h, l + 16, r - 16, t + 36, b - 18, 18, Color.rgb(28, 32, 62), seed = 88)
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            // Accepts either the top writing sheet or the full white page block (within 0.06) without cropping notes
            report("thick_stacked_notebook", res, expected, ms)
            assertTrue("Expected thick stacked notebook to be detected", res.isDetected)
            assertTrue("TL.x near 0.14 (got ${res.corners[0].x})", res.corners[0].x in 0.09f..0.19f)
            assertTrue("TL.y near 0.12 (got ${res.corners[0].y})", res.corners[0].y in 0.07f..0.17f)
            assertTrue("BR.x must cover writing page >= 0.80 (got ${res.corners[2].x})", res.corners[2].x in 0.80f..0.92f)
            assertTrue("BR.y must cover writing page >= 0.82 (got ${res.corners[2].y})", res.corners[2].y in 0.82f..0.94f)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun notebookBatchStress50x_variedAnglesAndLighting_consistentAndFast() {
        val w = 300
        val h = 400
        val rng = Random(2026)
        var totalMs = 0.0
        var maxErrAll = 0f
        var passCount = 0
        val runs = 50
        for (i in 0 until runs) {
            val left = 0.10f + rng.nextFloat() * 0.09f
            val right = 0.81f + rng.nextFloat() * 0.10f
            val top = 0.08f + rng.nextFloat() * 0.09f
            val bot = 0.82f + rng.nextFloat() * 0.10f
            val tilt = (rng.nextFloat() - 0.5f) * 0.06f
            val expected = listOf(
                NormalizedPoint((left + tilt).coerceIn(0.05f, 0.25f), top),
                NormalizedPoint((right + tilt).coerceIn(0.75f, 0.95f), (top - tilt * 0.6f).coerceIn(0.05f, 0.25f)),
                NormalizedPoint((right - tilt).coerceIn(0.75f, 0.95f), bot),
                NormalizedPoint((left - tilt).coerceIn(0.05f, 0.25f), (bot + tilt * 0.6f).coerceIn(0.75f, 0.95f))
            )
            val deskBase = 40 + rng.nextInt(55)
            val px = IntArray(w * h)
            for (y in 0 until h) {
                val ny = y.toFloat() / h
                val row = y * w
                val isRule = y % 16 == 0
                for (x in 0 until w) {
                    val nx = x.toFloat() / w
                    if (pointInQuad(nx, ny, expected)) {
                        val isInk = (y % 16 in 4..6) && nx in (left + 0.10f)..(right - 0.10f) &&
                            ny in (top + 0.10f)..(bot - 0.10f) && ((x + i * 7) % 13 < 7)
                        px[row + x] = when {
                            isInk -> Color.rgb(32, 36, 72)
                            isRule -> Color.rgb(176, 198, 224)
                            else -> Color.rgb(246, 244, 236)
                        }
                    } else {
                        px[row + x] = Color.rgb(deskBase + 10, deskBase, (deskBase - 8).coerceAtLeast(10))
                    }
                }
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                bmp.setPixels(px, 0, w, 0, 0, w, h)
                val t0 = System.nanoTime()
                val res = DocumentEdgeDetector.detectFromBitmap(bmp)
                totalMs += (System.nanoTime() - t0) / 1e6
                val err = maxCornerErr(res.corners, expected)
                if (err > maxErrAll) maxErrAll = err
                if (res.isDetected && res.confidence.isFinite() && err <= 0.055f) passCount++
            } finally {
                bmp.recycle()
            }
        }
        val avgMs = totalMs / runs
        println("NOTEBOOK_BATCH_50X passed=$passCount/$runs avgMs=${"%.1f".format(avgMs)} maxErr=${"%.4f".format(maxErrAll)}")
        assertTrue("Expected >= 48/50 varied notebooks to pass accurately, got $passCount/50 (maxErr=$maxErrAll)", passCount >= 48)
        assertTrue("Batch average too slow: ${avgMs}ms", avgMs < 180.0)
    }

    @Test
    fun frameBleedingTextbookSpread_preservesMarginTextAndFindsGutterAndDesk() {
        val w = 320
        val h = 480
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val gutterX = (0.91f * w).toInt()
            val deskY = (0.64f * h).toInt()
            val px = IntArray(w * h)
            for (y in 0 until h) {
                val ny = y.toFloat() / h
                val row = y * w
                for (x in 0 until w) {
                    val nx = x.toFloat() / w
                    px[row + x] = when {
                        // Dark reddish-brown desk below bottom edge
                        y >= deskY -> Color.rgb(168, 60, 30)
                        // Deep book spine shadow + heavily shaded facing page right of gutter
                        x in gutterX until (gutterX + 5) -> Color.rgb(62, 54, 48)
                        x >= gutterX + 5 -> Color.rgb(104, 92, 82)
                        // Open textbook page bleeding off BOTH left (x=0) and top (y=0) edges
                        // with realistic warm lighting gradient (darker near top-left)
                        else -> {
                            val shade = (0.82f + 0.18f * ny + 0.05f * (1f - nx)).coerceIn(0.80f, 1.0f)
                            Color.rgb(
                                (196f * shade).toInt(),
                                (192f * shade).toInt(),
                                (184f * shade).toInt()
                            )
                        }
                    }
                }
            }
            // Dense printed text extending right up to left border (x=4) and top border (y=6)
            drawNotes(px, w, h, 4, gutterX - 10, 6, deskY - 14, 18, Color.rgb(34, 34, 38), seed = 99)
            bmp.setPixels(px, 0, w, 0, 0, w, h)

            val t0 = System.nanoTime()
            val res = DocumentEdgeDetector.detectFromBitmap(bmp)
            val ms = (System.nanoTime() - t0) / 1e6
            val expected = rectQuad(0f, 0f, 0.91f, 0.64f)
            assertNotebookDetected("frame_bleed_textbook", res, expected, 0.035f, ms)
            assertTrue("Expected high confidence >= 0.88 on crisp visible gutter/desk edges, got ${res.confidence}", res.confidence >= 0.88f)
            assertTrue("Left edge must stay flush (<= 0.015) so margin text is never clipped, got ${res.corners[0].x}", res.corners[0].x <= 0.015f)
            assertTrue("Top edge must stay flush (<= 0.015) so top row is never clipped, got ${res.corners[0].y}", res.corners[0].y <= 0.015f)
        } finally {
            bmp.recycle()
        }
    }
}
