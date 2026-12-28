package com.example.engine

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import com.example.domain.model.NormalizedPoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Result of a document edge detection pass.
 * [corners] are always ordered clockwise: TL, TR, BR, BL in normalized [0..1] coordinates.
 */
data class DetectedDocumentQuad(
    val corners: List<NormalizedPoint>,
    val confidence: Float,
    val areaRatio: Float,
    val isDetected: Boolean
)

/**
 * Fast, allocation-light, 100% offline document boundary detector engineered for both
 * live CameraX Y-plane analysis frames (<10ms per frame) and full-resolution still bitmaps.
 */
object DocumentEdgeDetector {

    private const val LIVE_MAX_SIDE = 128
    private const val STILL_MAX_SIDE = 180

    fun defaultInsetCorners(inset: Float = 0.06f): List<NormalizedPoint> = listOf(
        NormalizedPoint(inset, inset),
        NormalizedPoint(1f - inset, inset),
        NormalizedPoint(1f - inset, 1f - inset),
        NormalizedPoint(inset, 1f - inset)
    )

    /**
     * Detects document bounds directly from a CameraX YUV_420_888 luminance (Y) plane buffer
     * with zero Bitmap allocation. Automatically rotates detected coordinates into upright
     * display space using [rotationDegrees].
     */
    fun detectFromLumaPlane(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        rotationDegrees: Int,
        yLength: Int = yBytes.size
    ): DetectedDocumentQuad {
        val effectiveLen = min(yLength, yBytes.size)
        if (width < 24 || height < 24 || effectiveLen <= 0 || rowStride <= 0 || pixelStride <= 0) {
            return fallbackQuad()
        }

        val longEdge = max(width, height).coerceAtLeast(1)
        val scale = if (longEdge > LIVE_MAX_SIDE) LIVE_MAX_SIDE.toFloat() / longEdge else 1f
        val dw = (width * scale).roundToInt().coerceIn(24, LIVE_MAX_SIDE)
        val dh = (height * scale).roundToInt().coerceIn(24, LIVE_MAX_SIDE)

        val lum = IntArray(dw * dh)
        val xStep = (width - 1).toFloat() / (dw - 1).coerceAtLeast(1)
        val yStep = (height - 1).toFloat() / (dh - 1).coerceAtLeast(1)
        val maxIdx = effectiveLen - 1

        for (y in 0 until dh) {
            val srcY = (y * yStep).roundToInt().coerceIn(0, height - 1)
            val rowOff = srcY * rowStride
            val dstOff = y * dw
            for (x in 0 until dw) {
                val srcX = (x * xStep).roundToInt().coerceIn(0, width - 1)
                val idx = (rowOff + srcX * pixelStride).coerceIn(0, maxIdx)
                lum[dstOff + x] = yBytes[idx].toInt() and 0xFF
            }
        }

        val raw = detectFromLuminanceGrid(lum, dw, dh)
        if (!raw.isDetected) return raw

        val rotated = rotateNormalizedQuad(raw.corners, rotationDegrees)
        return raw.copy(corners = orderCornersClockwise(rotated))
    }

    /**
     * Detects document bounds from an upright [Bitmap] (captured photo or gallery import).
     */
    fun detectFromBitmap(bitmap: Bitmap): DetectedDocumentQuad {
        val longEdge = max(bitmap.width, bitmap.height).coerceAtLeast(1)
        val scale = if (longEdge > STILL_MAX_SIDE) STILL_MAX_SIDE.toFloat() / longEdge else 1f
        val dw = (bitmap.width * scale).roundToInt().coerceIn(24, STILL_MAX_SIDE)
        val dh = (bitmap.height * scale).roundToInt().coerceIn(24, STILL_MAX_SIDE)

        val small = if (dw != bitmap.width || dh != bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, dw, dh, true)
        } else {
            bitmap
        }

        return try {
            val pixels = IntArray(dw * dh)
            small.getPixels(pixels, 0, dw, 0, 0, dw, dh)
            val lum = IntArray(dw * dh)
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                lum[i] = (r * 77 + g * 150 + b * 29) shr 8
            }
            detectFromLuminanceGrid(lum, dw, dh)
        } finally {
            if (small !== bitmap && !small.isRecycled) small.recycle()
        }
    }

    /**
     * Core luminance-grid edge detector:
     * 1. Light 3×3 smoothing to suppress paper grain and ISO noise
     * 2. Border-strip median background estimation (supports light-on-dark AND dark-on-light)
     * 3. Adaptive foreground mask + 8-neighbor denoising
     * 4. Extreme-corner quad extraction with convexity, area, and edge-contrast scoring
     * 5. Sobel gradient projection fallback when background illumination varies
     */
    internal fun detectFromLuminanceGrid(
        rawLum: IntArray,
        w: Int,
        h: Int
    ): DetectedDocumentQuad {
        if (w < 20 || h < 20 || rawLum.size < w * h) return fallbackQuad()

        // 1. 3×3 box blur (fast integer pass)
        val lum = IntArray(w * h)
        System.arraycopy(rawLum, 0, lum, 0, w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val sum = rawLum[idx - w - 1] + rawLum[idx - w] + rawLum[idx - w + 1] +
                    rawLum[idx - 1] + rawLum[idx] * 2 + rawLum[idx + 1] +
                    rawLum[idx + w - 1] + rawLum[idx + w] + rawLum[idx + w + 1]
                lum[idx] = sum / 10
            }
        }

        // 2. Sample outer border strip to characterize background luminance
        val borderVals = ArrayList<Int>((w + h) * 4)
        val strip = max(2, min(w, h) / 26)
        for (y in 0 until h) {
            val isTopOrBottom = y < strip || y >= h - strip
            for (x in 0 until w) {
                if (isTopOrBottom || x < strip || x >= w - strip) {
                    borderVals.add(lum[y * w + x])
                }
            }
        }
        borderVals.sort()
        val bgLum = borderVals[borderVals.size / 2]
        var borderVarSum = 0.0
        for (v in borderVals) {
            val d = v - bgLum
            borderVarSum += d * d
        }
        val borderStd = sqrt(borderVarSum / borderVals.size.coerceAtLeast(1))

        // 3. Adaptive foreground segmentation
        val threshold = max(24.0, borderStd * 2.0).coerceAtMost(80.0)
        val fg = BooleanArray(w * h)
        var fgCount = 0
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                if (abs(lum[idx] - bgLum) >= threshold) {
                    fg[idx] = true
                    fgCount++
                }
            }
        }

        val totalArea = (w * h).toFloat()
        val fgFraction = fgCount / totalArea

        if (fgFraction in 0.11f..0.94f) {
            var bestTl = Float.MAX_VALUE
            var bestTr = -Float.MAX_VALUE
            var bestBr = -Float.MAX_VALUE
            var bestBl = Float.MAX_VALUE

            var tl = NormalizedPoint(0.06f, 0.06f)
            var tr = NormalizedPoint(0.94f, 0.06f)
            var br = NormalizedPoint(0.94f, 0.94f)
            var bl = NormalizedPoint(0.06f, 0.94f)
            var cleanCount = 0
            var lumDiffSum = 0L

            for (y in 1 until h - 1) {
                val ny = y.toFloat() / (h - 1).coerceAtLeast(1)
                val row = y * w
                for (x in 1 until w - 1) {
                    val idx = row + x
                    if (!fg[idx]) continue
                    var neighbors = 0
                    if (fg[idx - 1]) neighbors++
                    if (fg[idx + 1]) neighbors++
                    if (fg[idx - w]) neighbors++
                    if (fg[idx + w]) neighbors++
                    if (fg[idx - w - 1]) neighbors++
                    if (fg[idx - w + 1]) neighbors++
                    if (fg[idx + w - 1]) neighbors++
                    if (fg[idx + w + 1]) neighbors++
                    if (neighbors < 5) continue

                    cleanCount++
                    lumDiffSum += abs(lum[idx] - bgLum)
                    val nx = x.toFloat() / (w - 1).coerceAtLeast(1)
                    val sum = nx + ny
                    val diff = nx - ny
                    if (sum < bestTl) {
                        bestTl = sum
                        tl = NormalizedPoint(nx, ny)
                    }
                    if (diff > bestTr) {
                        bestTr = diff
                        tr = NormalizedPoint(nx, ny)
                    }
                    if (sum > bestBr) {
                        bestBr = sum
                        br = NormalizedPoint(nx, ny)
                    }
                    if (diff < bestBl) {
                        bestBl = diff
                        bl = NormalizedPoint(nx, ny)
                    }
                }
            }

            val candidate = orderCornersClockwise(
                listOf(tl, tr, br, bl).map {
                    NormalizedPoint(it.x.coerceIn(0.015f, 0.985f), it.y.coerceIn(0.015f, 0.985f))
                }
            )
            val area = polygonArea(candidate)
            if (cleanCount / totalArea >= 0.09f && isValidConvexQuad(candidate, minArea = 0.13f, maxArea = 0.95f)) {
                val avgContrast = (lumDiffSum.toFloat() / cleanCount.coerceAtLeast(1)) / 255f
                val fillCompactness = ((cleanCount / totalArea) / area.coerceAtLeast(0.01f)).coerceIn(0f, 1.1f)
                val confidence = (avgContrast * 1.45f * 0.55f + fillCompactness * 0.45f).coerceIn(0.25f, 1f)
                if (confidence >= 0.34f) {
                    return DetectedDocumentQuad(
                        corners = candidate,
                        confidence = confidence,
                        areaRatio = area,
                        isDetected = true
                    )
                }
            }
        }

        // 5. Secondary Sobel gradient-projection fallback
        val rowEnergy = FloatArray(h)
        val colEnergy = FloatArray(w)
        var maxRowE = 0f
        var maxColE = 0f
        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val idx = row + x
                val gx = abs(lum[idx + 1] - lum[idx - 1]).toFloat()
                val gy = abs(lum[idx + w] - lum[idx - w]).toFloat()
                rowEnergy[y] += gy
                colEnergy[x] += gx
            }
            if (rowEnergy[y] > maxRowE) maxRowE = rowEnergy[y]
        }
        for (x in 2 until w - 2) {
            if (colEnergy[x] > maxColE) maxColE = colEnergy[x]
        }

        val rowAvg = rowEnergy.average().toFloat().coerceAtLeast(1f)
        val colAvg = colEnergy.average().toFloat().coerceAtLeast(1f)
        val rowPeakRatio = maxRowE / rowAvg
        val colPeakRatio = maxColE / colAvg

        if (rowPeakRatio >= 2.15f && colPeakRatio >= 2.15f) {
            val rowThr = rowAvg * 1.75f
            val colThr = colAvg * 1.75f
            val topY = (2 until h / 2).firstOrNull { rowEnergy[it] >= rowThr } ?: return fallbackQuad()
            val botY = (h - 3 downTo h / 2).firstOrNull { rowEnergy[it] >= rowThr } ?: return fallbackQuad()
            val leftX = (2 until w / 2).firstOrNull { colEnergy[it] >= colThr } ?: return fallbackQuad()
            val rightX = (w - 3 downTo w / 2).firstOrNull { colEnergy[it] >= colThr } ?: return fallbackQuad()

            val gradQuad = listOf(
                NormalizedPoint(leftX.toFloat() / (w - 1), topY.toFloat() / (h - 1)),
                NormalizedPoint(rightX.toFloat() / (w - 1), topY.toFloat() / (h - 1)),
                NormalizedPoint(rightX.toFloat() / (w - 1), botY.toFloat() / (h - 1)),
                NormalizedPoint(leftX.toFloat() / (w - 1), botY.toFloat() / (h - 1))
            ).map { NormalizedPoint(it.x.coerceIn(0.015f, 0.985f), it.y.coerceIn(0.015f, 0.985f)) }

            val area = polygonArea(gradQuad)
            if (isValidConvexQuad(gradQuad, minArea = 0.16f, maxArea = 0.94f)) {
                val conf = ((min(rowPeakRatio, colPeakRatio) - 1.8f) / 3.0f).coerceIn(0.30f, 0.78f)
                return DetectedDocumentQuad(
                    corners = gradQuad,
                    confidence = conf,
                    areaRatio = area,
                    isDetected = true
                )
            }
        }

        return fallbackQuad()
    }

    /**
     * Rotates normalized [0..1] image coordinates by [rotationDegrees] clockwise so
     * CameraX sensor buffers map accurately onto upright display coordinates.
     */
    fun rotateNormalizedQuad(
        corners: List<NormalizedPoint>,
        rotationDegrees: Int
    ): List<NormalizedPoint> {
        val normRot = ((rotationDegrees % 360) + 360) % 360
        return corners.map { p ->
            when (normRot) {
                90 -> NormalizedPoint(1f - p.y, p.x)
                180 -> NormalizedPoint(1f - p.x, 1f - p.y)
                270 -> NormalizedPoint(p.y, 1f - p.x)
                else -> p
            }
        }
    }

    /**
     * Deterministically orders 4 corners clockwise starting from Top-Left: TL, TR, BR, BL.
     */
    fun orderCornersClockwise(points: List<NormalizedPoint>): List<NormalizedPoint> {
        if (points.size != 4) return defaultInsetCorners()
        val cx = points.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = points.sumOf { it.y.toDouble() }.toFloat() / 4f
        val sortedByAngle = points.sortedBy {
            kotlin.math.atan2((it.y - cy).toDouble(), (it.x - cx).toDouble())
        }
        val tlIndex = sortedByAngle.indices.minByOrNull { sortedByAngle[it].x + sortedByAngle[it].y } ?: 0
        return List(4) { i -> sortedByAngle[(tlIndex + i) % 4] }
    }

    /**
     * Maps normalized upright image coordinates [0..1] onto a view using
     * `PreviewView.ScaleType.FILL_CENTER`.
     */
    fun mapQuadToFillCenter(
        corners: List<NormalizedPoint>,
        imageAspectRatio: Float,
        viewWidth: Float,
        viewHeight: Float
    ): List<Offset> {
        if (viewWidth <= 0f || viewHeight <= 0f || imageAspectRatio <= 0f) {
            return corners.map { Offset(it.x * viewWidth, it.y * viewHeight) }
        }
        val viewAspect = viewWidth / viewHeight
        val scaledW: Float
        val scaledH: Float
        if (imageAspectRatio > viewAspect) {
            // Image is wider than view — crops left/right
            scaledH = viewHeight
            scaledW = viewHeight * imageAspectRatio
        } else {
            // Image is taller than view — crops top/bottom
            scaledW = viewWidth
            scaledH = viewWidth / imageAspectRatio
        }
        val offsetX = (viewWidth - scaledW) * 0.5f
        val offsetY = (viewHeight - scaledH) * 0.5f
        return corners.map { p ->
            Offset(offsetX + p.x * scaledW, offsetY + p.y * scaledH)
        }
    }

    fun isValidConvexQuad(
        corners: List<NormalizedPoint>,
        minArea: Float = 0.13f,
        maxArea: Float = 0.96f
    ): Boolean {
        if (corners.size != 4) return false
        val area = polygonArea(corners)
        if (area < minArea || area > maxArea) return false

        val topW = hypot(corners[1].x - corners[0].x, corners[1].y - corners[0].y)
        val botW = hypot(corners[2].x - corners[3].x, corners[2].y - corners[3].y)
        val leftH = hypot(corners[3].x - corners[0].x, corners[3].y - corners[0].y)
        val rightH = hypot(corners[2].x - corners[1].x, corners[2].y - corners[1].y)
        if (topW < 0.16f || botW < 0.16f || leftH < 0.16f || rightH < 0.16f) return false

        // Reject wildly degenerate twisted quads by checking consistent cross-product sign
        var pos = 0
        var neg = 0
        for (i in 0 until 4) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            val c = corners[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (cross > 0.0001f) pos++ else if (cross < -0.0001f) neg++
        }
        return pos == 4 || neg == 4
    }

    private fun polygonArea(pts: List<NormalizedPoint>): Float {
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) * 0.5f
    }

    private fun fallbackQuad(): DetectedDocumentQuad = DetectedDocumentQuad(
        corners = defaultInsetCorners(),
        confidence = 0f,
        areaRatio = 0f,
        isDetected = false
    )
}

/**
 * Snapshot emitted by [QuadStabilityTracker] after each live camera frame.
 */
data class QuadTrackingState(
    val corners: List<NormalizedPoint>?,
    val confidence: Float,
    val stabilityProgress: Float, // 0f..1f toward auto-capture lock
    val isLocked: Boolean
)

/**
 * Smooths raw frame-by-frame edge detections with exponential moving averaging (EMA)
 * and measures positional stability over time so auto-capture fires only when the
 * user holds the document steady.
 */
class QuadStabilityTracker(
    private val smoothingAlpha: Float = 0.28f,
    private val maxCornerDrift: Float = 0.032f,
    private val framesToLock: Int = 8,
    private val missToleranceFrames: Int = 4
) {
    private var smoothed: List<NormalizedPoint>? = null
    private var stableFrames: Int = 0
    private var missedFrames: Int = 0
    private var lastConfidence: Float = 0f

    fun update(detection: DetectedDocumentQuad): QuadTrackingState {
        if (!detection.isDetected || detection.confidence < 0.34f) {
            missedFrames++
            stableFrames = (stableFrames - 1).coerceAtLeast(0)
            if (missedFrames > missToleranceFrames) {
                smoothed = null
                lastConfidence = 0f
                return QuadTrackingState(
                    corners = null,
                    confidence = 0f,
                    stabilityProgress = 0f,
                    isLocked = false
                )
            }
            val progress = (stableFrames.toFloat() / framesToLock).coerceIn(0f, 1f)
            return QuadTrackingState(
                corners = smoothed,
                confidence = lastConfidence * 0.85f,
                stabilityProgress = progress,
                isLocked = false
            )
        }

        missedFrames = 0
        val prev = smoothed
        if (prev == null || prev.size != 4) {
            smoothed = detection.corners
            stableFrames = 1
            lastConfidence = detection.confidence
            return QuadTrackingState(
                corners = smoothed,
                confidence = detection.confidence,
                stabilityProgress = 1f / framesToLock,
                isLocked = false
            )
        }

        val maxDrift = prev.indices.maxOf { i ->
            hypot(detection.corners[i].x - prev[i].x, detection.corners[i].y - prev[i].y)
        }

        val next = prev.indices.map { i ->
            val a = if (maxDrift > 0.14f) 0.55f else smoothingAlpha
            NormalizedPoint(
                x = prev[i].x + (detection.corners[i].x - prev[i].x) * a,
                y = prev[i].y + (detection.corners[i].y - prev[i].y) * a
            )
        }
        smoothed = next
        lastConfidence = lastConfidence + (detection.confidence - lastConfidence) * 0.35f

        if (maxDrift <= maxCornerDrift) {
            stableFrames = (stableFrames + 1).coerceAtMost(framesToLock)
        } else {
            stableFrames = (stableFrames - 2).coerceAtLeast(1)
        }

        val progress = (stableFrames.toFloat() / framesToLock).coerceIn(0f, 1f)
        return QuadTrackingState(
            corners = next,
            confidence = lastConfidence,
            stabilityProgress = progress,
            isLocked = stableFrames >= framesToLock
        )
    }

    fun reset() {
        smoothed = null
        stableFrames = 0
        missedFrames = 0
        lastConfidence = 0f
    }
}
