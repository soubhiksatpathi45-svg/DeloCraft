package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.domain.model.DocumentFilter
import com.example.domain.model.DoodlePath
import com.example.domain.model.ImageEditConfig
import com.example.domain.model.NormalizedPoint
import com.example.domain.model.TargetDpiOption
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class ImageProcessingEngine(private val context: Context) {

    fun decodeImageDimensions(sourcePath: String): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openInputStream(sourcePath)?.use { BitmapFactory.decodeStream(it, null, opts) }
        val exifOrientation = readExifOrientation(sourcePath)
        val rotated = exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE
        return if (rotated) opts.outHeight to opts.outWidth else opts.outWidth to opts.outHeight
    }

    fun decodeSampledBitmap(
        sourcePath: String,
        maxLongEdgePx: Int,
        preferRgb565: Boolean = false
    ): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openInputStream(sourcePath)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

        val targetMax = if (maxLongEdgePx <= 0 || maxLongEdgePx == Int.MAX_VALUE) {
            max(opts.outWidth, opts.outHeight)
        } else {
            maxLongEdgePx
        }

        // Tight power-of-two subsampling prevents decoding 4x extra pixels on budget devices
        var inSampleSize = 1
        val longEdge = max(opts.outWidth, opts.outHeight)
        while ((longEdge / (inSampleSize * 2)) >= targetMax) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            this.inPreferredConfig = if (preferRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val raw = try {
            openInputStream(sourcePath)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        } catch (_: OutOfMemoryError) {
            // Retry once with doubled sample size & RGB_565 to survive tight RAM ceilings
            val fallbackOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize * 2
                this.inPreferredConfig = Bitmap.Config.RGB_565
            }
            openInputStream(sourcePath)?.use {
                runCatching { BitmapFactory.decodeStream(it, null, fallbackOpts) }.getOrNull()
            }
        } ?: return null

        val oriented = applyExifOrientation(raw, readExifOrientation(sourcePath))
        if (oriented !== raw) raw.recycle()
        return downscaleIfNeeded(oriented, targetMax)
    }

    fun processBitmapForExport(
        sourcePath: String,
        editConfig: ImageEditConfig,
        exportMaxLongEdge: Int,
        preferRgb565: Boolean = false
    ): Bitmap? {
        val dpiCap = if (editConfig.targetDpi != TargetDpiOption.AUTO) {
            min(exportMaxLongEdge, editConfig.targetDpi.maxLongEdgePx)
        } else {
            exportMaxLongEdge
        }
        val scaledCap = if (dpiCap == Int.MAX_VALUE) {
            Int.MAX_VALUE
        } else {
            ((dpiCap * (editConfig.scalePercent.coerceIn(10, 100) / 100f))).roundToInt().coerceAtLeast(320)
        }

        val needsAlpha = editConfig.doodles.isNotEmpty()
        var current = decodeSampledBitmap(
            sourcePath = sourcePath,
            maxLongEdgePx = scaledCap,
            preferRgb565 = preferRgb565 && !needsAlpha
        ) ?: return null

        // 1. Apply 4-corner perspective warp if defined
        val corners = editConfig.perspectiveCorners
        if (corners != null && corners.size == 4 && !isIdentityCorners(corners)) {
            val warped = warpPerspective(current, corners)
            if (warped !== current) current.recycle()
            current = warped
        }

        // 2. Apply crop rect if non-full
        val crop = editConfig.cropRect
        if (crop.left > 0.005f || crop.top > 0.005f || crop.right < 0.995f || crop.bottom < 0.995f) {
            if (current.width > 1 && current.height > 1) {
                val leftNorm = crop.left.coerceIn(0f, 0.98f)
                val topNorm = crop.top.coerceIn(0f, 0.98f)
                val rightNorm = crop.right.coerceIn(min(leftNorm + 0.02f, 1f), 1f)
                val bottomNorm = crop.bottom.coerceIn(min(topNorm + 0.02f, 1f), 1f)
                val l = (leftNorm * current.width).roundToInt().coerceIn(0, current.width - 1)
                val t = (topNorm * current.height).roundToInt().coerceIn(0, current.height - 1)
                val r = (rightNorm * current.width).roundToInt().coerceIn(l + 1, current.width)
                val b = (bottomNorm * current.height).roundToInt().coerceIn(t + 1, current.height)
                val cw = (r - l).coerceIn(1, current.width - l)
                val ch = (b - t).coerceIn(1, current.height - t)
                val cropped = Bitmap.createBitmap(current, l, t, cw, ch)
                if (cropped !== current) current.recycle()
                current = cropped
            }
        }

        // 3. Apply rotation, straighten, and flip
        val totalRotation = editConfig.rotationDegrees.toFloat() + editConfig.straightenDegrees
        if (totalRotation != 0f || editConfig.flipHorizontal || editConfig.flipVertical) {
            val matrix = Matrix().apply {
                if (editConfig.flipHorizontal || editConfig.flipVertical) {
                    postScale(
                        if (editConfig.flipHorizontal) -1f else 1f,
                        if (editConfig.flipVertical) -1f else 1f
                    )
                }
                if (totalRotation != 0f) {
                    postRotate(totalRotation)
                }
            }
            val transformed = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            if (transformed !== current) current.recycle()
            current = transformed
        }

        // 4. Apply scale percentage when user explicitly downscaled without exportMax cap
        if (editConfig.scalePercent < 100 && exportMaxLongEdge == Int.MAX_VALUE) {
            val sw = (current.width * editConfig.scalePercent / 100f).roundToInt().coerceAtLeast(64)
            val sh = (current.height * editConfig.scalePercent / 100f).roundToInt().coerceAtLeast(64)
            val scaled = Bitmap.createScaledBitmap(current, sw, sh, true)
            if (scaled !== current) current.recycle()
            current = scaled
        }

        // 5. Apply document filters & color adjustments
        val needsFilter = editConfig.filter != DocumentFilter.ORIGINAL ||
            editConfig.brightness != 0f ||
            editConfig.contrast != 1f ||
            editConfig.saturation != 1f ||
            editConfig.details > 0.01f
        if (needsFilter) {
            val filtered = applyDocumentFilter(
                source = current,
                filter = editConfig.filter,
                brightness = editConfig.brightness,
                contrast = editConfig.contrast,
                saturation = editConfig.saturation,
                details = editConfig.details
            )
            if (filtered !== current) current.recycle()
            current = filtered
        }

        // 6. Burn doodles if present
        if (editConfig.doodles.isNotEmpty()) {
            val mutable = if (current.isMutable) current else {
                val copy = current.copy(Bitmap.Config.ARGB_8888, true)
                if (copy != null) {
                    current.recycle()
                    copy
                } else {
                    current
                }
            }
            if (mutable.isMutable) {
                drawDoodlesOnBitmap(mutable, editConfig.doodles)
            }
            current = mutable
        }

        return downscaleIfNeeded(current, scaledCap)
    }

    /**
     * Renders an interactive preview strictly from an already-decoded base bitmap so
     * dragging crop dots, sliders, or doodle strokes feels instantaneous on budget phones.
     */
    fun renderPreviewFromBase(
        base: Bitmap,
        editConfig: ImageEditConfig,
        includeCropAndPerspective: Boolean = true,
        includeDoodles: Boolean = true
    ): Bitmap {
        var current = base.copy(Bitmap.Config.ARGB_8888, true) ?: return base

        if (includeCropAndPerspective) {
            val corners = editConfig.perspectiveCorners
            if (corners != null && corners.size == 4 && !isIdentityCorners(corners)) {
                val warped = warpPerspective(current, corners)
                if (warped !== current) current.recycle()
                current = warped
            }
            val crop = editConfig.cropRect
            if (crop.left > 0.005f || crop.top > 0.005f || crop.right < 0.995f || crop.bottom < 0.995f) {
                if (current.width > 1 && current.height > 1) {
                    val leftNorm = crop.left.coerceIn(0f, 0.98f)
                    val topNorm = crop.top.coerceIn(0f, 0.98f)
                    val rightNorm = crop.right.coerceIn(min(leftNorm + 0.02f, 1f), 1f)
                    val bottomNorm = crop.bottom.coerceIn(min(topNorm + 0.02f, 1f), 1f)
                    val l = (leftNorm * current.width).roundToInt().coerceIn(0, current.width - 1)
                    val t = (topNorm * current.height).roundToInt().coerceIn(0, current.height - 1)
                    val r = (rightNorm * current.width).roundToInt().coerceIn(l + 1, current.width)
                    val b = (bottomNorm * current.height).roundToInt().coerceIn(t + 1, current.height)
                    val cw = (r - l).coerceIn(1, current.width - l)
                    val ch = (b - t).coerceIn(1, current.height - t)
                    val cropped = Bitmap.createBitmap(current, l, t, cw, ch)
                    if (cropped !== current) current.recycle()
                    current = cropped
                }
            }
        }

        val totalRotation = editConfig.rotationDegrees.toFloat() + editConfig.straightenDegrees
        if (totalRotation != 0f || editConfig.flipHorizontal || editConfig.flipVertical) {
            val matrix = Matrix().apply {
                if (editConfig.flipHorizontal || editConfig.flipVertical) {
                    postScale(
                        if (editConfig.flipHorizontal) -1f else 1f,
                        if (editConfig.flipVertical) -1f else 1f
                    )
                }
                if (totalRotation != 0f) {
                    postRotate(totalRotation)
                }
            }
            val transformed = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            if (transformed !== current) current.recycle()
            current = transformed
        }

        val needsFilter = editConfig.filter != DocumentFilter.ORIGINAL ||
            editConfig.brightness != 0f ||
            editConfig.contrast != 1f ||
            editConfig.saturation != 1f ||
            editConfig.details > 0.01f
        if (needsFilter) {
            val filtered = applyDocumentFilter(
                source = current,
                filter = editConfig.filter,
                brightness = editConfig.brightness,
                contrast = editConfig.contrast,
                saturation = editConfig.saturation,
                details = editConfig.details
            )
            if (filtered !== current) current.recycle()
            current = filtered
        }

        if (includeDoodles && editConfig.doodles.isNotEmpty()) {
            val mutable = if (current.isMutable) current else {
                val copy = current.copy(Bitmap.Config.ARGB_8888, true)
                if (copy != null) {
                    current.recycle()
                    copy
                } else {
                    current
                }
            }
            if (mutable.isMutable) {
                drawDoodlesOnBitmap(mutable, editConfig.doodles)
            }
            current = mutable
        }

        return current
    }

    /**
     * High-accuracy local page-boundary detector tuned for budget Android devices.
     * Decodes a color 384px sample so faint borders, shadows, and low-contrast paper
     * edges stay crisp without allocating heavy full-resolution buffers.
     */
    fun autoDetectPageResult(sourcePath: String): DetectedDocumentQuad {
        val sample = decodeSampledBitmap(sourcePath, maxLongEdgePx = 384, preferRgb565 = false)
            ?: return DetectedDocumentQuad(
                corners = DocumentEdgeDetector.fullFrameCorners(),
                confidence = 0f,
                areaRatio = 1f,
                isDetected = false
            )
        return try {
            autoDetectPageResult(sample)
        } finally {
            sample.recycle()
        }
    }

    fun autoDetectPageResult(bitmap: Bitmap): DetectedDocumentQuad {
        return DocumentEdgeDetector.detectFromBitmap(bitmap)
    }

    fun autoDetectPageBounds(sourcePath: String): List<NormalizedPoint> {
        return autoDetectPageResult(sourcePath).corners
    }

    fun autoDetectPageBounds(bitmap: Bitmap): List<NormalizedPoint> {
        return DocumentEdgeDetector.detectFromBitmap(bitmap).corners
    }

    fun defaultInsetCorners(inset: Float = 0.05f): List<NormalizedPoint> = listOf(
        NormalizedPoint(inset, inset),
        NormalizedPoint(1f - inset, inset),
        NormalizedPoint(1f - inset, 1f - inset),
        NormalizedPoint(inset, 1f - inset)
    )

    fun warpPerspective(source: Bitmap, corners: List<NormalizedPoint>): Bitmap {
        if (corners.size != 4) return source
        val tl = corners[0]
        val tr = corners[1]
        val br = corners[2]
        val bl = corners[3]

        val srcPts = floatArrayOf(
            tl.x * source.width, tl.y * source.height,
            tr.x * source.width, tr.y * source.height,
            br.x * source.width, br.y * source.height,
            bl.x * source.width, bl.y * source.height
        )

        val widthTop = hypot((tr.x - tl.x) * source.width, (tr.y - tl.y) * source.height)
        val widthBot = hypot((br.x - bl.x) * source.width, (br.y - bl.y) * source.height)
        val heightLeft = hypot((bl.x - tl.x) * source.width, (bl.y - tl.y) * source.height)
        val heightRight = hypot((br.x - tr.x) * source.width, (br.y - tr.y) * source.height)

        val maxOutW = max(64, source.width * 2)
        val maxOutH = max(64, source.height * 2)
        val outW = max(widthTop, widthBot).roundToInt().coerceIn(16, maxOutW)
        val outH = max(heightLeft, heightRight).roundToInt().coerceIn(16, maxOutH)

        val dstPts = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        if (!ok) return source

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    fun composeDocumentColorMatrix(
        filter: DocumentFilter,
        brightness: Float = 0f,
        contrast: Float = 1f,
        saturation: Float = 1f,
        details: Float = 0f
    ): ColorMatrix {
        val cm = ColorMatrix()

        when (filter) {
            DocumentFilter.ORIGINAL -> Unit
            DocumentFilter.DOCS -> {
                // Crisp paper brightening + clean dark text legibility
                cm.postConcat(contrastBrightnessMatrix(1.42f, 22f))
                val sat = ColorMatrix().apply { setSaturation(0.35f) }
                cm.postConcat(sat)
            }
            DocumentFilter.IMAGE -> {
                // Balanced vivid photo rendering
                cm.postConcat(contrastBrightnessMatrix(1.12f, 8f))
                val sat = ColorMatrix().apply { setSaturation(1.22f) }
                cm.postConcat(sat)
            }
            DocumentFilter.SUPER -> {
                // High-contrast clean white background with punchy ink
                cm.postConcat(contrastBrightnessMatrix(1.78f, 34f))
                val sat = ColorMatrix().apply { setSaturation(0.75f) }
                cm.postConcat(sat)
            }
            DocumentFilter.AUTO_ENHANCE -> {
                cm.postConcat(contrastBrightnessMatrix(1.24f, 14f))
                val sat = ColorMatrix().apply { setSaturation(1.15f) }
                cm.postConcat(sat)
            }
            DocumentFilter.ENHANCE2 -> {
                cm.postConcat(contrastBrightnessMatrix(1.48f, 26f))
                val sat = ColorMatrix().apply { setSaturation(1.28f) }
                cm.postConcat(sat)
            }
            DocumentFilter.MAGIC_COLOR -> {
                cm.postConcat(contrastBrightnessMatrix(1.38f, 18f))
                val sat = ColorMatrix().apply { setSaturation(1.35f) }
                cm.postConcat(sat)
            }
            DocumentFilter.GRAYSCALE -> {
                val sat = ColorMatrix().apply { setSaturation(0f) }
                cm.postConcat(sat)
                cm.postConcat(contrastBrightnessMatrix(1.16f, 8f))
            }
            DocumentFilter.CRISP_BW -> {
                val sat = ColorMatrix().apply { setSaturation(0f) }
                cm.postConcat(sat)
                cm.postConcat(contrastBrightnessMatrix(2.35f, -110f))
            }
            DocumentFilter.BW2 -> {
                val sat = ColorMatrix().apply { setSaturation(0f) }
                cm.postConcat(sat)
                cm.postConcat(contrastBrightnessMatrix(1.75f, -36f))
            }
            DocumentFilter.INVERT -> {
                val sat = ColorMatrix().apply { setSaturation(0.15f) }
                cm.postConcat(sat)
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            -1.08f, 0f, 0f, 0f, 258f,
                            0f, -1.08f, 0f, 0f, 262f,
                            0f, 0f, -1.05f, 0f, 268f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            DocumentFilter.LIGHTEN -> {
                cm.postConcat(contrastBrightnessMatrix(1.18f, 38f))
            }
        }

        if (saturation != 1f) {
            val userSat = ColorMatrix().apply { setSaturation(saturation) }
            cm.postConcat(userSat)
        }
        val effectiveContrast = if (details > 0f) contrast * (1f + details.coerceIn(0f, 1f) * 0.28f) else contrast
        if (effectiveContrast != 1f || brightness != 0f) {
            cm.postConcat(contrastBrightnessMatrix(effectiveContrast, brightness * 255f))
        }
        return cm
    }

    fun applyDocumentFilter(
        source: Bitmap,
        filter: DocumentFilter,
        brightness: Float = 0f,
        contrast: Float = 1f,
        saturation: Float = 1f,
        details: Float = 0f
    ): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = composeDocumentColorMatrix(filter, brightness, contrast, saturation, details = 0f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return if (details > 0.02f) {
            val sharpened = applySharpen(out, details.coerceIn(0f, 1f))
            if (sharpened !== out) out.recycle()
            sharpened
        } else {
            out
        }
    }

    private fun applySharpen(source: Bitmap, amount: Float): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 3 || h < 3 || amount <= 0.02f) return source
        return try {
            val pixels = IntArray(w * h)
            val outPixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)
            System.arraycopy(pixels, 0, outPixels, 0, pixels.size)
            val k = amount * 0.72f
            val centerW = 1f + 4f * k
            for (y in 1 until h - 1) {
                val rowOffset = y * w
                for (x in 1 until w - 1) {
                    val idx = rowOffset + x
                    val c = pixels[idx]
                    val l = pixels[idx - 1]
                    val r = pixels[idx + 1]
                    val u = pixels[idx - w]
                    val d = pixels[idx + w]

                    val cr = (c ushr 16) and 0xFF
                    val cg = (c ushr 8) and 0xFF
                    val cb = c and 0xFF

                    val nr = (cr * centerW - (((l ushr 16) and 0xFF) + ((r ushr 16) and 0xFF) + ((u ushr 16) and 0xFF) + ((d ushr 16) and 0xFF)) * k)
                        .roundToInt().coerceIn(0, 255)
                    val ng = (cg * centerW - (((l ushr 8) and 0xFF) + ((r ushr 8) and 0xFF) + ((u ushr 8) and 0xFF) + ((d ushr 8) and 0xFF)) * k)
                        .roundToInt().coerceIn(0, 255)
                    val nb = (cb * centerW - ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) * k)
                        .roundToInt().coerceIn(0, 255)

                    outPixels[idx] = (c and -0x1000000) or (nr shl 16) or (ng shl 8) or nb
                }
            }
            val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            result.setPixels(outPixels, 0, w, 0, 0, w, h)
            result
        } catch (_: OutOfMemoryError) {
            source
        }
    }

    fun drawDoodlesOnBitmap(target: Bitmap, doodles: List<DoodlePath>) {
        val canvas = Canvas(target)
        val baseDim = min(target.width, target.height).toFloat().coerceAtLeast(1f)
        for (doodle in doodles) {
            if (doodle.points.isEmpty()) continue
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = doodle.colorArgb.toInt()
                alpha = (doodle.alpha.coerceIn(0.05f, 1f) * 255).roundToInt()
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = (doodle.strokeWidthNorm * baseDim).coerceAtLeast(2f)
            }
            if (doodle.points.size == 1) {
                val p = doodle.points.first()
                canvas.drawPoint(p.x * target.width, p.y * target.height, paint)
            } else {
                val path = Path()
                val first = doodle.points.first()
                path.moveTo(first.x * target.width, first.y * target.height)
                for (i in 1 until doodle.points.size) {
                    val prev = doodle.points[i - 1]
                    val curr = doodle.points[i]
                    val midX = ((prev.x + curr.x) * 0.5f) * target.width
                    val midY = ((prev.y + curr.y) * 0.5f) * target.height
                    path.quadTo(prev.x * target.width, prev.y * target.height, midX, midY)
                }
                val last = doodle.points.last()
                path.lineTo(last.x * target.width, last.y * target.height)
                canvas.drawPath(path, paint)
            }
        }
    }

    /**
     * Combines front & back ID card images neatly onto a single A4 portrait white sheet.
     */
    fun composeIdCardSheet(frontPath: String, backPath: String, outputFile: File): File? {
        val front = decodeSampledBitmap(frontPath, 1600) ?: return null
        var back: Bitmap? = null
        var sheet: Bitmap? = null
        try {
            back = decodeSampledBitmap(backPath, 1600)
            val pageW = 1654 // A4 @ 200 DPI
            val pageH = 2339
            sheet = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.WHITE)

            val margin = 180f
            val cardW = pageW - margin * 2
            val cardH = cardW * (53.98f / 85.6f)
            val topY1 = pageH * 0.18f
            val topY2 = topY1 + cardH + 140f

            drawBitmapFitted(canvas, front, margin, topY1, cardW, cardH)
            if (back != null) {
                drawBitmapFitted(canvas, back, margin, topY2, cardW, cardH)
            }

            FileOutputStream(outputFile).use { out ->
                sheet.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            return outputFile
        } finally {
            if (!front.isRecycled) front.recycle()
            if (back != null && !back.isRecycled) back.recycle()
            if (sheet != null && !sheet.isRecycled) sheet.recycle()
        }
    }

    private fun drawBitmapFitted(
        canvas: Canvas,
        bmp: Bitmap,
        left: Float,
        top: Float,
        boxW: Float,
        boxH: Float
    ) {
        val scale = min(boxW / bmp.width, boxH / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val dx = left + (boxW - dw) / 2f
        val dy = top + (boxH - dh) / 2f
        val dst = android.graphics.RectF(dx, dy, dx + dw, dy + dh)
        canvas.drawBitmap(bmp, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    fun compressBitmapToJpegBytes(bitmap: Bitmap, quality: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 100), baos)
        return baos.toByteArray()
    }

    private fun contrastBrightnessMatrix(contrast: Float, brightnessOffset: Float): ColorMatrix {
        val t = (1f - contrast) * 128f + brightnessOffset
        return ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, t,
                0f, contrast, 0f, 0f, t,
                0f, 0f, contrast, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun downscaleIfNeeded(bmp: Bitmap, maxLongEdge: Int): Bitmap {
        if (maxLongEdge <= 0 || maxLongEdge == Int.MAX_VALUE) return bmp
        val longEdge = max(bmp.width, bmp.height)
        if (longEdge <= maxLongEdge) return bmp
        val ratio = maxLongEdge.toFloat() / longEdge.toFloat()
        val w = (bmp.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (bmp.height * ratio).roundToInt().coerceAtLeast(1)
        val resized = Bitmap.createScaledBitmap(bmp, w, h, true)
        if (resized !== bmp) bmp.recycle()
        return resized
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun readExifOrientation(sourcePath: String): Int {
        return runCatching {
            openInputStream(sourcePath)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun openInputStream(sourcePath: String): InputStream? {
        return runCatching {
            if (sourcePath.startsWith("content://") || sourcePath.startsWith("file://")) {
                context.contentResolver.openInputStream(Uri.parse(sourcePath))
            } else {
                File(sourcePath).inputStream()
            }
        }.getOrNull()
    }

    private fun isIdentityCorners(corners: List<NormalizedPoint>): Boolean {
        return corners[0].x < 0.01f && corners[0].y < 0.01f &&
            corners[1].x > 0.99f && corners[1].y < 0.01f &&
            corners[2].x > 0.99f && corners[2].y > 0.99f &&
            corners[3].x < 0.01f && corners[3].y > 0.99f
    }
}
