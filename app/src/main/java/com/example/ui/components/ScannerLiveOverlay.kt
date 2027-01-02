package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.NormalizedPoint
import com.example.engine.DocumentEdgeDetector
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.DeloSuccess
import com.example.ui.theme.LocalReducedGlassEffects
import kotlin.math.hypot

/**
 * Animated live viewfinder document edge-detection overlay rendered directly above
 * CameraX PreviewView. Smoothly tracks the detected quadrilateral, dims the outer
 * background, highlights corners with crisp L-bracket ticks, and runs a gentle
 * optical scan shimmer while locking on.
 */
@Composable
fun LiveDocumentEdgeOverlay(
    corners: List<NormalizedPoint>?,
    imageAspectRatio: Float,
    stabilityProgress: Float,
    isLocked: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val hasQuad = corners != null && corners.size == 4
    val reducedEffects = LocalReducedGlassEffects.current
    val overlayAlpha by animateFloatAsState(
        targetValue = if (hasQuad) 1f else 0f,
        animationSpec = tween(durationMillis = if (reducedEffects) 80 else if (hasQuad) 220 else 300, easing = DeloMotion.SilkEase),
        label = "edge_overlay_alpha"
    )
    val activeColor by animateColorAsState(
        targetValue = when {
            isLocked -> DeloSuccess
            stabilityProgress > 0.45f -> accentColor
            else -> Color.White
        },
        animationSpec = tween(durationMillis = if (reducedEffects) 80 else 200, easing = DeloMotion.SilkEase),
        label = "edge_overlay_color"
    )

    // Keep last valid quad around during fade-out so exit animation never snaps
    val lastValid = remember { arrayOf<List<NormalizedPoint>?>(null) }
    if (hasQuad) lastValid[0] = corners

    // Reuse Path allocations across frames to prevent GC jitter on live camera preview
    val maskPath = remember { Path().apply { fillType = PathFillType.EvenOdd } }
    val quadPath = remember { Path() }
    val tickPath = remember { Path() }
    val glowStroke = remember { Stroke(width = 10f, join = StrokeJoin.Round) }
    val borderStroke = remember { Stroke(width = 3.6f, join = StrokeJoin.Round) }
    val tickStroke = remember { Stroke(width = 8.5f, cap = StrokeCap.Round, join = StrokeJoin.Round) }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val quadNorm = lastValid[0] ?: return@Canvas
            if (overlayAlpha <= 0.01f || quadNorm.size != 4) return@Canvas

            val pts = DocumentEdgeDetector.mapQuadToFillCenter(
                corners = quadNorm,
                imageAspectRatio = imageAspectRatio,
                viewWidth = size.width,
                viewHeight = size.height
            )
            val tl = pts[0]
            val tr = pts[1]
            val br = pts[2]
            val bl = pts[3]

            // Dim area outside the detected document
            maskPath.reset()
            maskPath.fillType = PathFillType.EvenOdd
            maskPath.addRect(Rect(0f, 0f, size.width, size.height))
            maskPath.moveTo(tl.x, tl.y)
            maskPath.lineTo(tr.x, tr.y)
            maskPath.lineTo(br.x, br.y)
            maskPath.lineTo(bl.x, bl.y)
            maskPath.close()
            drawPath(
                path = maskPath,
                color = Color.Black.copy(alpha = (0.34f + 0.12f * stabilityProgress) * overlayAlpha)
            )

            quadPath.reset()
            quadPath.moveTo(tl.x, tl.y)
            quadPath.lineTo(tr.x, tr.y)
            quadPath.lineTo(br.x, br.y)
            quadPath.lineTo(bl.x, bl.y)
            quadPath.close()

            // Translucent fill tint inside the detected page
            drawPath(
                path = quadPath,
                color = activeColor.copy(alpha = (0.09f + 0.08f * stabilityProgress) * overlayAlpha)
            )

            // Soft outer glow + crisp quad border
            drawPath(
                path = quadPath,
                color = activeColor.copy(alpha = 0.28f * overlayAlpha),
                style = glowStroke
            )
            drawPath(
                path = quadPath,
                color = activeColor.copy(alpha = 0.94f * overlayAlpha),
                style = borderStroke
            )

            // Crisp L-shaped optical corner ticks at each vertex
            val tickLen = (minOf(size.width, size.height) * 0.06f).coerceIn(22f, 44f)
            for (i in 0 until 4) {
                val curr = pts[i]
                val prev = pts[(i + 3) % 4]
                val next = pts[(i + 1) % 4]
                val dirPrev = normalizeVec(prev - curr)
                val dirNext = normalizeVec(next - curr)
                tickPath.reset()
                tickPath.moveTo(curr.x + dirPrev.x * tickLen, curr.y + dirPrev.y * tickLen)
                tickPath.lineTo(curr.x, curr.y)
                tickPath.lineTo(curr.x + dirNext.x * tickLen, curr.y + dirNext.y * tickLen)
                drawPath(
                    path = tickPath,
                    color = activeColor.copy(alpha = overlayAlpha),
                    style = tickStroke
                )
            }
        }

        if (!reducedEffects && hasQuad && stabilityProgress > 0.2f) {
            if (corners.size == 4) {
                LiveScanShimmerLine(
                    corners = corners,
                    imageAspectRatio = imageAspectRatio,
                    activeColor = activeColor,
                    overlayAlpha = overlayAlpha
                )
            }
        }
    }
}

@Composable
private fun LiveScanShimmerLine(
    corners: List<NormalizedPoint>,
    imageAspectRatio: Float,
    activeColor: Color,
    overlayAlpha: Float
) {
    val scanTransition = rememberInfiniteTransition(label = "edge_scan_shimmer")
    val shimmerT by scanTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1520, easing = DeloMotion.BreathEase),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_shimmer_t"
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (overlayAlpha <= 0.01f || corners.size != 4) return@Canvas
        val pts = DocumentEdgeDetector.mapQuadToFillCenter(
            corners = corners,
            imageAspectRatio = imageAspectRatio,
            viewWidth = size.width,
            viewHeight = size.height
        )
        val tl = pts[0]
        val tr = pts[1]
        val br = pts[2]
        val bl = pts[3]
        val lPt = Offset(tl.x + (bl.x - tl.x) * shimmerT, tl.y + (bl.y - tl.y) * shimmerT)
        val rPt = Offset(tr.x + (br.x - tr.x) * shimmerT, tr.y + (br.y - tr.y) * shimmerT)
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    activeColor.copy(alpha = 0.65f * overlayAlpha),
                    Color.Transparent
                ),
                start = lPt,
                end = rPt
            ),
            start = lPt,
            end = rPt,
            strokeWidth = 3.5f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Subtle 3×3 alignment grid and corner framing brackets shown when no live document quad
 * is locked or when the user enables the alignment guide.
 */
@Composable
fun ScannerRuleOfThirdsGrid(
    showIdleFrame: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val thirdW = size.width / 3f
        val thirdH = size.height / 3f
        val gridColor = Color.White.copy(alpha = 0.22f)
        for (i in 1..2) {
            drawLine(gridColor, Offset(thirdW * i, 0f), Offset(thirdW * i, size.height), strokeWidth = 1.25f)
            drawLine(gridColor, Offset(0f, thirdH * i), Offset(size.width, thirdH * i), strokeWidth = 1.25f)
        }
        if (showIdleFrame) {
            val padX = size.width * 0.11f
            val padY = size.height * 0.19f
            val l = padX
            val r = size.width - padX
            val t = padY
            val b = size.height - padY
            val tick = minOf(size.width, size.height) * 0.08f
            val bracketColor = accentColor.copy(alpha = 0.8f)
            val corners = listOf(
                Triple(Offset(l, t + tick), Offset(l, t), Offset(l + tick, t)),
                Triple(Offset(r - tick, t), Offset(r, t), Offset(r, t + tick)),
                Triple(Offset(r, b - tick), Offset(r, b), Offset(r - tick, b)),
                Triple(Offset(l + tick, b), Offset(l, b), Offset(l, b - tick))
            )
            corners.forEach { (a, p, c) ->
                val path = Path().apply {
                    moveTo(a.x, a.y)
                    lineTo(p.x, p.y)
                    lineTo(c.x, c.y)
                }
                drawPath(path, bracketColor, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/**
 * Animated optical tap-to-focus reticle ring.
 */
@Composable
fun TapFocusRing(
    focusPoint: Offset?,
    focusEventId: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val scale = remember { Animatable(1.45f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(focusEventId) {
        if (focusPoint == null || focusEventId == 0) return@LaunchedEffect
        scale.snapTo(1.5f)
        alpha.snapTo(1f)
        scale.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 420f))
        alpha.animateTo(0f, tween(durationMillis = 520, delayMillis = 360, easing = LinearEasing))
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val pt = focusPoint ?: return@Canvas
        if (alpha.value <= 0.01f) return@Canvas
        val r = 34.dp.toPx() * scale.value
        val c = accentColor.copy(alpha = alpha.value)
        drawCircle(color = c, radius = r, center = pt, style = Stroke(width = 2.2.dp.toPx()))
        drawCircle(color = c.copy(alpha = alpha.value * 0.55f), radius = 3.5.dp.toPx(), center = pt)
    }
}

/**
 * Precision shutter button with a live circular auto-capture lock progress ring.
 */
@Composable
fun ScannerShutterButton(
    onClick: () -> Unit,
    autoProgress: Float,
    isAutoMode: Boolean,
    isCapturing: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val smoothProgress by animateFloatAsState(
        targetValue = if (isAutoMode) autoProgress.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = 150, easing = LinearEasing),
        label = "shutter_auto_progress"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isCapturing) 0.89f else 1f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 520f),
        label = "shutter_press_scale"
    )
    val ringColor by animateColorAsState(
        targetValue = if (smoothProgress >= 0.96f) DeloSuccess else accentColor,
        animationSpec = tween(200, easing = DeloMotion.SilkEase),
        label = "shutter_ring_color"
    )

    Box(
        modifier = modifier
            .size(84.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = 4.2.dp.toPx()
            val inset = strokeW / 2f
            val arcSize = Size(size.width - strokeW, size.height - strokeW)
            drawArc(
                color = Color.White.copy(alpha = 0.35f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeW)
            )
            if (smoothProgress > 0.01f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * smoothProgress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeW + 1.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Surface(
            onClick = onClick,
            enabled = !isCapturing,
            shape = CircleShape,
            color = Color.White,
            modifier = Modifier
                .size(66.dp)
                .testTag("camera_shutter_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = "Capture document",
                    tint = Color(0xFF1A2029),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

private fun normalizeVec(v: Offset): Offset {
    val len = hypot(v.x, v.y).coerceAtLeast(1e-4f)
    return Offset(v.x / len, v.y / len)
}
