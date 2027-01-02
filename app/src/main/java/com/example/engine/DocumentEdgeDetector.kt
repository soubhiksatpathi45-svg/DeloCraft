package com.example.engine

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import com.example.domain.model.NormalizedPoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import java.util.Arrays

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
 * High-accuracy, allocation-light, 100% offline document boundary detector engineered for
 * both live CameraX Y-plane frames (<12ms) and high-detail still/imported photos (<35ms).
 *
 * Pipeline:
 * 1. 5×5 separable Gaussian smoothing to suppress paper grain, text texture, and ISO noise
 * 2. Multi-channel opponent color space (L, a, b) Sobel gradients for color-aware edges
 * 3. Multi-cue candidate generation:
 *    - Border-median adaptive color distance + morphological open/close + BFS largest components
 *    - Otsu-thresholded foreground components (for low-contrast light/dark desks)
 *    - Oriented gradient-filtered Hough lines over Canny/NMS ridges (for harsh shadows & tilt)
 * 4. Convex hull -> Visvalingam-Whyatt 4-quad & hull-edge fitting
 * 5. Sub-pixel normal-profile edge snapping with robust trimmed least-squares line refinement
 * 6. Unified multi-cue geometric + gradient-alignment + border-contrast scoring
 */
object DocumentEdgeDetector {

    private const val LIVE_MAX_SIDE = 160
    private const val STILL_MAX_SIDE = 448
    private const val MIN_DETECT_SCORE = 0.34f

    fun fullFrameCorners(): List<NormalizedPoint> = listOf(
        NormalizedPoint(0f, 0f),
        NormalizedPoint(1f, 0f),
        NormalizedPoint(1f, 1f),
        NormalizedPoint(0f, 1f)
    )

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

        val lum = FloatArray(dw * dh)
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
                lum[dstOff + x] = (yBytes[idx].toInt() and 0xFF).toFloat()
            }
        }

        val raw = detectFromChannels(lum, null, null, dw, dh, isLiveFrame = true)
        if (!raw.isDetected) return raw

        val rotated = rotateNormalizedQuad(raw.corners, rotationDegrees)
        return raw.copy(corners = orderCornersClockwise(rotated))
    }

    /**
     * Detects document bounds from an upright [Bitmap] using full color-opponent channels (L, a, b)
     * so cream/white paper on warm beige or wood desks still yields sharp, accurate corners.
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
            val total = dw * dh
            val pixels = IntArray(total)
            small.getPixels(pixels, 0, dw, 0, 0, dw, dh)
            val lum = FloatArray(total)
            val cha = FloatArray(total)
            val chb = FloatArray(total)
            for (i in 0 until total) {
                val c = pixels[i]
                val r = ((c shr 16) and 0xFF).toFloat()
                val g = ((c shr 8) and 0xFF).toFloat()
                val b = (c and 0xFF).toFloat()
                lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
                // Fast opponent color approximation centered around 128
                cha[i] = 128f + 0.5f * (r - g)
                chb[i] = 128f + 0.5f * (b - 0.5f * (r + g))
            }
            detectFromChannels(lum, cha, chb, dw, dh, isLiveFrame = false)
        } finally {
            if (small !== bitmap && !small.isRecycled) small.recycle()
        }
    }

    /** Internal luminance-only entry point preserved for tests and callers. */
    internal fun detectFromLuminanceGrid(
        rawLum: IntArray,
        w: Int,
        h: Int
    ): DetectedDocumentQuad {
        val lum = FloatArray(rawLum.size) { rawLum[it].toFloat() }
        return detectFromChannels(lum, null, null, w, h, isLiveFrame = false)
    }

    private fun detectFromChannels(
        rawLum: FloatArray,
        rawA: FloatArray?,
        rawB: FloatArray?,
        w: Int,
        h: Int,
        isLiveFrame: Boolean
    ): DetectedDocumentQuad {
        if (w < 20 || h < 20 || rawLum.size < w * h) return fallbackQuad()

        // 1. Separable 5×5 Gaussian smoothing suppresses paper text, ISO noise, and desk grain
        val lum = gaussianBlur5(rawLum, w, h)
        val cha = rawA?.let { gaussianBlur5(it, w, h) }
        val chb = rawB?.let { gaussianBlur5(it, w, h) }

        // 2. Multi-channel Sobel edge field + compact note-text ink cells for notebook protection
        val field = buildEdgeField(rawLum, lum, cha, chb, w, h, isLiveFrame = isLiveFrame)

        // Bail out immediately on completely flat solid images
        if (field.gradHighThreshold < 4f) return fallbackQuad()

        val candidates = ArrayList<Pair<List<NormalizedPoint>, Float>>(28)

        // 3a. Background-distance segmentation (robust against fingers/objects touching 1 side)
        val bg = estimateBorderBackground(field)
        val distMap = FloatArray(w * h)
        val strip = max(2, min(w, h) / 24)
        val borderDist = FloatArray((w + h) * strip * 2)
        var borderCount = 0
        var maxDist = 0f
        for (y in 0 until h) {
            val isBorderY = y < strip || y >= h - strip
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                val d = field.colorDistToRef(i, bg.l, bg.a, bg.b)
                distMap[i] = d
                if (d > maxDist) maxDist = d
                if ((isBorderY || x < strip || x >= w - strip) && borderCount < borderDist.size) {
                    borderDist[borderCount++] = d
                }
            }
        }
        val borderSpread = if (borderCount > 0) {
            Arrays.sort(borderDist, 0, borderCount)
            borderDist[(borderCount * 0.78f).toInt().coerceIn(0, borderCount - 1)]
        } else 0f
        val adaptiveThr = max(18f, borderSpread * 1.95f).coerceAtMost(72f)
        val otsuThr = computeOtsuThreshold(distMap, maxDist)

        addComponentCandidates(field, distMap, adaptiveThr, candidates)
        if (abs(otsuThr - adaptiveThr) >= 7f && otsuThr >= 14f) {
            addComponentCandidates(field, distMap, otsuThr, candidates)
        }

        // 3b. Center-seed relative segmentation (catches bright/cream sheets on messy/cluttered desks)
        if (!isLiveFrame || candidates.isEmpty()) {
            val centerThr = (adaptiveThr * 0.68f).coerceAtLeast(12f)
            addComponentCandidates(field, distMap, centerThr, candidates)

            // Also segment using similarity to the central 30% median color (page-centric cue, zero extra copy)
            val centerBg = estimateCenterForeground(field)
            var maxSim = 0f
            for (i in 0 until w * h) {
                val d = field.colorDistToRef(i, centerBg.l, centerBg.a, centerBg.b)
                if (d > maxSim) maxSim = d
                distMap[i] = d
            }
            if (maxSim >= 16f) {
                val simOtsu = computeOtsuThreshold(distMap, maxSim)
                val fgThr = max(14f, simOtsu * 0.90f).coerceAtMost(64f)
                addComponentCandidates(field, distMap, fgThr, candidates, belowThreshold = true)
            }
        }

        // 3c. Oriented Hough line candidates on Canny/NMS ridges (excels on shadows & steep tilt)
        val houghQuads = DocumentEdgeMath.findOrientedHoughQuads(field)
        for (q in houghQuads) {
            candidates.add(q to 0.70f)
        }

        // 3d. Text-seeded outward ray expansion (excels on ruled, spiral, & close-up notebook photos)
        if (field.inkCellCount >= 8) {
            findNotebookQuadFromText(field)?.let { nbQuad ->
                candidates.add(nbQuad to 0.84f)
            }
        }

        // 4. Score raw candidates, refine top contenders with sub-pixel edge snapping, and pick best
        var best: ScoredQuad? = null
        val scoredRaw = ArrayList<ScoredQuad>(candidates.size)
        for ((quad, coverage) in candidates) {
            val s = DocumentEdgeMath.scoreQuad(field, quad, coverage) ?: continue
            scoredRaw.add(s)
        }
        scoredRaw.sortByDescending { it.score }

        val topLimit = if (isLiveFrame) 4 else 10
        for (i in 0 until min(topLimit, scoredRaw.size)) {
            val raw = scoredRaw[i]
            if (best == null || raw.score > best.score) best = raw

            val refined = DocumentEdgeMath.refineQuadToEdges(
                field = field,
                initial = raw.corners,
                searchRadiusFraction = if (isLiveFrame) 0.055f else 0.072f
            ) ?: continue
            val refinedScore = DocumentEdgeMath.scoreQuad(field, refined, componentCoverage = 0.78f)
                ?: continue
            if (refinedScore.score > best.score) {
                best = refinedScore
            }
            // Second tight polish pass + third half-pixel micro-polish for crisp corners on stills
            if (!isLiveFrame) {
                val polished = DocumentEdgeMath.refineQuadToEdges(
                    field = field,
                    initial = refined,
                    searchRadiusFraction = 0.026f
                )
                if (polished != null) {
                    val polishScore = DocumentEdgeMath.scoreQuad(field, polished, componentCoverage = 0.80f)
                    if (polishScore != null && polishScore.score > best.score) {
                        best = polishScore
                    }
                    val microPolished = DocumentEdgeMath.refineQuadToEdges(
                        field = field,
                        initial = polished,
                        searchRadiusFraction = 0.013f,
                        sampleStepPx = 0.5f
                    )
                    val bestFine = if (microPolished != null) {
                        val microScore = DocumentEdgeMath.scoreQuad(field, microPolished, componentCoverage = 0.81f)
                        if (microScore != null && microScore.score > best.score) {
                            best = microScore
                        }
                        if (microScore != null && (polishScore == null || microScore.score >= polishScore.score)) {
                            microPolished
                        } else {
                            polished
                        }
                    } else {
                        polished
                    }
                    // Test frame-bleed-snapped variant so pages extending off 1-2 viewport edges
                    // never clip margin text or printed headers inward.
                    DocumentEdgeMath.snapFrameBleedSides(field, bestFine)?.let { snapped ->
                        val snappedScore = DocumentEdgeMath.scoreQuad(field, snapped, componentCoverage = 0.82f)
                        if (snappedScore != null && snappedScore.score > best.score) {
                            best = snappedScore
                        }
                    }
                }
            }
            DocumentEdgeMath.snapFrameBleedSides(field, refined)?.let { snapped ->
                val snappedScore = DocumentEdgeMath.scoreQuad(field, snapped, componentCoverage = 0.80f)
                if (snappedScore != null && snappedScore.score > (best?.score ?: Float.NEGATIVE_INFINITY)) {
                    best = snappedScore
                }
            }
        }

        // 5. Strict validation — return full frame with isDetected=false if no confident page exists
        val winner = best ?: return fallbackQuad()
        if (!winner.score.isFinite() || winner.score < MIN_DETECT_SCORE || winner.minSideSupport < 0.08f) {
            return fallbackQuad()
        }

        // Flush any genuinely frame-bleeding side of the winning quad straight to 0f / 1f
        // so margin text right along the image border is never trimmed by a 4-7px clamp sliver.
        val finalCorners = DocumentEdgeMath.snapFrameBleedSides(field, winner.corners) ?: winner.corners

        return DetectedDocumentQuad(
            corners = orderCornersClockwise(finalCorners),
            confidence = winner.score.coerceIn(0f, 1f),
            areaRatio = DocumentEdgeMath.polygonArea(finalCorners),
            isDetected = true
        )
    }

    private fun addComponentCandidates(
        field: EdgeField,
        distMap: FloatArray,
        threshold: Float,
        out: MutableList<Pair<List<NormalizedPoint>, Float>>,
        belowThreshold: Boolean = false
    ) {
        val w = field.w
        val h = field.h
        val total = w * h
        val rawMask = BooleanArray(total)
        var fgCount = 0
        if (belowThreshold) {
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val i = row + x
                    if (distMap[i] <= threshold) {
                        rawMask[i] = true
                        fgCount++
                    }
                }
            }
        } else {
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val i = row + x
                    if (distMap[i] >= threshold) {
                        rawMask[i] = true
                        fgCount++
                    }
                }
            }
        }
        val fgFrac = fgCount.toFloat() / total
        if (fgFrac < 0.08f || fgFrac > 0.94f) return

        // Morphological open (3x3 erode then dilate) breaks thin bridges like fingers/pens touching the page
        val mask = morphOpen3(rawMask, w, h)

        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val components = ArrayList<Pair<Int, List<NormalizedPoint>>>(4)

        val minCompArea = (total * 0.075f).toInt().coerceAtLeast(36)
        val wDenom = (w - 1).coerceAtLeast(1).toFloat()
        val hDenom = (h - 1).coerceAtLeast(1).toFloat()

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val start = row + x
                if (!mask[start] || visited[start]) continue

                var qHead = 0
                var qTail = 0
                queue[qTail++] = start
                visited[start] = true
                val boundary = ArrayList<NormalizedPoint>(256)

                while (qHead < qTail) {
                    val idx = queue[qHead++]
                    val cx = idx % w
                    val cy = idx / w
                    var isBoundary = false

                    // 4-connected BFS expansion
                    if (cx > 0) {
                        val n = idx - 1
                        if (mask[n]) {
                            if (!visited[n]) {
                                visited[n] = true
                                queue[qTail++] = n
                            }
                        } else isBoundary = true
                    } else isBoundary = true

                    if (cx + 1 < w) {
                        val n = idx + 1
                        if (mask[n]) {
                            if (!visited[n]) {
                                visited[n] = true
                                queue[qTail++] = n
                            }
                        } else isBoundary = true
                    } else isBoundary = true

                    if (cy > 0) {
                        val n = idx - w
                        if (mask[n]) {
                            if (!visited[n]) {
                                visited[n] = true
                                queue[qTail++] = n
                            }
                        } else isBoundary = true
                    } else isBoundary = true

                    if (cy + 1 < h) {
                        val n = idx + w
                        if (mask[n]) {
                            if (!visited[n]) {
                                visited[n] = true
                                queue[qTail++] = n
                            }
                        } else isBoundary = true
                    } else isBoundary = true

                    if (isBoundary) {
                        boundary.add(NormalizedPoint(cx / wDenom, cy / hDenom))
                    }
                }

                if (qTail >= minCompArea && boundary.size >= 12) {
                    components.add(qTail to boundary)
                }
            }
        }

        if (components.isEmpty()) return
        components.sortByDescending { it.first }
        for (idx in 0 until min(3, components.size)) {
            val (compPixels, boundary) = components[idx]
            val hull = DocumentEdgeMath.convexHull(boundary)
            val areaQuad = DocumentEdgeMath.simplifyHullToQuad(hull)
            val hullArea = if (areaQuad != null) DocumentEdgeMath.polygonArea(areaQuad) else 0f
            val coverage = if (hullArea > 0.01f) {
                (compPixels.toFloat() / total) / hullArea
            } else 0f

            if (areaQuad != null && coverage >= 0.48f) {
                out.add(areaQuad to coverage.coerceIn(0f, 1f))
            }
            val fitQuad = DocumentEdgeMath.simplifyHullByEdgeFitting(hull)
            if (fitQuad != null && coverage >= 0.48f) {
                out.add(fitQuad to coverage.coerceIn(0f, 1f))
            }
        }
    }

    private data class BgColor(val l: Float, val a: Float, val b: Float)

    private fun estimateBorderBackground(field: EdgeField): BgColor {
        val w = field.w
        val h = field.h
        val strip = max(2, min(w, h) / 24)
        val cap = (w + h) * strip * 2
        val ls = FloatArray(cap)
        val hasColor = field.cha != null && field.chb != null
        val as_ = if (hasColor) FloatArray(cap) else null
        val bs_ = if (hasColor) FloatArray(cap) else null
        var count = 0

        for (y in 0 until h) {
            val isY = y < strip || y >= h - strip
            val row = y * w
            for (x in 0 until w) {
                if ((isY || x < strip || x >= w - strip) && count < cap) {
                    val i = row + x
                    ls[count] = field.lum[i]
                    if (as_ != null && bs_ != null) {
                        as_[count] = field.cha!![i]
                        bs_[count] = field.chb!![i]
                    }
                    count++
                }
            }
        }
        if (count == 0) return BgColor(128f, 128f, 128f)
        Arrays.sort(ls, 0, count)
        val mid = count / 2
        val ma = if (as_ != null) { Arrays.sort(as_, 0, count); as_[mid] } else 128f
        val mb = if (bs_ != null) { Arrays.sort(bs_, 0, count); bs_[mid] } else 128f
        return BgColor(ls[mid], ma, mb)
    }

    /** Estimates the dominant color of the central 30% patch (where the document usually sits). */
    private fun estimateCenterForeground(field: EdgeField): BgColor {
        val w = field.w
        val h = field.h
        val x0 = (w * 0.35f).toInt().coerceIn(0, w - 1)
        val x1 = (w * 0.65f).toInt().coerceIn(x0 + 1, w)
        val y0 = (h * 0.35f).toInt().coerceIn(0, h - 1)
        val y1 = (h * 0.65f).toInt().coerceIn(y0 + 1, h)
        val step = max(1, min(x1 - x0, y1 - y0) / 14)
        val cap = ((x1 - x0) / step + 2) * ((y1 - y0) / step + 2)
        val ls = FloatArray(cap)
        val hasColor = field.cha != null && field.chb != null
        val as_ = if (hasColor) FloatArray(cap) else null
        val bs_ = if (hasColor) FloatArray(cap) else null
        var count = 0
        for (y in y0 until y1 step step) {
            val row = y * w
            for (x in x0 until x1 step step) {
                if (count >= cap) break
                val i = row + x
                ls[count] = field.lum[i]
                if (as_ != null && bs_ != null) {
                    as_[count] = field.cha!![i]
                    bs_[count] = field.chb!![i]
                }
                count++
            }
        }
        if (count == 0) return BgColor(128f, 128f, 128f)
        Arrays.sort(ls, 0, count)
        val mid = count / 2
        val ma = if (as_ != null) { Arrays.sort(as_, 0, count); as_[mid] } else 128f
        val mb = if (bs_ != null) { Arrays.sort(bs_, 0, count); bs_[mid] } else 128f
        return BgColor(ls[mid], ma, mb)
    }

    private fun buildEdgeField(
        rawLum: FloatArray,
        lum: FloatArray,
        cha: FloatArray?,
        chb: FloatArray?,
        w: Int,
        h: Int,
        isLiveFrame: Boolean
    ): EdgeField {
        val total = w * h
        val gx = FloatArray(total)
        val gy = FloatArray(total)
        val mag = FloatArray(total)
        val hist = IntArray(256)

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                var lx = -lum[i - w - 1] + lum[i - w + 1] - 2f * lum[i - 1] + 2f * lum[i + 1] - lum[i + w - 1] + lum[i + w + 1]
                var ly = -lum[i - w - 1] - 2f * lum[i - w] - lum[i - w + 1] + lum[i + w - 1] + 2f * lum[i + w] + lum[i + w + 1]
                lx *= 0.25f
                ly *= 0.25f
                var m = hypot(lx, ly)
                var bestGx = lx
                var bestGy = ly

                // Boost edge gradient if chromatic difference exceeds luminance difference (e.g. beige vs white)
                if (cha != null && chb != null) {
                    val ax = (-cha[i - w - 1] + cha[i - w + 1] - 2f * cha[i - 1] + 2f * cha[i + 1] - cha[i + w - 1] + cha[i + w + 1]) * 0.29f
                    val ay = (-cha[i - w - 1] - 2f * cha[i - w] - cha[i - w + 1] + cha[i + w - 1] + 2f * cha[i + w] + cha[i + w + 1]) * 0.29f
                    val am = hypot(ax, ay)
                    if (am > m) {
                        m = am
                        bestGx = ax
                        bestGy = ay
                    }

                    val bx = (-chb[i - w - 1] + chb[i - w + 1] - 2f * chb[i - 1] + 2f * chb[i + 1] - chb[i + w - 1] + chb[i + w + 1]) * 0.29f
                    val by = (-chb[i - w - 1] - 2f * chb[i - w] - chb[i - w + 1] + chb[i + w - 1] + 2f * chb[i + w] + chb[i + w + 1]) * 0.29f
                    val bm = hypot(bx, by)
                    if (bm > m) {
                        m = bm
                        bestGx = bx
                        bestGy = by
                    }
                }

                gx[i] = bestGx
                gy[i] = bestGy
                mag[i] = m
                hist[m.toInt().coerceIn(0, 255)]++
            }
        }

        // Compute adaptive 88th & 72nd percentiles (ignoring near-zero flat background)
        var nonZero = 0
        for (v in 2 until 256) nonZero += hist[v]
        var highThr = 24f
        var medThr = 12f
        if (nonZero > 0) {
            val p88 = (nonZero * 0.88f).toInt()
            val p72 = (nonZero * 0.72f).toInt()
            var acc = 0
            var foundMed = false
            for (v in 2 until 256) {
                acc += hist[v]
                if (!foundMed && acc >= p72) {
                    medThr = v.toFloat()
                    foundMed = true
                }
                if (acc >= p88) {
                    highThr = v.toFloat()
                    break
                }
            }
        }

        // Compact 24x24 grid of note/text ink cells (dark pen/print strokes sitting BETWEEN bright paper)
        // Skip on live camera preview frames to preserve ~5ms real-time latency.
        var activeCells = 0
        val inkX: FloatArray
        val inkY: FloatArray
        if (!isLiveFrame) {
            // Estimate bright interior luminance so shaded textbook margins still register ink strokes
            val sampleStep = max(2, min(w, h) / 28)
            val lSamples = FloatArray(((w / sampleStep) + 2) * ((h / sampleStep) + 2))
            var lCount = 0
            for (y in h / 8 until h - h / 8 step sampleStep) {
                val row = y * w
                for (x in w / 8 until w - w / 8 step sampleStep) {
                    if (lCount < lSamples.size) lSamples[lCount++] = lum[row + x]
                }
            }
            val paperFloor = if (lCount > 0) {
                Arrays.sort(lSamples, 0, lCount)
                val p70 = lSamples[(lCount * 0.70f).toInt().coerceIn(0, lCount - 1)]
                (p70 - 28f).coerceIn(95f, 135f)
            } else 135f

            val grid = 24
            val cellCount = grid * grid
            val cellHits = IntArray(cellCount)
            val cellSamples = IntArray(cellCount)
            val r = max(4, min(w, h) / 48)
            val xPad = max(r + 1, (w * 0.015f).toInt())
            val yPad = max(r + 1, (h * 0.015f).toInt())
            for (y in yPad until h - yPad) {
                val gyCell = (y * grid) / h
                val row = y * w
                val rowUp = (y - r) * w
                val rowDn = (y + r) * w
                for (x in xPad until w - xPad) {
                    val i = row + x
                    val gxCell = (x * grid) / w
                    val cIdx = gyCell * grid + gxCell
                    cellSamples[cIdx]++
                    val lL = lum[i - r]
                    val lR = lum[i + r]
                    val lU = lum[rowUp + x]
                    val lD = lum[rowDn + x]
                    // Require paper brightness on BOTH opposite sides so page-to-desk edges never count as text
                    val paperHoriz = lL >= paperFloor && lR >= paperFloor
                    val paperVert = lU >= paperFloor && lD >= paperFloor
                    if (paperHoriz || paperVert) {
                        val ref = if (paperHoriz) (lL + lR) * 0.5f else (lU + lD) * 0.5f
                        if (ref - rawLum[i] >= 28f) {
                            cellHits[cIdx]++
                        }
                    }
                }
            }
            val tmpX = FloatArray(cellCount)
            val tmpY = FloatArray(cellCount)
            for (cy in 0 until grid) {
                for (cx in 0 until grid) {
                    val idx = cy * grid + cx
                    val samples = cellSamples[idx]
                    val hits = cellHits[idx]
                    // Require real stroke density while ignoring solid black blocks/shadows
                    if (samples >= 4 && hits >= 3 && hits <= (samples * 0.60f).toInt()) {
                        tmpX[activeCells] = (cx + 0.5f) / grid
                        tmpY[activeCells] = (cy + 0.5f) / grid
                        activeCells++
                    }
                }
            }
            inkX = if (activeCells > 0) tmpX.copyOf(activeCells) else EdgeField.EMPTY_FLOATS
            inkY = if (activeCells > 0) tmpY.copyOf(activeCells) else EdgeField.EMPTY_FLOATS
        } else {
            inkX = EdgeField.EMPTY_FLOATS
            inkY = EdgeField.EMPTY_FLOATS
        }

        return EdgeField(
            w = w,
            h = h,
            lum = lum,
            cha = cha,
            chb = chb,
            gx = gx,
            gy = gy,
            mag = mag,
            gradHighThreshold = highThr,
            gradMedThreshold = max(medThr, 6f),
            inkCellX = inkX,
            inkCellY = inkY,
            inkCellCount = activeCells
        )
    }

    /**
     * Notebook-specific candidate builder: starts from the clean paper interior around detected
     * handwritten/printed text, then casts 10 rays outward on each side until hitting a sustained
     * paper -> non-paper transition (skipping thin ruled lines, red margin lines, and ink strokes).
     */
    private fun findNotebookQuadFromText(field: EdgeField): List<NormalizedPoint>? {
        val n = field.inkCellCount
        if (n < 8) return null
        val xs = field.inkCellX.copyOf(n)
        val ys = field.inkCellY.copyOf(n)
        Arrays.sort(xs)
        Arrays.sort(ys)
        // Use robust 5th..95th percentile box to ignore any 1 stray mark on the desk
        val loIdx = (n * 0.05f).toInt().coerceIn(0, n - 1)
        val hiIdx = (n * 0.95f).toInt().coerceIn(loIdx, n - 1)
        val tx0 = xs[loIdx]
        val tx1 = xs[hiIdx]
        val ty0 = ys[loIdx]
        val ty1 = ys[hiIdx]
        if (tx1 - tx0 < 0.16f || ty1 - ty0 < 0.16f) return null

        // Estimate bright paper color inside the note region (75th percentile ignores dark ink strokes!)
        val w = field.w
        val h = field.h
        val sampleCap = 121
        val pl = FloatArray(sampleCap)
        val hasColor = field.cha != null && field.chb != null
        val pa = if (hasColor) FloatArray(sampleCap) else null
        val pb = if (hasColor) FloatArray(sampleCap) else null
        var sCount = 0
        for (ry in 0..10) {
            val fy = ty0 + (ty1 - ty0) * (ry / 10f)
            val py = (fy * (h - 1)).toInt().coerceIn(0, h - 1)
            for (rx in 0..10) {
                val fx = tx0 + (tx1 - tx0) * (rx / 10f)
                val px = (fx * (w - 1)).toInt().coerceIn(0, w - 1)
                val idx = py * w + px
                pl[sCount] = field.lum[idx]
                if (pa != null && pb != null) {
                    pa[sCount] = field.cha!![idx]
                    pb[sCount] = field.chb!![idx]
                }
                sCount++
            }
        }
        val plSorted = pl.copyOf(sCount)
        Arrays.sort(plSorted)
        val lumFloor = plSorted[(sCount * 0.65f).toInt().coerceIn(0, sCount - 1)]
        val paperL = plSorted[(sCount * 0.80f).toInt().coerceIn(0, sCount - 1)]
        if (paperL < 105f) return null

        var paperA = 128f
        var paperB = 128f
        if (pa != null && pb != null) {
            val paBright = FloatArray(sCount)
            val pbBright = FloatArray(sCount)
            var bCount = 0
            for (i in 0 until sCount) {
                if (pl[i] >= lumFloor) {
                    paBright[bCount] = pa[i]
                    pbBright[bCount] = pb[i]
                    bCount++
                }
            }
            if (bCount > 0) {
                Arrays.sort(paBright, 0, bCount)
                Arrays.sort(pbBright, 0, bCount)
                paperA = paBright[bCount / 2]
                paperB = pbBright[bCount / 2]
            }
        }

        val paperRange = (plSorted[(sCount * 0.88f).toInt().coerceIn(0, sCount - 1)] -
            plSorted[(sCount * 0.45f).toInt().coerceIn(0, sCount - 1)]).coerceAtLeast(0f)
        val bgDistThr = max(24f, paperRange * 0.60f).coerceAtMost(40f)
        val needRun = max(3, min(w, h) / 72)

        fun scanRay(startX: Int, startY: Int, dx: Int, dy: Int): Float {
            var x = startX
            var y = startY
            var run = 0
            var lastPaperX = x
            var lastPaperY = y
            while (x in 1 until w - 1 && y in 1 until h - 1) {
                val d = field.colorDistToRef(y * w + x, paperL, paperA, paperB)
                if (d >= bgDistThr) {
                    run++
                    if (run >= needRun) {
                        return if (dx != 0) lastPaperX.toFloat() / (w - 1) else lastPaperY.toFloat() / (h - 1)
                    }
                } else {
                    run = 0
                    lastPaperX = x
                    lastPaperY = y
                }
                x += dx
                y += dy
            }
            return if (dx < 0 || dy < 0) 0.01f else 0.99f
        }

        val rays = 10
        val leftHits = FloatArray(rays)
        val rightHits = FloatArray(rays)
        val topHits = FloatArray(rays)
        val botHits = FloatArray(rays)
        val startLeft = (tx0 * (w - 1)).toInt().coerceIn(2, w - 3)
        val startRight = (tx1 * (w - 1)).toInt().coerceIn(2, w - 3)
        val startTop = (ty0 * (h - 1)).toInt().coerceIn(2, h - 3)
        val startBot = (ty1 * (h - 1)).toInt().coerceIn(2, h - 3)

        for (k in 0 until rays) {
            val fy = ty0 + (ty1 - ty0) * ((k + 0.5f) / rays)
            val py = (fy * (h - 1)).toInt().coerceIn(2, h - 3)
            leftHits[k] = scanRay(startLeft, py, -1, 0)
            rightHits[k] = scanRay(startRight, py, 1, 0)

            val fx = tx0 + (tx1 - tx0) * ((k + 0.5f) / rays)
            val px = (fx * (w - 1)).toInt().coerceIn(2, w - 3)
            topHits[k] = scanRay(px, startTop, 0, -1)
            botHits[k] = scanRay(px, startBot, 0, 1)
        }
        Arrays.sort(leftHits)
        Arrays.sort(rightHits)
        Arrays.sort(topHits)
        Arrays.sort(botHits)
        val lx = leftHits[rays / 2].coerceIn(0.005f, 0.99f)
        val rx = rightHits[rays / 2].coerceIn(0.01f, 0.995f)
        val ty = topHits[rays / 2].coerceIn(0.005f, 0.99f)
        val by = botHits[rays / 2].coerceIn(0.01f, 0.995f)
        if (rx - lx < 0.20f || by - ty < 0.20f) return null

        val quad = listOf(
            NormalizedPoint(lx, ty),
            NormalizedPoint(rx, ty),
            NormalizedPoint(rx, by),
            NormalizedPoint(lx, by)
        )
        return if (DocumentEdgeMath.isGeometricallyPlausibleQuad(quad)) quad else null
    }

    /** Separable 5×5 integer-weighted Gaussian blur `[1, 4, 6, 4, 1] / 16`. */
    private fun gaussianBlur5(src: FloatArray, w: Int, h: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val dst = FloatArray(w * h)
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val x0 = max(0, x - 2)
                val x1 = max(0, x - 1)
                val x3 = min(w - 1, x + 1)
                val x4 = min(w - 1, x + 2)
                tmp[row + x] = (
                    src[row + x0] +
                        4f * src[row + x1] +
                        6f * src[row + x] +
                        4f * src[row + x3] +
                        src[row + x4]
                    ) / 16f
            }
        }
        // Vertical pass
        for (y in 0 until h) {
            val r0 = max(0, y - 2) * w
            val r1 = max(0, y - 1) * w
            val r2 = y * w
            val r3 = min(h - 1, y + 1) * w
            val r4 = min(h - 1, y + 2) * w
            for (x in 0 until w) {
                dst[r2 + x] = (
                    tmp[r0 + x] +
                        4f * tmp[r1 + x] +
                        6f * tmp[r2 + x] +
                        4f * tmp[r3 + x] +
                        tmp[r4 + x]
                    ) / 16f
            }
        }
        return dst
    }

    /** Fast 3×3 morphological opening (erode -> dilate) to sever thin bridges & specks. */
    private fun morphOpen3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val eroded = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (src[i] && src[i - 1] && src[i + 1] && src[i - w] && src[i + w] &&
                    src[i - w - 1] && src[i - w + 1] && src[i + w - 1] && src[i + w + 1]
                ) {
                    eroded[i] = true
                }
            }
        }
        val opened = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!eroded[i]) continue
                opened[i] = true
                opened[i - 1] = true
                opened[i + 1] = true
                opened[i - w] = true
                opened[i + w] = true
                opened[i - w - 1] = true
                opened[i - w + 1] = true
                opened[i + w - 1] = true
                opened[i + w + 1] = true
            }
        }
        return opened
    }

    private fun computeOtsuThreshold(values: FloatArray, maxVal: Float): Float {
        if (maxVal <= 1f) return 24f
        val bins = 128
        val hist = IntArray(bins)
        val scale = (bins - 1) / maxVal
        for (v in values) {
            hist[(v * scale).toInt().coerceIn(0, bins - 1)]++
        }
        val total = values.size.toDouble()
        var sumAll = 0.0
        for (i in 0 until bins) sumAll += i * hist[i].toDouble()

        var sumB = 0.0
        var wB = 0.0
        var bestVar = -1.0
        var bestBin = 0
        for (i in 0 until bins) {
            wB += hist[i]
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val diff = mB - mF
            val between = wB * wF * diff * diff
            if (between > bestVar) {
                bestVar = between
                bestBin = i
            }
        }
        return bestBin / scale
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
        if (points.size != 4) return fullFrameCorners()
        val cx = points.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = points.sumOf { it.y.toDouble() }.toFloat() / 4f
        val sortedByAngle = points.sortedBy {
            atan2((it.y - cy).toDouble(), (it.x - cx).toDouble())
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
            scaledH = viewHeight
            scaledW = viewHeight * imageAspectRatio
        } else {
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
        minArea: Float = 0.09f,
        maxArea: Float = 0.96f
    ): Boolean {
        if (corners.size != 4) return false
        val area = DocumentEdgeMath.polygonArea(corners)
        if (area < minArea || area > maxArea) return false

        val topW = hypot(corners[1].x - corners[0].x, corners[1].y - corners[0].y)
        val botW = hypot(corners[2].x - corners[3].x, corners[2].y - corners[3].y)
        val leftH = hypot(corners[3].x - corners[0].x, corners[3].y - corners[0].y)
        val rightH = hypot(corners[2].x - corners[1].x, corners[2].y - corners[1].y)
        if (topW < 0.14f || botW < 0.14f || leftH < 0.14f || rightH < 0.14f) return false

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

    private fun fallbackQuad(): DetectedDocumentQuad = DetectedDocumentQuad(
        corners = fullFrameCorners(),
        confidence = 0f,
        areaRatio = 1f,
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
