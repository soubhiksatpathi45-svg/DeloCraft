package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.NormalizedPoint
import kotlin.math.hypot
import kotlin.math.min

/**
 * Computes the exact screen-space rectangle occupied by an image rendered with
 * [androidx.compose.ui.layout.ContentScale.Fit] inside a container of size
 * ([containerWidth], [containerHeight]).
 */
fun computeFittedImageRect(
    containerWidth: Float,
    containerHeight: Float,
    imageWidth: Int,
    imageHeight: Int
): Rect {
    if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
        return Rect(0f, 0f, containerWidth.coerceAtLeast(1f), containerHeight.coerceAtLeast(1f))
    }
    val scale = min(containerWidth / imageWidth.toFloat(), containerHeight / imageHeight.toFloat())
    val fittedW = imageWidth * scale
    val fittedH = imageHeight * scale
    val left = (containerWidth - fittedW) * 0.5f
    val top = (containerHeight - fittedH) * 0.5f
    return Rect(left, top, left + fittedW, top + fittedH)
}

/**
 * Interactive 6-dot page crop overlay:
 * - 4 corner handles (0 = TL, 1 = TR, 2 = BR, 3 = BL) for free perspective adjustment
 * - 2 side-edge midpoint handles (4 = LM, 5 = RM) that shift the entire left or right page edge
 *
 * Normalized coordinates (0..1) are mapped strictly onto the actual fitted image rectangle
 * so handles always align cleanly with the page borders in portrait and landscape.
 */
@Composable
fun SixDotPageCropOverlay(
    corners: List<NormalizedPoint>,
    imageWidth: Int,
    imageHeight: Int,
    modifier: Modifier = Modifier,
    onCornersChanged: (List<NormalizedPoint>) -> Unit,
    onDragFinished: ((List<NormalizedPoint>) -> Unit)? = null
) {
    val safeCorners = if (corners.size == 4) corners else listOf(
        NormalizedPoint(0.04f, 0.04f),
        NormalizedPoint(0.96f, 0.04f),
        NormalizedPoint(0.96f, 0.96f),
        NormalizedPoint(0.04f, 0.96f)
    )
    val latestCorners by rememberUpdatedState(safeCorners)
    val latestOnChanged by rememberUpdatedState(onCornersChanged)
    val latestOnFinished by rememberUpdatedState(onDragFinished)
    var activeHandle by remember { mutableIntStateOf(-1) }

    val handleLabels = remember {
        listOf("TL", "TR", "BR", "BL", "Left Edge", "Right Edge")
    }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val loupeBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f)
    val loupeFg = MaterialTheme.colorScheme.onSurface

    Box(modifier = modifier.testTag("six_dot_crop_overlay")) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imageWidth, imageHeight) {
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val rect = computeFittedImageRect(
                                size.width.toFloat(),
                                size.height.toFloat(),
                                imageWidth,
                                imageHeight
                            )
                            val pts = sixHandleOffsets(latestCorners, rect)
                            var bestIdx = -1
                            var bestDistPx = 56.dp.toPx()
                            pts.forEachIndexed { idx, p ->
                                val d = hypot(p.x - startOffset.x, p.y - startOffset.y)
                                if (d < bestDistPx) {
                                    bestDistPx = d
                                    bestIdx = idx
                                }
                            }
                            activeHandle = bestIdx
                        },
                        onDragEnd = {
                            if (activeHandle != -1) {
                                latestOnFinished?.invoke(latestCorners)
                            }
                            activeHandle = -1
                        },
                        onDragCancel = {
                            activeHandle = -1
                        },
                        onDrag = { change, dragAmount ->
                            val idx = activeHandle
                            if (idx !in 0..5) return@detectDragGestures
                            change.consume()
                            val rect = computeFittedImageRect(
                                size.width.toFloat(),
                                size.height.toFloat(),
                                imageWidth,
                                imageHeight
                            )
                            val dx = dragAmount.x / rect.width.coerceAtLeast(1f)
                            val dy = dragAmount.y / rect.height.coerceAtLeast(1f)
                            val cur = latestCorners.toMutableList()
                            when (idx) {
                                0 -> { // Top-Left
                                    val maxX = cur[1].x - 0.12f
                                    val maxY = cur[3].y - 0.12f
                                    cur[0] = NormalizedPoint(
                                        x = (cur[0].x + dx).coerceIn(0f, maxX.coerceAtLeast(0.05f)),
                                        y = (cur[0].y + dy).coerceIn(0f, maxY.coerceAtLeast(0.05f))
                                    )
                                }
                                1 -> { // Top-Right
                                    val minX = cur[0].x + 0.12f
                                    val maxY = cur[2].y - 0.12f
                                    cur[1] = NormalizedPoint(
                                        x = (cur[1].x + dx).coerceIn(minX.coerceAtMost(0.95f), 1f),
                                        y = (cur[1].y + dy).coerceIn(0f, maxY.coerceAtLeast(0.05f))
                                    )
                                }
                                2 -> { // Bottom-Right
                                    val minX = cur[3].x + 0.12f
                                    val minY = cur[1].y + 0.12f
                                    cur[2] = NormalizedPoint(
                                        x = (cur[2].x + dx).coerceIn(minX.coerceAtMost(0.95f), 1f),
                                        y = (cur[2].y + dy).coerceIn(minY.coerceAtMost(0.95f), 1f)
                                    )
                                }
                                3 -> { // Bottom-Left
                                    val maxX = cur[2].x - 0.12f
                                    val minY = cur[0].y + 0.12f
                                    cur[3] = NormalizedPoint(
                                        x = (cur[3].x + dx).coerceIn(0f, maxX.coerceAtLeast(0.05f)),
                                        y = (cur[3].y + dy).coerceIn(minY.coerceAtMost(0.95f), 1f)
                                    )
                                }
                                4 -> { // Left-Mid: shifts left edge (TL & BL) horizontally together
                                    val maxAllowedDx = min(cur[1].x - cur[0].x, cur[2].x - cur[3].x) - 0.12f
                                    val minAllowedDx = -min(cur[0].x, cur[3].x)
                                    val clampedDx = dx.coerceIn(
                                        min(minAllowedDx, 0f),
                                        maxAllowedDx.coerceAtLeast(0f)
                                    )
                                    cur[0] = cur[0].copy(x = (cur[0].x + clampedDx).coerceIn(0f, 1f))
                                    cur[3] = cur[3].copy(x = (cur[3].x + clampedDx).coerceIn(0f, 1f))
                                }
                                5 -> { // Right-Mid: shifts right edge (TR & BR) horizontally together
                                    val minAllowedDx = -(min(cur[1].x - cur[0].x, cur[2].x - cur[3].x) - 0.12f)
                                    val maxAllowedDx = min(1f - cur[1].x, 1f - cur[2].x)
                                    val clampedDx = dx.coerceIn(
                                        minAllowedDx.coerceAtMost(0f),
                                        maxAllowedDx.coerceAtLeast(0f)
                                    )
                                    cur[1] = cur[1].copy(x = (cur[1].x + clampedDx).coerceIn(0f, 1f))
                                    cur[2] = cur[2].copy(x = (cur[2].x + clampedDx).coerceIn(0f, 1f))
                                }
                            }
                            latestOnChanged(cur)
                        }
                    )
                }
        ) {
            val rect = computeFittedImageRect(size.width, size.height, imageWidth, imageHeight)
            val handles = sixHandleOffsets(safeCorners, rect)
            val tl = handles[0]
            val tr = handles[1]
            val br = handles[2]
            val bl = handles[3]

            // Dim region outside the selected quad using EvenOdd fill
            val maskPath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(rect)
                moveTo(tl.x, tl.y)
                lineTo(tr.x, tr.y)
                lineTo(br.x, br.y)
                lineTo(bl.x, bl.y)
                close()
            }
            drawPath(maskPath, color = Color.Black.copy(alpha = 0.46f))

            // Quad border
            val quadPath = Path().apply {
                moveTo(tl.x, tl.y)
                lineTo(tr.x, tr.y)
                lineTo(br.x, br.y)
                lineTo(bl.x, bl.y)
                close()
            }
            drawPath(quadPath, color = primaryColor.copy(alpha = 0.35f), style = Stroke(width = 9f))
            drawPath(quadPath, color = tertiaryColor, style = Stroke(width = 3.5f))

            // Subtle alignment grid while dragging
            if (activeHandle != -1) {
                for (i in 1..2) {
                    val t = i / 3f
                    val hStart = lerpOffset(tl, bl, t)
                    val hEnd = lerpOffset(tr, br, t)
                    val vStart = lerpOffset(tl, tr, t)
                    val vEnd = lerpOffset(bl, br, t)
                    drawLine(
                        color = Color.White.copy(alpha = 0.42f),
                        start = hStart,
                        end = hEnd,
                        strokeWidth = 1.6f,
                        pathEffect = dashEffect
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.42f),
                        start = vStart,
                        end = vEnd,
                        strokeWidth = 1.6f,
                        pathEffect = dashEffect
                    )
                }
            }

            // Draw all 6 interactive dots (4 corners + 2 side-edge midpoints)
            handles.forEachIndexed { idx, p ->
                val isCorner = idx in 0..3
                val isActive = idx == activeHandle
                val outerRadius = when {
                    isActive -> 23f
                    isCorner -> 16f
                    else -> 13.5f
                }
                val accent = when {
                    isActive -> secondaryColor
                    isCorner -> primaryColor
                    else -> tertiaryColor
                }
                drawCircle(color = accent.copy(alpha = 0.32f), radius = outerRadius + 8f, center = p)
                drawCircle(color = accent, radius = outerRadius, center = p)
                drawCircle(color = Color.White, radius = if (isActive) 8.5f else 6.5f, center = p)
            }
        }

        // Precision coordinate loupe badge while dragging any of the 6 dots
        if (activeHandle in 0..5) {
            val pt = when (activeHandle) {
                in 0..3 -> safeCorners[activeHandle]
                4 -> NormalizedPoint(
                    (safeCorners[0].x + safeCorners[3].x) * 0.5f,
                    (safeCorners[0].y + safeCorners[3].y) * 0.5f
                )
                else -> NormalizedPoint(
                    (safeCorners[1].x + safeCorners[2].x) * 0.5f,
                    (safeCorners[1].y + safeCorners[2].y) * 0.5f
                )
            }
            Surface(
                color = loupeBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .border(1.5.dp, secondaryColor, RoundedCornerShape(14.dp))
            ) {
                Text(
                    text = "${handleLabels[activeHandle]} • ${(pt.x * 100).toInt()}%, ${(pt.y * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = loupeFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

private fun sixHandleOffsets(corners: List<NormalizedPoint>, rect: Rect): List<Offset> {
    val tl = Offset(rect.left + corners[0].x * rect.width, rect.top + corners[0].y * rect.height)
    val tr = Offset(rect.left + corners[1].x * rect.width, rect.top + corners[1].y * rect.height)
    val br = Offset(rect.left + corners[2].x * rect.width, rect.top + corners[2].y * rect.height)
    val bl = Offset(rect.left + corners[3].x * rect.width, rect.top + corners[3].y * rect.height)
    val lm = Offset((tl.x + bl.x) * 0.5f, (tl.y + bl.y) * 0.5f)
    val rm = Offset((tr.x + br.x) * 0.5f, (tr.y + br.y) * 0.5f)
    return listOf(tl, tr, br, bl, lm, rm)
}

private fun lerpOffset(a: Offset, b: Offset, t: Float): Offset =
    Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
