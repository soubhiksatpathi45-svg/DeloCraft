package com.example.engine

import com.example.domain.model.NormalizedPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Internal precomputed gradient & multi-channel luminance/chroma representation
 * used across candidate generation, edge snapping, and unified quad scoring.
 */
internal class EdgeField(
    val w: Int,
    val h: Int,
    val lum: FloatArray,
    val cha: FloatArray?, // red-green opponent channel (0..255 centered near 128)
    val chb: FloatArray?, // blue-yellow opponent channel
    val gx: FloatArray,
    val gy: FloatArray,
    val mag: FloatArray,
    val gradHighThreshold: Float,
    val gradMedThreshold: Float,
    val inkCellX: FloatArray = EMPTY_FLOATS,
    val inkCellY: FloatArray = EMPTY_FLOATS,
    val inkCellCount: Int = 0
) {
    companion object {
        val EMPTY_FLOATS = FloatArray(0)
    }
    fun colorDist(i0: Int, i1: Int): Float {
        val dl = lum[i0] - lum[i1]
        if (cha == null || chb == null) return abs(dl)
        val da = cha[i0] - cha[i1]
        val db = chb[i0] - chb[i1]
        return sqrt(dl * dl + 1.35f * (da * da + db * db))
    }

    fun colorDistToRef(idx: Int, refL: Float, refA: Float, refB: Float): Float {
        val dl = lum[idx] - refL
        if (cha == null || chb == null) return abs(dl)
        val da = cha[idx] - refA
        val db = chb[idx] - refB
        return sqrt(dl * dl + 1.35f * (da * da + db * db))
    }

    /** Bilinearly sampled gradient vector at fractional pixel coordinates. */
    fun sampleGrad(px: Float, py: Float, out: FloatArray) {
        val x = px.coerceIn(1f, (w - 2).toFloat())
        val y = py.coerceIn(1f, (h - 2).toFloat())
        val x0 = x.toInt()
        val y0 = y.toInt()
        val fx = x - x0
        val fy = y - y0
        val i00 = y0 * w + x0
        val i10 = i00 + 1
        val i01 = i00 + w
        val i11 = i01 + 1
        val w00 = (1f - fx) * (1f - fy)
        val w10 = fx * (1f - fy)
        val w01 = (1f - fx) * fy
        val w11 = fx * fy
        out[0] = gx[i00] * w00 + gx[i10] * w10 + gx[i01] * w01 + gx[i11] * w11
        out[1] = gy[i00] * w00 + gy[i10] * w10 + gy[i01] * w01 + gy[i11] * w11
    }

    fun sampleLum(px: Float, py: Float): Float {
        val x = px.coerceIn(0f, (w - 1).toFloat())
        val y = py.coerceIn(0f, (h - 1).toFloat())
        val x0 = min(x.toInt(), w - 2)
        val y0 = min(y.toInt(), h - 2)
        val fx = x - x0
        val fy = y - y0
        val i = y0 * w + x0
        return (lum[i] * (1f - fx) + lum[i + 1] * fx) * (1f - fy) +
            (lum[i + w] * (1f - fx) + lum[i + w + 1] * fx) * fy
    }

    fun sampleChannel(arr: FloatArray, px: Float, py: Float): Float {
        val x = px.coerceIn(0f, (w - 1).toFloat())
        val y = py.coerceIn(0f, (h - 1).toFloat())
        val x0 = min(x.toInt(), w - 2)
        val y0 = min(y.toInt(), h - 2)
        val fx = x - x0
        val fy = y - y0
        val i = y0 * w + x0
        return (arr[i] * (1f - fx) + arr[i + 1] * fx) * (1f - fy) +
            (arr[i + w] * (1f - fx) + arr[i + w + 1] * fx) * fy
    }

    fun sampleColorDist(x0: Float, y0: Float, x1: Float, y1: Float): Float {
        val dl = sampleLum(x0, y0) - sampleLum(x1, y1)
        if (cha == null || chb == null) return abs(dl)
        val da = sampleChannel(cha, x0, y0) - sampleChannel(cha, x1, y1)
        val db = sampleChannel(chb, x0, y0) - sampleChannel(chb, x1, y1)
        return sqrt(dl * dl + 1.35f * (da * da + db * db))
    }
}

/** Normal-form line `x*cosT + y*sinT = rho`. */
internal data class PolarLine(
    val thetaRad: Float,
    val rho: Float,
    val score: Float
)

internal data class ScoredQuad(
    val corners: List<NormalizedPoint>,
    val score: Float,
    val areaRatio: Float,
    val minSideSupport: Float
)

/**
 * Pure geometric and CV math utilities for ultra-accurate offline document quad extraction:
 * - Andrew's monotone-chain convex hull
 * - Visvalingam-Whyatt area-preserving reduction to 4 vertices (immune to rounded corners)
 * - Oriented Hough line extraction with gradient-angle consistency filtering
 * - Sub-pixel normal-profile edge snapping with robust trimmed least-squares line fitting
 * - Unified multi-cue quad scoring (edge alignment + side color contrast + geometry)
 */
internal object DocumentEdgeMath {

    fun convexHull(points: List<NormalizedPoint>): List<NormalizedPoint> {
        if (points.size <= 3) return points
        val sorted = points.sortedWith(compareBy({ it.x }, { it.y }))
        val lower = ArrayList<NormalizedPoint>(sorted.size / 2 + 2)
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = ArrayList<NormalizedPoint>(sorted.size / 2 + 2)
        for (i in sorted.indices.reversed()) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        lower.addAll(upper)
        return lower
    }

    /**
     * Simplifies a convex hull down to exactly 4 corner points by iteratively removing
     * the vertex that contributes the least triangle area. Outperforms Douglas-Peucker on
     * slightly rounded paper corners and small finger notches.
     */
    fun simplifyHullToQuad(hull: List<NormalizedPoint>): List<NormalizedPoint>? {
        if (hull.size < 4) return null
        val poly = ArrayList(hull)
        while (poly.size > 4) {
            var minArea = Float.MAX_VALUE
            var dropIdx = 0
            val n = poly.size
            for (i in 0 until n) {
                val prev = poly[(i - 1 + n) % n]
                val curr = poly[i]
                val next = poly[(i + 1) % n]
                val triArea = abs(cross(prev, curr, next)) * 0.5f
                if (triArea < minArea) {
                    minArea = triArea
                    dropIdx = i
                }
            }
            poly.removeAt(dropIdx)
        }
        return DocumentEdgeDetector.orderCornersClockwise(poly)
    }

    /**
     * Also computes an alternate 4-vertex quad by fitting lines to the 4 longest edges
     * of the simplified hull (or 4 strongest angular segments), capturing crisp corners
     * even when physical paper corners are bent or clipped.
     */
    fun simplifyHullByEdgeFitting(hull: List<NormalizedPoint>): List<NormalizedPoint>? {
        if (hull.size < 4) return null
        val n = hull.size
        // Measure length and direction of every hull segment
        data class Seg(val a: NormalizedPoint, val b: NormalizedPoint, val len: Float, val nx: Float, val ny: Float, val rho: Float)
        val segs = ArrayList<Seg>(n)
        for (i in 0 until n) {
            val a = hull[i]
            val b = hull[(i + 1) % n]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy)
            if (len < 0.005f) continue
            val nx = -dy / len
            val ny = dx / len
            val rho = a.x * nx + a.y * ny
            segs.add(Seg(a, b, len, nx, ny, rho))
        }
        if (segs.size < 4) return null

        // Pick 4 dominant non-collinear segments by greedy length + angular separation
        val sorted = segs.sortedByDescending { it.len }
        val chosen = ArrayList<Seg>(4)
        for (s in sorted) {
            val tooClose = chosen.any { c ->
                val dot = abs(s.nx * c.nx + s.ny * c.ny)
                val dist = abs((s.a.x + s.b.x) * 0.5f * c.nx + (s.a.y + s.b.y) * 0.5f * c.ny - c.rho)
                dot > 0.94f && dist < 0.08f
            }
            if (!tooClose) {
                chosen.add(s)
                if (chosen.size == 4) break
            }
        }
        if (chosen.size < 4) return null
        val lines = chosen.map { PolarLine(atan2(it.ny, it.nx), it.rho, it.len) }
        return quadFromFourLines(lines)
    }

    /**
     * Snaps each side of a candidate quad onto the sharpest consistent image gradient edge
     * within a perpendicular search band, using robust trimmed least-squares line fitting.
     */
    fun refineQuadToEdges(
        field: EdgeField,
        initial: List<NormalizedPoint>,
        searchRadiusFraction: Float = 0.065f,
        sampleStepPx: Float = 1f
    ): List<NormalizedPoint>? {
        if (initial.size != 4) return null
        val w = field.w.toFloat()
        val h = field.h.toFloat()
        val minDim = min(w, h)
        val radiusPx = (minDim * searchRadiusFraction).coerceIn(3f, 24f)
        val maxStep = sampleStepPx.coerceIn(0.4f, 1.5f)
        val gradOut = FloatArray(2)

        val fittedLines = ArrayList<PolarLine>(4)
        for (s in 0 until 4) {
            val p0 = initial[s]
            val p1 = initial[(s + 1) % 4]
            val x0 = p0.x * (w - 1)
            val y0 = p0.y * (h - 1)
            val x1 = p1.x * (w - 1)
            val y1 = p1.y * (h - 1)
            val dx = x1 - x0
            val dy = y1 - y0
            val len = hypot(dx, dy)
            if (len < 12f) return null

            val tx = dx / len
            val ty = dy / len
            // Outward normal (for clockwise quad in y-down screen coords, outward is (ty, -tx))
            val nx = ty
            val ny = -tx

            val samples = 36
            val hitX = ArrayList<Float>(samples)
            val hitY = ArrayList<Float>(samples)
            val hitW = ArrayList<Float>(samples)

            // Determine dominant gradient polarity along the side first
            var posVote = 0f
            var negVote = 0f
            val peakOffsets = FloatArray(samples)
            val peakStrengths = FloatArray(samples)
            val peakSigns = FloatArray(samples)

            for (k in 0 until samples) {
                val t = 0.12f + 0.76f * (k.toFloat() / (samples - 1))
                val bx = x0 + dx * t
                val by = y0 + dy * t

                var bestOff = 0f
                var bestScore = 0f
                var bestSign = 0f
                var prevScore = 0f
                var bestPrev = 0f
                var bestNext = 0f
                var prevWasBest = false
                var off = -radiusPx
                while (off <= radiusPx + 0.01f) {
                    val sx = bx + nx * off
                    val sy = by + ny * off
                    var sc = 0f
                    if (sx in 2f..(w - 3f) && sy in 2f..(h - 3f)) {
                        field.sampleGrad(sx, sy, gradOut)
                        val proj = gradOut[0] * nx + gradOut[1] * ny
                        val absProj = abs(proj)
                        // Step-edge vs ridge-line filter: ruled lines, red margins, table headers,
                        // and dark underlines have matching paper color on both sides (low step contrast)
                        // and get damped strongly so real paper-to-desk/gutter transitions win cleanly.
                        val stepOff = (minDim * 0.012f).coerceIn(3.5f, 5.5f)
                        val stepContrast = field.sampleColorDist(
                            sx - nx * stepOff, sy - ny * stepOff,
                            sx + nx * stepOff, sy + ny * stepOff
                        )
                        val stepFactor = 0.12f + 0.88f * (stepContrast / 28f).coerceIn(0f, 1f)
                        // Mild proximity preference so distant background lines don't hijack a good edge
                        val distWeight = 1f - 0.28f * (abs(off) / radiusPx)
                        sc = absProj * distWeight * stepFactor
                        if (prevWasBest) {
                            bestNext = sc
                            prevWasBest = false
                        }
                        if (sc > bestScore) {
                            bestScore = sc
                            bestOff = off
                            bestSign = if (proj >= 0f) 1f else -1f
                            bestPrev = prevScore
                            bestNext = 0f
                            prevWasBest = true
                        }
                    } else if (prevWasBest) {
                        prevWasBest = false
                    }
                    prevScore = sc
                    off += maxStep
                }
                // Parabolic sub-pixel interpolation around the discrete gradient peak
                val denom = (bestPrev - 2f * bestScore + bestNext)
                val subShift = if (bestPrev > 0f && bestNext > 0f && abs(denom) > 1e-4f) {
                    (0.5f * (bestPrev - bestNext) / denom).coerceIn(-0.48f, 0.48f)
                } else 0f
                peakOffsets[k] = (bestOff + subShift * maxStep).coerceIn(-radiusPx, radiusPx)
                peakStrengths[k] = bestScore
                peakSigns[k] = bestSign
                if (bestScore >= field.gradMedThreshold * 0.85f) {
                    if (bestSign > 0f) posVote += bestScore else negVote += bestScore
                }
            }

            val targetSign = if (posVote >= negVote) 1f else -1f
            for (k in 0 until samples) {
                if (peakStrengths[k] < field.gradMedThreshold * 0.65f) continue
                if (peakSigns[k] != targetSign) continue
                val t = 0.12f + 0.76f * (k.toFloat() / (samples - 1))
                hitX.add(x0 + dx * t + nx * peakOffsets[k])
                hitY.add(y0 + dy * t + ny * peakOffsets[k])
                hitW.add(peakStrengths[k])
            }

            val line = fitRobustLine(hitX, hitY, hitW, w - 1, h - 1)
            if (line != null) {
                fittedLines.add(line)
            } else {
                // Keep original side geometry if no stronger gradient line was found
                val ox0 = p0.x
                val oy0 = p0.y
                val odx = p1.x - p0.x
                val ody = p1.y - p0.y
                val olen = hypot(odx, ody).coerceAtLeast(1e-5f)
                val onx = -ody / olen
                val ony = odx / olen
                fittedLines.add(PolarLine(atan2(ony, onx), ox0 * onx + oy0 * ony, 1f))
            }
        }

        val refined = ArrayList<NormalizedPoint>(4)
        for (i in 0 until 4) {
            val l1 = fittedLines[(i + 3) % 4]
            val l2 = fittedLines[i]
            val inter = intersectLines(l1, l2) ?: return null
            if (inter.x < -0.04f || inter.x > 1.04f || inter.y < -0.04f || inter.y > 1.04f) {
                return null
            }
            refined.add(NormalizedPoint(inter.x.coerceIn(0.005f, 0.995f), inter.y.coerceIn(0.005f, 0.995f)))
        }
        val ordered = DocumentEdgeDetector.orderCornersClockwise(refined)
        return if (isGeometricallyPlausibleQuad(ordered)) ordered else null
    }

    /**
     * Oriented Hough quad finder that operates directly on Canny/NMS edge ridges.
     * Filters votes by local gradient direction so interior text and noise cancel out,
     * letting the 4 straight borders of a tilted/shadowed sheet emerge cleanly.
     */
    fun findOrientedHoughQuads(field: EdgeField): List<List<NormalizedPoint>> {
        val w = field.w
        val h = field.h
        val nms = computeNmsEdges(field)
        val angleBins = 90 // 2-degree steps over [0, PI)
        val diag = hypot(w.toFloat(), h.toFloat())
        val rhoBins = (diag / 1.5f).roundToInt().coerceAtLeast(64)
        val rhoScale = (rhoBins - 1) / (2f * diag)

        val cosLut = FloatArray(angleBins)
        val sinLut = FloatArray(angleBins)
        for (t in 0 until angleBins) {
            val rad = (t * PI / angleBins).toFloat()
            cosLut[t] = cos(rad)
            sinLut[t] = sin(rad)
        }

        val acc = FloatArray(angleBins * rhoBins)
        val step = if (max(w, h) > 220) 2 else 1
        val edgeFloor = field.gradMedThreshold * 0.95f

        for (y in 2 until h - 2 step step) {
            val row = y * w
            for (x in 2 until w - 2 step step) {
                val idx = row + x
                val e = nms[idx]
                if (e < edgeFloor) continue
                val gxv = field.gx[idx]
                val gyv = field.gy[idx]
                var ang = atan2(gyv.toDouble(), gxv.toDouble())
                if (ang < 0.0) ang += PI
                if (ang >= PI) ang -= PI
                val centerBin = ((ang / PI) * angleBins).roundToInt() % angleBins

                // Vote into a tight ±3-bin (±6°) cone around the local gradient normal
                val weight = min(e, field.gradHighThreshold * 2.5f)
                for (d in -3..3) {
                    val tb = (centerBin + d + angleBins) % angleBins
                    val rho = x * cosLut[tb] + y * sinLut[tb]
                    val rb = ((rho + diag) * rhoScale).roundToInt().coerceIn(0, rhoBins - 1)
                    val falloff = if (d == 0) 1.0f else if (abs(d) == 1) 0.72f else if (abs(d) == 2) 0.42f else 0.22f
                    acc[tb * rhoBins + rb] += weight * falloff
                }
            }
        }

        // Extract top local maxima with non-maximum suppression in (theta, rho)
        val peaks = ArrayList<PolarLine>(24)
        val nmsTheta = 6 // 12 degrees
        val nmsRho = (rhoBins * 0.045f).roundToInt().coerceAtLeast(5)
        for (attempt in 0 until 20) {
            var bestVal = 0f
            var bestT = -1
            var bestR = -1
            for (t in 0 until angleBins) {
                val off = t * rhoBins
                for (r in 0 until rhoBins) {
                    val v = acc[off + r]
                    if (v > bestVal) {
                        bestVal = v
                        bestT = t
                        bestR = r
                    }
                }
            }
            if (bestVal <= 0f || bestT < 0) break
            val thetaRad = (bestT * PI / angleBins).toFloat()
            val rhoPx = bestR / rhoScale - diag
            val c = cos(thetaRad)
            val s = sin(thetaRad)
            // Exact normalized rho: x_n*w*c + y_n*h*s = rhoPx => scale line vector properly
            val ax = c * (w - 1)
            val ay = s * (h - 1)
            val aLen = hypot(ax, ay).coerceAtLeast(1e-5f)
            val exactTheta = atan2(ay, ax)
            val exactRho = rhoPx / aLen
            peaks.add(PolarLine(exactTheta, exactRho, bestVal))
            // Suppress neighborhood (handling wraparound at theta=0/PI where rho flips sign)
            for (dt in -nmsTheta..nmsTheta) {
                val rawT = bestT + dt
                val wrapped = rawT < 0 || rawT >= angleBins
                val nt = (rawT + angleBins) % angleBins
                val targetR = if (wrapped) (rhoBins - 1 - bestR) else bestR
                val rMin = (targetR - nmsRho).coerceAtLeast(0)
                val rMax = (targetR + nmsRho).coerceAtMost(rhoBins - 1)
                val off = nt * rhoBins
                for (r in rMin..rMax) acc[off + r] = 0f
            }
            if (peaks.size >= 14) break
        }

        if (peaks.size < 4) return emptyList()
        val topPeaks = peaks.take(10)
        val outQuads = ArrayList<List<NormalizedPoint>>(16)

        // Form pairs of near-parallel lines, then combine perpendicular pairs into candidate quads
        val pairCandidates = ArrayList<Pair<PolarLine, PolarLine>>(32)
        for (i in topPeaks.indices) {
            for (j in i + 1 until topPeaks.size) {
                val l1 = topPeaks[i]
                val l2 = topPeaks[j]
                val dot = abs(cos(l1.thetaRad) * cos(l2.thetaRad) + sin(l1.thetaRad) * sin(l2.thetaRad))
                // Allow up to ~32° perspective convergence between opposite page edges
                if (dot < 0.84f) continue
                val sep = lineMidpointSep(l1, l2)
                if (sep < 0.14f) continue
                pairCandidates.add(l1 to l2)
            }
        }

        // Prioritize strongest combined-score pairs
        pairCandidates.sortByDescending { it.first.score + it.second.score }
        val limitedPairs = pairCandidates.take(14)

        for (i in limitedPairs.indices) {
            val p1 = limitedPairs[i]
            val p1Ang = p1.first.thetaRad
            for (j in i + 1 until limitedPairs.size) {
                val p2 = limitedPairs[j]
                val dot = abs(cos(p1Ang) * cos(p2.first.thetaRad) + sin(p1Ang) * sin(p2.first.thetaRad))
                // Require rough perpendicularity (angle between 50° and 130°)
                if (dot > 0.64f) continue
                val quad = quadFromFourLines(listOf(p1.first, p1.second, p2.first, p2.second)) ?: continue
                if (isGeometricallyPlausibleQuad(quad)) {
                    outQuads.add(quad)
                    if (outQuads.size >= 24) return outQuads
                }
            }
        }
        return outQuads
    }

    private const val FLUSH_BORDER_EPS = 0.012f
    private const val BLEED_SEARCH_MARGIN = 0.085f

    /**
     * Checks whether side [sideIdx] of [corners] lies near an outer image edge where the page
     * physically continues past the camera frame (no real paper-to-background step edge exists).
     * Returns the border ID: 0 = TOP (y=0), 1 = RIGHT (x=1), 2 = BOTTOM (y=1), 3 = LEFT (x=0),
     * or -1 if the side is a normal interior boundary with a visible desk/background strip.
     */
    private fun detectFrameBleedBorder(
        field: EdgeField,
        corners: List<NormalizedPoint>,
        sideIdx: Int
    ): Int {
        val p0 = corners[sideIdx]
        val p1 = corners[(sideIdx + 1) % 4]
        val border = when {
            p0.y <= BLEED_SEARCH_MARGIN && p1.y <= BLEED_SEARCH_MARGIN &&
                abs(p1.x - p0.x) > abs(p1.y - p0.y) -> 0 // TOP
            p0.x >= 1f - BLEED_SEARCH_MARGIN && p1.x >= 1f - BLEED_SEARCH_MARGIN &&
                abs(p1.y - p0.y) > abs(p1.x - p0.x) -> 1 // RIGHT
            p0.y >= 1f - BLEED_SEARCH_MARGIN && p1.y >= 1f - BLEED_SEARCH_MARGIN &&
                abs(p1.x - p0.x) > abs(p1.y - p0.y) -> 2 // BOTTOM
            p0.x <= BLEED_SEARCH_MARGIN && p1.x <= BLEED_SEARCH_MARGIN &&
                abs(p1.y - p0.y) > abs(p1.x - p0.x) -> 3 // LEFT
            else -> return -1
        }

        // If already flush with the border, check continuity just inside the frame.
        val fw = (field.w - 1).toFloat()
        val fh = (field.h - 1).toFloat()
        val inOffPx = (min(fw, fh) * 0.048f).coerceIn(5f, 16f)
        val samples = 16
        val dists = FloatArray(samples)
        var closeCount = 0
        var brighterOrSimilarCount = 0
        var strongOutDarkCount = 0

        for (k in 0 until samples) {
            val t = 0.10f + 0.80f * (k.toFloat() / (samples - 1))
            val bx = p0.x + (p1.x - p0.x) * t
            val by = p0.y + (p1.y - p0.y) * t
            val fx: Float
            val fy: Float
            val ix: Float
            val iy: Float
            when (border) {
                0 -> { // TOP
                    fx = bx * fw; fy = 1f
                    ix = fx; iy = (by * fh + inOffPx).coerceAtMost(fh - 1f)
                }
                1 -> { // RIGHT
                    fx = fw - 1f; fy = by * fh
                    ix = (bx * fw - inOffPx).coerceAtLeast(1f); iy = fy
                }
                2 -> { // BOTTOM
                    fx = bx * fw; fy = fh - 1f
                    ix = fx; iy = (by * fh - inOffPx).coerceAtLeast(1f)
                }
                else -> { // LEFT
                    fx = 1f; fy = by * fh
                    ix = (bx * fw + inOffPx).coerceAtMost(fw - 1f); iy = fy
                }
            }
            val d = field.sampleColorDist(ix, iy, fx, fy)
            dists[k] = d
            val inL = field.sampleLum(ix, iy)
            val outL = field.sampleLum(fx, fy)
            if (d <= 32f) closeCount++
            if (outL >= inL - 18f && d <= 42f) brighterOrSimilarCount++
            if (inL - outL >= 28f && d >= 34f) strongOutDarkCount++
        }

        dists.sort()
        val medianDist = dists[samples / 2]

        // Reject if there is a crisp, uniform darker desk/background margin at the frame border.
        if (strongOutDarkCount >= (samples * 0.65f).toInt()) return -1
        // Reject if the frame border strip is clearly a different surface than the page interior.
        val isPaperContinuous = (medianDist <= 30f && closeCount >= samples / 2) ||
            (brighterOrSimilarCount >= (samples * 0.60f).toInt() && strongOutDarkCount <= samples / 3)
        return if (isPaperContinuous) border else -1
    }

    /**
     * Produces a version of [corners] with any genuine frame-bleeding sides (up to 2)
     * extended cleanly to the exact image viewport border (0f or 1f) along the adjacent
     * non-bleeding edge lines so margin text and top/left headers are never clipped.
     * Returns null if no side bleeds off the frame or if > 2 sides would be snapped.
     */
    fun snapFrameBleedSides(
        field: EdgeField,
        corners: List<NormalizedPoint>
    ): List<NormalizedPoint>? {
        if (corners.size != 4) return null
        val borders = IntArray(4) { s -> detectFrameBleedBorder(field, corners, s) }
        val bleedCount = borders.count { it >= 0 }
        if (bleedCount !in 1..2) return null

        // Build exact normalized line equations for all 4 sides, replacing bleed sides with border lines.
        val lines = ArrayList<PolarLine>(4)
        var changed = false
        for (s in 0 until 4) {
            val b = borders[s]
            val p0 = corners[s]
            val p1 = corners[(s + 1) % 4]
            if (b >= 0) {
                val alreadyFlush = when (b) {
                    0 -> p0.y <= 0.002f && p1.y <= 0.002f
                    1 -> p0.x >= 0.998f && p1.x >= 0.998f
                    2 -> p0.y >= 0.998f && p1.y >= 0.998f
                    else -> p0.x <= 0.002f && p1.x <= 0.002f
                }
                if (!alreadyFlush) changed = true
                lines.add(
                    when (b) {
                        0 -> PolarLine((PI / 2.0).toFloat(), 0f, 1f)          // y = 0
                        1 -> PolarLine(0f, 1f, 1f)                            // x = 1
                        2 -> PolarLine((PI / 2.0).toFloat(), 1f, 1f)          // y = 1
                        else -> PolarLine(0f, 0f, 1f)                         // x = 0
                    }
                )
            } else {
                val dx = p1.x - p0.x
                val dy = p1.y - p0.y
                val len = hypot(dx, dy).coerceAtLeast(1e-5f)
                val nx = -dy / len
                val ny = dx / len
                lines.add(PolarLine(atan2(ny, nx), p0.x * nx + p0.y * ny, 1f))
            }
        }
        if (!changed) return null

        val snapped = ArrayList<NormalizedPoint>(4)
        for (i in 0 until 4) {
            val l1 = lines[(i + 3) % 4]
            val l2 = lines[i]
            val inter = intersectLines(l1, l2) ?: return null
            if (inter.x < -0.06f || inter.x > 1.06f || inter.y < -0.06f || inter.y > 1.06f) {
                return null
            }
            snapped.add(NormalizedPoint(inter.x.coerceIn(0f, 1f), inter.y.coerceIn(0f, 1f)))
        }
        val ordered = DocumentEdgeDetector.orderCornersClockwise(snapped)
        return if (isGeometricallyPlausibleQuad(ordered)) ordered else null
    }

    private fun isSideFlushWithFrame(p0: NormalizedPoint, p1: NormalizedPoint): Boolean =
        (p0.y <= FLUSH_BORDER_EPS && p1.y <= FLUSH_BORDER_EPS) ||
            (p0.y >= 1f - FLUSH_BORDER_EPS && p1.y >= 1f - FLUSH_BORDER_EPS) ||
            (p0.x <= FLUSH_BORDER_EPS && p1.x <= FLUSH_BORDER_EPS) ||
            (p0.x >= 1f - FLUSH_BORDER_EPS && p1.x >= 1f - FLUSH_BORDER_EPS)

    /**
     * Unified, strict multi-cue scorer for candidate document quads.
     * Scores:
     * 1. Directional gradient alignment along visible sides (with minimum-side penalty so no fake side sneaks in)
     * 2. Consistent inside-vs-outside color/brightness contrast across visible borders
     * 3. Geometric sanity (area, corner angles, opposite-edge ratio)
     * 4. Frame-bleed physics: when 1..2 sides are flush with the viewport AND paper-continuous,
     *    score alignment/contrast over the visible non-clipped sides with a modest off-frame factor.
     */
    fun scoreQuad(
        field: EdgeField,
        corners: List<NormalizedPoint>,
        componentCoverage: Float = 0.72f
    ): ScoredQuad? {
        if (!isGeometricallyPlausibleQuad(corners)) return null
        val area = polygonArea(corners)
        val w = (field.w - 1).toFloat()
        val h = (field.h - 1).toFloat()
        val gradOut = FloatArray(2)
        val samples = 24
        val bandPx = (min(w, h) * 0.025f).coerceIn(2.0f, 7.5f)
        val edgeGradRef = max(field.gradHighThreshold * 0.90f, 18f)

        val bleedBorders = IntArray(4) { s -> detectFrameBleedBorder(field, corners, s) }
        val flushFlags = BooleanArray(4) { s ->
            isSideFlushWithFrame(corners[s], corners[(s + 1) % 4]) && bleedBorders[s] >= 0
        }
        val flushCount = flushFlags.count { it }
        // Only exempt flush sides from gradient/contrast scoring when 1 or 2 sides are clipped
        // and at least 2 real document borders remain visible in the frame.
        val exemptFlush = flushCount in 1..2

        var totalAlign = 0f
        var minSideAlign = 1f
        var totalContrast = 0f
        var minSideContrast = 1f
        var minEndAlign = 1f
        var consistentSides = 0
        var scoredSides = 0
        var interiorBgMismatch = 0
        var inwardMarginClipPenalty = 1.0f

        // Estimate page interior color from a 3x3 median around the quad centroid so a single
        // dark ink stroke, diagram line, or table border at the image center never flips matching.
        var qcx = 0f
        var qcy = 0f
        for (c in corners) {
            qcx += c.x * w
            qcy += c.y * h
        }
        qcx *= 0.25f
        qcy *= 0.25f
        val refStep = (min(w, h) * 0.08f).coerceIn(6f, 26f)
        val medL = FloatArray(9)
        val medA = if (field.cha != null) FloatArray(9) else null
        val medB = if (field.chb != null) FloatArray(9) else null
        var mi = 0
        for (oy in -1..1) {
            val sy = (qcy + oy * refStep).coerceIn(1f, h - 1f)
            for (ox in -1..1) {
                val sx = (qcx + ox * refStep).coerceIn(1f, w - 1f)
                medL[mi] = field.sampleLum(sx, sy)
                if (medA != null && field.cha != null) medA[mi] = field.sampleChannel(field.cha, sx, sy)
                if (medB != null && field.chb != null) medB[mi] = field.sampleChannel(field.chb, sx, sy)
                mi++
            }
        }
        medL.sort()
        medA?.sort()
        medB?.sort()
        val centerL = medL[4]
        val centerA = medA?.get(4) ?: 128f
        val centerB = medB?.get(4) ?: 128f

        for (s in 0 until 4) {
            if (exemptFlush && flushFlags[s]) continue
            scoredSides++

            val p0 = corners[s]
            val p1 = corners[(s + 1) % 4]
            val x0 = p0.x * w
            val y0 = p0.y * h
            val x1 = p1.x * w
            val y1 = p1.y * h
            val dx = x1 - x0
            val dy = y1 - y0
            val len = hypot(dx, dy)
            if (len < 12f) return null
            val nx = dy / len
            val ny = -dx / len

            var alignSum = 0f
            var headAlignSum = 0f
            var tailAlignSum = 0f
            var contrastSum = 0f
            var inDistSum = 0f
            var outDistSum = 0f
            var posL = 0
            var negL = 0
            var posA = 0
            var negA = 0
            var posB = 0
            var negB = 0
            var validSamples = 0
            var endCount = 0

            for (k in 0 until samples) {
                val t = 0.08f + 0.84f * (k.toFloat() / (samples - 1))
                val bx = x0 + dx * t
                val by = y0 + dy * t

                // Check best directional gradient in a tight ±2px window along normal
                var bestProj = 0f
                for (off in -2..2) {
                    val sx = bx + nx * off
                    val sy = by + ny * off
                    if (sx !in 1f..(w - 1f) || sy !in 1f..(h - 1f)) continue
                    field.sampleGrad(sx, sy, gradOut)
                    val proj = abs(gradOut[0] * nx + gradOut[1] * ny)
                    if (proj > bestProj) bestProj = proj
                }
                val aScore = (bestProj / edgeGradRef).coerceIn(0f, 1.35f).coerceAtMost(1f)
                alignSum += aScore
                if (k < 6) {
                    headAlignSum += aScore
                    endCount++
                } else if (k >= samples - 6) {
                    tailAlignSum += aScore
                }

                val ix = bx - nx * bandPx
                val iy = by - ny * bandPx
                val ox = bx + nx * bandPx
                val oy = by + ny * bandPx
                if (ix in 0f..w && iy in 0f..h && ox in 0f..w && oy in 0f..h) {
                    val cDiff = field.sampleColorDist(ix, iy, ox, oy)
                    contrastSum += (cDiff / 44f).coerceIn(0f, 1f)
                    val il = field.sampleLum(ix, iy)
                    val ol = field.sampleLum(ox, oy)
                    val lDiff = il - ol
                    if (lDiff > 6f) posL++ else if (lDiff < -6f) negL++
                    var dIn = abs(il - centerL)
                    var dOut = abs(ol - centerL)
                    if (field.cha != null && field.chb != null) {
                        val ia = field.sampleChannel(field.cha, ix, iy)
                        val oa = field.sampleChannel(field.cha, ox, oy)
                        val ib = field.sampleChannel(field.chb, ix, iy)
                        val ob = field.sampleChannel(field.chb, ox, oy)
                        val aDiff = ia - oa
                        val bDiff = ib - ob
                        if (aDiff > 5f) posA++ else if (aDiff < -5f) negA++
                        if (bDiff > 5f) posB++ else if (bDiff < -5f) negB++
                        val dIa = ia - centerA
                        val dIb = ib - centerB
                        val dOa = oa - centerA
                        val dOb = ob - centerB
                        dIn = sqrt(dIn * dIn + 1.35f * (dIa * dIa + dIb * dIb))
                        dOut = sqrt(dOut * dOut + 1.35f * (dOa * dOa + dOb * dOb))
                    }
                    inDistSum += dIn
                    outDistSum += dOut
                    validSamples++
                }
            }

            val sideAlign = alignSum / samples
            val headAlign = headAlignSum / max(1, endCount)
            val tailAlign = tailAlignSum / max(1, endCount)
            val sideContrast = if (validSamples > 0) contrastSum / validSamples else 0f
            val minPolSamples = max(1, validSamples / 4)
            val lTot = posL + negL
            val aTot = posA + negA
            val bTot = posB + negB
            val lPol = if (lTot >= minPolSamples) max(posL, negL).toFloat() / lTot else 0.5f
            val aPol = if (aTot >= minPolSamples) max(posA, negA).toFloat() / aTot else 0.5f
            val bPol = if (bTot >= minPolSamples) max(posB, negB).toFloat() / bTot else 0.5f
            // Use the strongest consistent opponent channel so equal-luminance color borders score properly
            val polarityRatio = max(lPol, max(aPol, bPol))

            if (sideContrast >= 0.14f && polarityRatio >= 0.65f) consistentSides++
            // Penalize edges whose inner strip actually looks farther from the page center than its outer strip
            if (validSamples >= 6 && (inDistSum / validSamples) > (outDistSum / validSamples) * 1.15f + 10f) {
                interiorBgMismatch++
            }
            // Gently discourage sides pulled slightly inward off a frame-bleeding paper edge
            // (where paper clearly continues all the way to the viewport boundary).
            if (!isSideFlushWithFrame(p0, p1) && bleedBorders[s] >= 0 && sideContrast < 0.68f) {
                inwardMarginClipPenalty *= 0.90f
            }

            totalAlign += sideAlign * (0.65f + 0.35f * polarityRatio)
            totalContrast += sideContrast
            minSideAlign = min(minSideAlign, sideAlign)
            minSideContrast = min(minSideContrast, sideContrast)
            minEndAlign = min(minEndAlign, min(headAlign, tailAlign))
        }

        if (scoredSides == 0) return null
        val avgAlign = totalAlign / scoredSides
        val avgContrast = totalContrast / scoredSides

        // Penalize quads where even one visible side sits on flat empty background or overshoots past a corner
        val weakSideFactor = when {
            minSideAlign >= 0.24f && minSideContrast >= 0.12f -> 1.0f
            minSideAlign >= 0.14f -> 0.86f
            else -> 0.60f
        }
        val overshootFactor = when {
            minEndAlign >= 0.30f -> 1.0f
            minEndAlign >= 0.16f -> 0.90f
            else -> 0.72f
        }
        val centerMatchFactor = when (interiorBgMismatch) {
            0 -> 1.0f
            1 -> 0.88f
            else -> 0.72f
        }

        // Modest physical uncertainty discount when 1 or 2 edges extend beyond the camera frame.
        val offFrameFactor = if (exemptFlush) {
            when (flushCount) {
                1 -> 0.97f
                2 -> 0.94f
                else -> 1.0f
            }
        } else 1.0f

        // Notebook text-containment protection: strongly penalize quads that slice off notes/text
        val textFactor = if (field.inkCellCount >= 6) {
            val contained = countPointsInQuad(
                field.inkCellX,
                field.inkCellY,
                field.inkCellCount,
                corners
            ).toFloat() / field.inkCellCount
            when {
                contained >= 0.94f -> 1.0f
                contained >= 0.80f -> 0.82f + 0.18f * ((contained - 0.80f) / 0.14f)
                else -> (0.50f + 0.32f * (contained / 0.80f)).coerceIn(0.50f, 0.82f)
            }
        } else 1.0f

        // Gentle preference for larger well-proportioned sheets so outer page beats inner printed table boxes
        val angleScore = anglePlausibilityScore(corners)
        val areaScore = when {
            area in 0.20f..0.88f -> 0.88f + 0.12f * ((area - 0.20f) / 0.68f)
            area in 0.12f..0.94f -> 0.78f
            else -> 0.65f
        }
        val borderMarginPenalty = borderEdgePenalty(corners)

        val rawScore = (
            avgAlign * 0.45f +
                avgContrast * 0.24f +
                angleScore * 0.12f +
                areaScore * 0.09f +
                (consistentSides.toFloat() / scoredSides) * 0.05f +
                componentCoverage.coerceIn(0f, 1f) * 0.05f
            ) * weakSideFactor * overshootFactor * centerMatchFactor * textFactor *
            borderMarginPenalty * offFrameFactor * inwardMarginClipPenalty

        if (!rawScore.isFinite()) return null

        return ScoredQuad(
            corners = corners,
            score = rawScore.coerceIn(0f, 1f),
            areaRatio = area,
            minSideSupport = minSideAlign
        )
    }

    fun isGeometricallyPlausibleQuad(
        corners: List<NormalizedPoint>,
        minArea: Float = 0.09f,
        maxArea: Float = 0.96f
    ): Boolean {
        if (!DocumentEdgeDetector.isValidConvexQuad(corners, minArea = minArea, maxArea = maxArea)) {
            return false
        }
        // Check interior corner angles stay within realistic perspective range (40°..140°)
        for (i in 0 until 4) {
            val deg = interiorAngleDeg(corners[(i + 3) % 4], corners[i], corners[(i + 1) % 4])
            if (deg < 38f || deg > 142f) return false
        }
        // Reject extreme slivers
        val topW = dist(corners[0], corners[1])
        val botW = dist(corners[3], corners[2])
        val leftH = dist(corners[0], corners[3])
        val rightH = dist(corners[1], corners[2])
        val wRatio = min(topW, botW) / max(topW, botW).coerceAtLeast(1e-4f)
        val hRatio = min(leftH, rightH) / max(leftH, rightH).coerceAtLeast(1e-4f)
        if (wRatio < 0.34f || hRatio < 0.34f) return false
        return true
    }

    fun polygonArea(pts: List<NormalizedPoint>): Float {
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) * 0.5f
    }

    private fun computeNmsEdges(field: EdgeField): FloatArray {
        val w = field.w
        val h = field.h
        val nms = FloatArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val m = field.mag[i]
                if (m < field.gradMedThreshold * 0.70f) continue
                val gxv = abs(field.gx[i])
                val gyv = abs(field.gy[i])
                val m1: Float
                val m2: Float
                if (gxv > gyv * 2.414f) {
                    m1 = field.mag[i - 1]
                    m2 = field.mag[i + 1]
                } else if (gyv > gxv * 2.414f) {
                    m1 = field.mag[i - w]
                    m2 = field.mag[i + w]
                } else if (field.gx[i] * field.gy[i] > 0f) {
                    m1 = field.mag[i - w - 1]
                    m2 = field.mag[i + w + 1]
                } else {
                    m1 = field.mag[i - w + 1]
                    m2 = field.mag[i + w - 1]
                }
                if (m >= m1 && m >= m2) nms[i] = m
            }
        }
        return nms
    }

    private fun fitRobustLine(
        xs: List<Float>,
        ys: List<Float>,
        ws: List<Float>,
        maxX: Float,
        maxY: Float
    ): PolarLine? {
        val n = xs.size
        if (n < 5) return null
        // 2-pass weighted PCA / eigenvector fit with outlier trimming after pass 1
        val active = BooleanArray(n) { true }
        var lastLine: PolarLine? = null
        repeat(2) { pass ->
            var wSum = 0.0
            var mx = 0.0
            var my = 0.0
            for (i in 0 until n) {
                if (!active[i]) continue
                val wt = ws[i].toDouble()
                wSum += wt
                mx += xs[i] * wt
                my += ys[i] * wt
            }
            if (wSum <= 1e-4) return null
            mx /= wSum
            my /= wSum

            var cxx = 0.0
            var cyy = 0.0
            var cxy = 0.0
            for (i in 0 until n) {
                if (!active[i]) continue
                val wt = ws[i].toDouble()
                val dx = xs[i] - mx
                val dy = ys[i] - my
                cxx += wt * dx * dx
                cyy += wt * dy * dy
                cxy += wt * dx * dy
            }
            // Normal angle = minor eigenvector of covariance matrix
            val theta = 0.5 * atan2(2.0 * cxy, cxx - cyy) + PI / 2.0
            val nx = cos(theta).toFloat()
            val ny = sin(theta).toFloat()
            val rho = (mx / maxX.coerceAtLeast(1f)) * nx * maxX + (my / maxY.coerceAtLeast(1f)) * ny * maxY

            // Express directly in normalized [0..1] x [0..1] coordinates
            val normNx = nx * maxX
            val normNy = ny * maxY
            val nLen = hypot(normNx, normNy).coerceAtLeast(1e-5f)
            val normTheta = atan2(normNy, normNx)
            val normRho = (rho.toFloat()) / nLen
            lastLine = PolarLine(normTheta, normRho, wSum.toFloat())

            if (pass == 0) {
                val res = ArrayList<Float>(n)
                for (i in 0 until n) {
                    val d = abs((xs[i] - mx.toFloat()) * nx + (ys[i] - my.toFloat()) * ny)
                    res.add(d)
                }
                val sortedRes = res.sorted()
                val med = sortedRes[sortedRes.size / 2]
                val cutoff = max(1.8f, med * 2.2f)
                var kept = 0
                for (i in 0 until n) {
                    val ok = res[i] <= cutoff
                    active[i] = ok
                    if (ok) kept++
                }
                if (kept < 5) return lastLine
            }
        }
        return lastLine
    }

    private fun quadFromFourLines(lines: List<PolarLine>): List<NormalizedPoint>? {
        if (lines.size != 4) return null
        // Group into 2 pairs of most-parallel lines
        var bestPair = 0 to 1
        var bestDot = -1f
        for (i in 0 until 4) {
            for (j in i + 1 until 4) {
                val dot = abs(cos(lines[i].thetaRad) * cos(lines[j].thetaRad) + sin(lines[i].thetaRad) * sin(lines[j].thetaRad))
                if (dot > bestDot) {
                    bestDot = dot
                    bestPair = i to j
                }
            }
        }
        val other = (0 until 4).filter { it != bestPair.first && it != bestPair.second }
        val a1 = lines[bestPair.first]
        val a2 = lines[bestPair.second]
        val b1 = lines[other[0]]
        val b2 = lines[other[1]]

        val p1 = intersectLines(a1, b1) ?: return null
        val p2 = intersectLines(a1, b2) ?: return null
        val p3 = intersectLines(a2, b1) ?: return null
        val p4 = intersectLines(a2, b2) ?: return null

        val pts = listOf(p1, p2, p3, p4)
        // Allow slight out-of-frame intersections only if very close to border
        if (pts.any { it.x < -0.04f || it.x > 1.04f || it.y < -0.04f || it.y > 1.04f }) return null
        val clamped = pts.map {
            NormalizedPoint(it.x.coerceIn(0.005f, 0.995f), it.y.coerceIn(0.005f, 0.995f))
        }
        return DocumentEdgeDetector.orderCornersClockwise(clamped)
    }

    private fun intersectLines(l1: PolarLine, l2: PolarLine): NormalizedPoint? {
        val a1 = cos(l1.thetaRad)
        val b1 = sin(l1.thetaRad)
        val a2 = cos(l2.thetaRad)
        val b2 = sin(l2.thetaRad)
        val det = a1 * b2 - a2 * b1
        if (abs(det) < 0.08f) return null
        val x = (l1.rho * b2 - l2.rho * b1) / det
        val y = (a1 * l2.rho - a2 * l1.rho) / det
        return NormalizedPoint(x, y)
    }

    private fun lineMidpointSep(l1: PolarLine, l2: PolarLine): Float {
        val c1 = cos(l1.thetaRad)
        val s1 = sin(l1.thetaRad)
        val c2 = cos(l2.thetaRad)
        val s2 = sin(l2.thetaRad)
        // Signed perpendicular distances from the image center (0.5, 0.5)
        val d1 = 0.5f * c1 + 0.5f * s1 - l1.rho
        val d2 = 0.5f * c2 + 0.5f * s2 - l2.rho
        val sameSign = if (c1 * c2 + s1 * s2 >= 0f) 1f else -1f
        return abs(d1 - sameSign * d2)
    }

    private fun anglePlausibilityScore(corners: List<NormalizedPoint>): Float {
        var errSum = 0f
        for (i in 0 until 4) {
            val deg = interiorAngleDeg(corners[(i + 3) % 4], corners[i], corners[(i + 1) % 4])
            errSum += abs(deg - 90f)
        }
        val avgErr = errSum / 4f
        return (1f - avgErr / 42f).coerceIn(0f, 1f)
    }

    private fun borderEdgePenalty(corners: List<NormalizedPoint>): Float {
        // Slightly discourage quads glued directly to all 4 outer image borders (usually frame edges, not paper)
        val edgeHits = corners.count { it.x <= 0.02f || it.x >= 0.98f } +
            corners.count { it.y <= 0.02f || it.y >= 0.98f }
        return when {
            edgeHits >= 7 -> 0.80f
            edgeHits >= 5 -> 0.92f
            else -> 1.0f
        }
    }

    private fun interiorAngleDeg(a: NormalizedPoint, b: NormalizedPoint, c: NormalizedPoint): Float {
        val ux = a.x - b.x
        val uy = a.y - b.y
        val vx = c.x - b.x
        val vy = c.y - b.y
        val ul = hypot(ux, uy)
        val vl = hypot(vx, vy)
        if (ul < 1e-5f || vl < 1e-5f) return 0f
        val cosA = ((ux * vx + uy * vy) / (ul * vl)).coerceIn(-1f, 1f)
        return (acos(cosA) * (180.0 / PI)).toFloat()
    }

    private fun median5(arr: FloatArray, field: EdgeField, cx: Float, cy: Float, r: Float): Float {
        val v0 = field.sampleChannel(arr, cx, cy)
        val v1 = field.sampleChannel(arr, cx - r, cy)
        val v2 = field.sampleChannel(arr, cx + r, cy)
        val v3 = field.sampleChannel(arr, cx, cy - r)
        val v4 = field.sampleChannel(arr, cx, cy + r)
        val tmp = floatArrayOf(v0, v1, v2, v3, v4)
        tmp.sort()
        return tmp[2]
    }

    private fun countPointsInQuad(
        xs: FloatArray,
        ys: FloatArray,
        count: Int,
        quad: List<NormalizedPoint>
    ): Int {
        val x0 = quad[0].x; val y0 = quad[0].y
        val x1 = quad[1].x; val y1 = quad[1].y
        val x2 = quad[2].x; val y2 = quad[2].y
        val x3 = quad[3].x; val y3 = quad[3].y
        val e0x = x1 - x0; val e0y = y1 - y0
        val e1x = x2 - x1; val e1y = y2 - y1
        val e2x = x3 - x2; val e2y = y3 - y2
        val e3x = x0 - x3; val e3y = y0 - y3
        var inside = 0
        for (i in 0 until count) {
            val px = xs[i]
            val py = ys[i]
            // Clockwise quad in y-down screen coordinates -> interior cross products share sign
            val c0 = e0x * (py - y0) - e0y * (px - x0)
            val c1 = e1x * (py - y1) - e1y * (px - x1)
            val c2 = e2x * (py - y2) - e2y * (px - x2)
            val c3 = e3x * (py - y3) - e3y * (px - x3)
            if ((c0 >= -0.002f && c1 >= -0.002f && c2 >= -0.002f && c3 >= -0.002f) ||
                (c0 <= 0.002f && c1 <= 0.002f && c2 <= 0.002f && c3 <= 0.002f)
            ) {
                inside++
            }
        }
        return inside
    }

    private fun cross(o: NormalizedPoint, a: NormalizedPoint, b: NormalizedPoint): Float =
        (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    private fun dist(a: NormalizedPoint, b: NormalizedPoint): Float = hypot(b.x - a.x, b.y - a.y)
}
