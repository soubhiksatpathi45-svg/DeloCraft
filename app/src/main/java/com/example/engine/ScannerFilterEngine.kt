package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.runtime.Immutable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dedicated document scanner enhancement presets.
 * Includes true local adaptive thresholding (shadow-free B&W) and illumination-normalized
 * Magic Color so uneven desk lighting and page shadows vanish cleanly.
 *
 * Engineered for 4GB RAM budget phones: uses a 4x downsampled integral-image illumination
 * map (16x lower RAM, ~3x faster) with smooth bilinear interpolation and in-place pixel reuse.
 */
enum class ScannerFilterPreset(
    val label: String,
    val shortLabel: String,
    val supportsThreshold: Boolean = false
) {
    ORIGINAL("Original", "Original"),
    AUTO_ENHANCE("Auto Enhance", "Auto"),
    SUPER_CRISP("HD Crisp", "HD Crisp"),
    MAGIC_COLOR("Magic Color", "Magic"),
    INK_BOOST("Ink Boost", "Ink Boost", supportsThreshold = true),
    WHITEBOARD("Whiteboard", "Board"),
    ADAPTIVE_BW("Adaptive B&W", "Magic B&W", supportsThreshold = true),
    CRISP_BW("Sharp B&W", "Sharp B&W", supportsThreshold = true),
    OCR_CLEAR("OCR Clear", "OCR Clear", supportsThreshold = true),
    GRAYSCALE("Grayscale", "Gray"),
    WARM_PAPER("Warm Paper", "Warm")
}

@Immutable
data class ScannerFilterParams(
    val preset: ScannerFilterPreset = ScannerFilterPreset.ADAPTIVE_BW,
    val thresholdBias: Float = 0f, // -0.25f (lighter/thinner ink) .. +0.25f (darker/bolder ink)
    val brightness: Float = 0f,    // -0.35f .. +0.35f
    val contrast: Float = 1f,      // 0.6f .. 1.8f
    val upscale2x: Boolean = false
) {
    val isDefaultForPreset: Boolean
        get() = thresholdBias == 0f && brightness == 0f && contrast == 1f && !upscale2x
}

/**
 * Pure local document image enhancement engine. All operations are non-destructive and
 * never mutate or recycle the caller's source [Bitmap].
 */
object ScannerFilterEngine {

    /**
     * Applies [params] to [source] and returns a fresh ARGB_8888 [Bitmap].
     * Gracefully falls back to a copy on severe memory pressure.
     */
    fun applyPreset(source: Bitmap, params: ScannerFilterParams): Bitmap {
        val working = if (params.upscale2x) {
            upscaleDocument2x(source)
        } else {
            source
        }
        val base = try {
            when (params.preset) {
                ScannerFilterPreset.ORIGINAL -> copyBitmap(working)
                ScannerFilterPreset.AUTO_ENHANCE -> applyAutoEnhance(working)
                ScannerFilterPreset.SUPER_CRISP -> applySuperCrisp(working)
                ScannerFilterPreset.MAGIC_COLOR -> applyMagicColor(working)
                ScannerFilterPreset.INK_BOOST -> applyInkBoost(working, params.thresholdBias)
                ScannerFilterPreset.WHITEBOARD -> applyWhiteboard(working)
                ScannerFilterPreset.ADAPTIVE_BW -> applyAdaptiveBw(working, params.thresholdBias)
                ScannerFilterPreset.CRISP_BW -> applyCrispBw(working, params.thresholdBias)
                ScannerFilterPreset.OCR_CLEAR -> applyOcrClear(working, params.thresholdBias)
                ScannerFilterPreset.GRAYSCALE -> applyShadowFreeGrayscale(working)
                ScannerFilterPreset.WARM_PAPER -> applyWarmPaper(working)
            }
        } catch (_: OutOfMemoryError) {
            if (working !== source && !working.isRecycled) working.recycle()
            return copyBitmap(source)
        } finally {
            if (working !== source && !working.isRecycled) working.recycle()
        }

        if (params.brightness == 0f && params.contrast == 1f) {
            return base
        }

        return try {
            val adjusted = applyBrightnessContrast(base, params.brightness, params.contrast)
            if (adjusted !== base && !base.isRecycled) base.recycle()
            adjusted
        } catch (_: OutOfMemoryError) {
            base
        }
    }

    /**
     * Generates a compact thumbnail preview for every [ScannerFilterPreset] so the user can
     * visually pick the best look before committing.
     */
    fun generateStripThumbnails(
        source: Bitmap,
        maxThumbEdge: Int = 112
    ): Map<ScannerFilterPreset, Bitmap> {
        val longEdge = max(source.width, source.height).coerceAtLeast(1)
        val scale = if (longEdge > maxThumbEdge) maxThumbEdge.toFloat() / longEdge else 1f
        val tw = (source.width * scale).roundToInt().coerceAtLeast(24)
        val th = (source.height * scale).roundToInt().coerceAtLeast(24)
        val mini = Bitmap.createScaledBitmap(source, tw, th, true)
        return try {
            ScannerFilterPreset.entries.associateWith { preset ->
                applyPreset(mini, ScannerFilterParams(preset = preset))
            }
        } finally {
            if (mini !== source && !mini.isRecycled) mini.recycle()
        }
    }

    /**
     * Computes a compact 4x-downsampled local mean luminance map using an integral table.
     * Uses ~16x less RAM than full-res integral tables and removes uneven lighting smoothly.
     */
    private class LocalMeanMap(
        val gridW: Int,
        val gridH: Int,
        val fullW: Int,
        val fullH: Int,
        private val means: FloatArray
    ) {
        fun sample(x: Int, y: Int): Float {
            if (gridW <= 1 || gridH <= 1) return means[0]
            val gx = (x.toFloat() / (fullW - 1).coerceAtLeast(1)) * (gridW - 1)
            val gy = (y.toFloat() / (fullH - 1).coerceAtLeast(1)) * (gridH - 1)
            val x0 = gx.toInt().coerceIn(0, gridW - 1)
            val y0 = gy.toInt().coerceIn(0, gridH - 1)
            val x1 = (x0 + 1).coerceAtMost(gridW - 1)
            val y1 = (y0 + 1).coerceAtMost(gridH - 1)
            val fx = gx - x0
            val fy = gy - y0

            val r0 = y0 * gridW
            val r1 = y1 * gridW
            val top = means[r0 + x0] + (means[r0 + x1] - means[r0 + x0]) * fx
            val bot = means[r1 + x0] + (means[r1 + x1] - means[r1 + x0]) * fx
            return top + (bot - top) * fy
        }
    }

    private fun buildLocalMeanMap(
        pixels: IntArray,
        w: Int,
        h: Int,
        fullRadiusDivisor: Int
    ): LocalMeanMap {
        val factor = when {
            max(w, h) >= 1200 -> 4
            max(w, h) >= 600 -> 3
            max(w, h) >= 240 -> 2
            else -> 1
        }
        val gw = ((w + factor - 1) / factor).coerceAtLeast(4)
        val gh = ((h + factor - 1) / factor).coerceAtLeast(4)
        val stride = gw + 1
        val integral = LongArray(stride * (gh + 1))

        // Downsampled luminance summed directly into integral table (zero extra lum buffer)
        for (gy in 0 until gh) {
            var rowSum = 0L
            val sy = min(h - 1, (gy * factor) + factor / 2)
            val srcRow = sy * w
            val prevRow = gy * stride
            val curRow = (gy + 1) * stride
            for (gx in 0 until gw) {
                val sx = min(w - 1, (gx * factor) + factor / 2)
                val c = pixels[srcRow + sx]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val lum = (r * 77 + g * 150 + b * 29) shr 8
                rowSum += lum
                integral[curRow + gx + 1] = integral[prevRow + gx + 1] + rowSum
            }
        }

        val radius = (min(gw, gh) / fullRadiusDivisor).coerceIn(3, 18)
        val means = FloatArray(gw * gh)
        for (gy in 0 until gh) {
            val y0 = max(0, gy - radius)
            val y1 = min(gh - 1, gy + radius)
            val iTop = y0 * stride
            val iBot = (y1 + 1) * stride
            val boxH = (y1 - y0 + 1)
            val outOff = gy * gw
            for (gx in 0 until gw) {
                val x0 = max(0, gx - radius)
                val x1 = min(gw - 1, gx + radius)
                val count = boxH * (x1 - x0 + 1)
                val sum = integral[iBot + x1 + 1] -
                    integral[iTop + x1 + 1] -
                    integral[iBot + x0] +
                    integral[iTop + x0]
                means[outOff + gx] = sum.toFloat() / count.coerceAtLeast(1)
            }
        }

        return LocalMeanMap(gw, gh, w, h, means)
    }

    /**
     * Memory-lean Bradley-Roth adaptive B&W thresholding using a compact bilinear local mean map.
     * Eliminates harsh shadows, creases, and warm lamp tints while rendering crisp black ink
     * on pure paper white. Operates in-place on the pixel buffer to minimize GC spikes.
     */
    internal fun applyAdaptiveBw(source: Bitmap, thresholdBias: Float = 0f): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 4 || h < 4) return copyBitmap(source)

        val total = w * h
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val meanMap = buildLocalMeanMap(pixels, w, h, fullRadiusDivisor = 12)
        val tRatio = (0.865f + thresholdBias.coerceIn(-0.25f, 0.25f) * 0.42f).coerceIn(0.65f, 0.99f)
        val softBand = 16f

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val c = pixels[idx]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val px = ((r * 77 + g * 150 + b * 29) shr 8).toFloat()

                val thr = meanMap.sample(x, y) * tRatio
                val gray = when {
                    px <= thr - softBand -> 0
                    px >= thr + softBand * 0.4f -> 255
                    else -> {
                        val norm = (px - (thr - softBand)) / (softBand * 1.4f)
                        (norm * norm * 255f).roundToInt().coerceIn(0, 255)
                    }
                }
                pixels[idx] = (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * High-contrast crisp binary B&W filter for receipts, forms, and printed text pages.
     */
    private fun applyCrispBw(source: Bitmap, thresholdBias: Float): Bitmap {
        val adaptive = applyAdaptiveBw(source, thresholdBias + 0.03f)
        val w = adaptive.width
        val h = adaptive.height
        val total = w * h
        val pixels = IntArray(total)
        adaptive.getPixels(pixels, 0, w, 0, 0, w, h)
        val cutoff = (165 + (thresholdBias * 140f).roundToInt()).coerceIn(60, 225)
        for (i in 0 until total) {
            val v = pixels[i] and 0xFF
            pixels[i] = if (v < cutoff) 0xFF0C0D10.toInt() else 0xFFFFFFFF.toInt()
        }
        adaptive.setPixels(pixels, 0, w, 0, 0, w, h)
        return adaptive
    }

    /**
     * Removes uneven desk shadows via local illumination division while keeping ink,
     * highlighters, colored signatures, and stamps crisp and vibrant.
     * Operates in-place using a 4x-downsampled illumination map for 4GB RAM efficiency.
     */
    internal fun applyMagicColor(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 8 || h < 8) return copyBitmap(source)

        val total = w * h
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val meanMap = buildLocalMeanMap(pixels, w, h, fullRadiusDivisor = 9)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val c = pixels[idx]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val localBg = meanMap.sample(x, y).coerceAtLeast(38f)
                val normGain = (242f / localBg).coerceIn(0.82f, 2.35f)
                val nr = ((r * normGain - 128f) * 1.18f + 134f).coerceIn(0f, 255f)
                val ng = ((g * normGain - 128f) * 1.18f + 134f).coerceIn(0f, 255f)
                val nb = ((b * normGain - 128f) * 1.18f + 134f).coerceIn(0f, 255f)

                val gray = nr * 0.299f + ng * 0.587f + nb * 0.114f
                val sat = 1.24f
                val fr = (gray + (nr - gray) * sat).roundToInt().coerceIn(0, 255)
                val fg = (gray + (ng - gray) * sat).roundToInt().coerceIn(0, 255)
                val fb = (gray + (nb - gray) * sat).roundToInt().coerceIn(0, 255)

                pixels[idx] = (0xFF shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Soft illumination-flattened grayscale scan for receipts and clean archival documents.
     */
    private fun applyShadowFreeGrayscale(source: Bitmap): Bitmap {
        val colorClean = applyMagicColor(source)
        val out = Bitmap.createBitmap(colorClean.width, colorClean.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix().apply { setSaturation(0f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(colorClean, 0f, 0f, paint)
        if (colorClean !== source && !colorClean.isRecycled) colorClean.recycle()
        return out
    }

    private fun applyAutoEnhance(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix()
        val contrast = 1.28f
        val brightness = 16f
        val t = (1f - contrast) * 128f + brightness
        cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, t,
                    0f, contrast, 0f, 0f, t,
                    0f, 0f, contrast, 0f, t,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        cm.postConcat(ColorMatrix().apply { setSaturation(1.12f) })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun applyBrightnessContrast(source: Bitmap, brightness: Float, contrast: Float): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bOff = brightness * 255f
        val t = (1f - contrast) * 128f + bOff
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, t,
                0f, contrast, 0f, 0f, t,
                0f, 0f, contrast, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /**
     * RAM-safe 2x HD document upscaler using high-quality filtered scaling followed by a fast
     * unsharp-mask edge crispness pass so small text remains sharp instead of blurry.
     * Never recycles [source].
     */
    fun upscaleDocument2x(source: Bitmap, maxLongEdgePx: Int = 2400): Bitmap {
        val longEdge = max(source.width, source.height).coerceAtLeast(1)
        val desiredScale = (2.0f).coerceAtMost(maxLongEdgePx.toFloat() / longEdge)
        if (desiredScale <= 1.05f) {
            return copyBitmap(source)
        }
        val tw = (source.width * desiredScale).roundToInt().coerceAtLeast(source.width)
        val th = (source.height * desiredScale).roundToInt().coerceAtLeast(source.height)
        val scaled = try {
            Bitmap.createScaledBitmap(source, tw, th, true)
        } catch (_: OutOfMemoryError) {
            return copyBitmap(source)
        }
        return try {
            val sharpened = applyUnsharpMask(scaled, amount = 0.58f, threshold = 4)
            if (sharpened !== scaled && !scaled.isRecycled) scaled.recycle()
            sharpened
        } catch (_: OutOfMemoryError) {
            scaled
        }
    }

    /**
     * HD Crisp: illumination-flattened color document enhanced with local edge sharpening
     * so fine text, formulas, and table lines stand out sharply.
     */
    private fun applySuperCrisp(source: Bitmap): Bitmap {
        val clean = applyMagicColor(source)
        return try {
            val sharp = applyUnsharpMask(clean, amount = 0.72f, threshold = 5)
            if (sharp !== clean && !clean.isRecycled) clean.recycle()
            sharp
        } catch (_: OutOfMemoryError) {
            clean
        }
    }

    /**
     * Ink Boost: amplifies faint pencil, ballpoint, and light printed strokes relative to local
     * paper brightness while preserving natural background whiteness and ink color tint.
     */
    private fun applyInkBoost(source: Bitmap, thresholdBias: Float): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 8 || h < 8) return copyBitmap(source)

        val total = w * h
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val meanMap = buildLocalMeanMap(pixels, w, h, fullRadiusDivisor = 10)
        val inkGain = (1.55f + thresholdBias.coerceIn(-0.25f, 0.25f) * 1.4f).coerceIn(1.1f, 2.1f)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val c = pixels[idx]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val bg = meanMap.sample(x, y).coerceAtLeast(40f)
                val lum = (r * 77 + g * 150 + b * 29) shr 8

                val ratio = lum.toFloat() / bg
                val targetScale = when {
                    ratio >= 0.96f -> 252f / lum.coerceAtLeast(1)
                    ratio >= 0.86f -> {
                        val t = (ratio - 0.86f) / 0.10f
                        val whitePush = 252f / lum.coerceAtLeast(1)
                        val darkPush = (1f - (1f - ratio) * inkGain).coerceIn(0.10f, 1.0f) * (245f / bg)
                        darkPush + (whitePush - darkPush) * t
                    }
                    else -> {
                        val deepened = (1f - (1f - ratio) * inkGain).coerceIn(0.05f, 0.92f)
                        (deepened * 240f) / lum.coerceAtLeast(1)
                    }
                }.coerceIn(0.06f, 2.6f)

                val nr = (r * targetScale).roundToInt().coerceIn(0, 255)
                val ng = (g * targetScale).roundToInt().coerceIn(0, 255)
                val nb = (b * targetScale).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Whiteboard: aggressively neutralizes gray/blue board glare and uneven overhead lights
     * while boosting marker saturation so handwritten board diagrams stay vivid and legible.
     */
    private fun applyWhiteboard(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 8 || h < 8) return copyBitmap(source)

        val total = w * h
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val meanMap = buildLocalMeanMap(pixels, w, h, fullRadiusDivisor = 7)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val c = pixels[idx]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val bg = meanMap.sample(x, y).coerceAtLeast(45f)
                val gain = (250f / bg).coerceIn(0.85f, 2.5f)
                val nr = ((r * gain - 128f) * 1.32f + 136f).coerceIn(0f, 255f)
                val ng = ((g * gain - 128f) * 1.32f + 136f).coerceIn(0f, 255f)
                val nb = ((b * gain - 128f) * 1.32f + 136f).coerceIn(0f, 255f)

                val gray = nr * 0.299f + ng * 0.587f + nb * 0.114f
                val sat = 1.45f
                val fr: Int
                val fg: Int
                val fb: Int
                if (gray >= 232f && absDiffMax(nr, ng, nb) < 28f) {
                    fr = 255; fg = 255; fb = 255
                } else {
                    fr = (gray + (nr - gray) * sat).roundToInt().coerceIn(0, 255)
                    fg = (gray + (ng - gray) * sat).roundToInt().coerceIn(0, 255)
                    fb = (gray + (nb - gray) * sat).roundToInt().coerceIn(0, 255)
                }
                pixels[idx] = (0xFF shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * OCR Clear: clean shadow-free black & white page followed by fast 3x3 isolated-speck
     * denoising so stray paper grain never pollutes text extraction.
     */
    private fun applyOcrClear(source: Bitmap, thresholdBias: Float): Bitmap {
        val bw = applyCrispBw(source, thresholdBias - 0.02f)
        val w = bw.width
        val h = bw.height
        if (w < 6 || h < 6) return bw
        val pixels = IntArray(w * h)
        bw.getPixels(pixels, 0, w, 0, 0, w, h)
        val outPixels = pixels.copyOf()

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val lum = pixels[i] and 0xFF
                if (lum < 128) {
                    var darkNeighbors = 0
                    if ((pixels[i - 1] and 0xFF) < 128) darkNeighbors++
                    if ((pixels[i + 1] and 0xFF) < 128) darkNeighbors++
                    if ((pixels[i - w] and 0xFF) < 128) darkNeighbors++
                    if ((pixels[i + w] and 0xFF) < 128) darkNeighbors++
                    if ((pixels[i - w - 1] and 0xFF) < 128) darkNeighbors++
                    if ((pixels[i - w + 1] and 0xFF) < 128) darkNeighbors++
                    if ((pixels[i + w - 1] and 0xFF) < 128) darkNeighbors++
                    if ((pixels[i + w + 1] and 0xFF) < 128) darkNeighbors++
                    // Drop single isolated dust specks with no supporting stroke neighbors
                    if (darkNeighbors == 0) {
                        outPixels[i] = 0xFFFFFFFF.toInt()
                    }
                }
            }
        }
        bw.setPixels(outPixels, 0, w, 0, 0, w, h)
        return bw
    }

    /**
     * Warm Paper: gentle glare-free archival reading tone with mild edge crispness.
     */
    private fun applyWarmPaper(source: Bitmap): Bitmap {
        val crisp = applySuperCrisp(source)
        val out = Bitmap.createBitmap(crisp.width, crisp.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix(
            floatArrayOf(
                1.02f, 0f, 0f, 0f, 5f,
                0f, 0.99f, 0f, 0f, 2f,
                0f, 0f, 0.90f, 0f, -4f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(crisp, 0f, 0f, paint)
        if (crisp !== source && !crisp.isRecycled) crisp.recycle()
        return out
    }

    /**
     * Fast 3x3 unsharp mask sharpening operating purely on integer arrays.
     * Avoids halos via a deadzone [threshold] on flat paper areas.
     */
    private fun applyUnsharpMask(source: Bitmap, amount: Float, threshold: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 4 || h < 4) return copyBitmap(source)

        val total = w * h
        val src = IntArray(total)
        val dst = IntArray(total)
        source.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, total)

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val c = src[i]
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF

                val n1 = src[i - 1]
                val n2 = src[i + 1]
                val n3 = src[i - w]
                val n4 = src[i + w]

                val br = (((n1 shr 16) and 0xFF) + ((n2 shr 16) and 0xFF) + ((n3 shr 16) and 0xFF) + ((n4 shr 16) and 0xFF)) shr 2
                val bg = (((n1 shr 8) and 0xFF) + ((n2 shr 8) and 0xFF) + ((n3 shr 8) and 0xFF) + ((n4 shr 8) and 0xFF)) shr 2
                val bb = ((n1 and 0xFF) + (n2 and 0xFF) + (n3 and 0xFF) + (n4 and 0xFF)) shr 2

                val dr = cr - br
                val dg = cg - bg
                val db = cb - bb

                val nr = if (kotlin.math.abs(dr) >= threshold) (cr + dr * amount).roundToInt().coerceIn(0, 255) else cr
                val ng = if (kotlin.math.abs(dg) >= threshold) (cg + dg * amount).roundToInt().coerceIn(0, 255) else cg
                val nb = if (kotlin.math.abs(db) >= threshold) (cb + db * amount).roundToInt().coerceIn(0, 255) else cb
                dst[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dst, 0, w, 0, 0, w, h)
        return out
    }

    private fun absDiffMax(r: Float, g: Float, b: Float): Float =
        max(kotlin.math.abs(r - g), max(kotlin.math.abs(g - b), kotlin.math.abs(r - b)))

    private fun copyBitmap(source: Bitmap): Bitmap =
        source.copy(Bitmap.Config.ARGB_8888, false) ?: source
}
