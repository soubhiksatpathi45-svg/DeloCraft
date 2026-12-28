package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalDeloMotionProfile
import kotlin.math.PI
import kotlin.math.sin

/**
 * Signature DeloCraft architectural loading animation featuring three gently fanning
 * PDF folio sheets inside a luminous rotating ring. Adapts automatically to the active
 * palette, light/dark polarity, and motion feel.
 */
@Composable
fun DeloFolioLoader(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    label: String? = null
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = LocalDeloDarkTheme.current
    val motion = LocalDeloMotionProfile.current
    val cycleMs = (motion.sheetCascadeDurationMs * 3.1f).toInt().coerceIn(1200, 2400)

    val transition = rememberInfiniteTransition(label = "delo_folio_loader")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "folio_phase"
    )
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs / 2, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "folio_breath"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val orbitR = minDim * 0.45f
            val strokeW = (minDim * 0.042f).coerceAtLeast(2f)

            // Subtle ambient radial halo behind the folio stack
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        scheme.primary.copy(alpha = (if (isDark) 0.24f else 0.14f) * (0.65f + 0.35f * breath)),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.52f
                ),
                radius = minDim * 0.52f,
                center = center
            )

            // Track ring
            drawCircle(
                color = scheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.36f),
                radius = orbitR,
                center = center,
                style = Stroke(width = strokeW * 0.65f)
            )

            // Sweeping primary orbital arc
            val sweepAngle = 360f * phase
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        scheme.primary.copy(alpha = 0.65f),
                        scheme.tertiary,
                        Color.Transparent
                    ),
                    center = center
                ),
                startAngle = sweepAngle,
                sweepAngle = 210f,
                useCenter = false,
                topLeft = Offset(center.x - orbitR, center.y - orbitR),
                size = Size(orbitR * 2f, orbitR * 2f),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Three fanning miniature PDF sheets
            val sheetW = minDim * 0.34f
            val sheetH = minDim * 0.44f
            val corner = CornerRadius(minDim * 0.055f, minDim * 0.055f)
            val fan = sin(phase * 2f * PI.toFloat())
            val lift = (0.5f + 0.5f * breath) * minDim * 0.03f

            // Back sheet
            withTransform({
                rotate(degrees = -7f - fan * 9f, pivot = center)
                translate(left = -minDim * 0.06f - fan * minDim * 0.04f, top = minDim * 0.02f)
            }) {
                val tl = Offset(center.x - sheetW / 2f, center.y - sheetH / 2f)
                drawRoundRect(
                    color = scheme.secondary.copy(alpha = if (isDark) 0.55f else 0.68f),
                    topLeft = tl,
                    size = Size(sheetW, sheetH),
                    cornerRadius = corner
                )
            }

            // Middle sheet
            withTransform({
                rotate(degrees = 6f + fan * 9f, pivot = center)
                translate(left = minDim * 0.05f + fan * minDim * 0.04f, top = minDim * 0.01f)
            }) {
                val tl = Offset(center.x - sheetW / 2f, center.y - sheetH / 2f)
                drawRoundRect(
                    color = scheme.primary.copy(alpha = if (isDark) 0.78f else 0.84f),
                    topLeft = tl,
                    size = Size(sheetW, sheetH),
                    cornerRadius = corner
                )
            }

            // Front cover sheet with animated ink rules
            withTransform({
                translate(left = 0f, top = -lift)
            }) {
                val tl = Offset(center.x - sheetW / 2f, center.y - sheetH / 2f)
                drawRoundRect(
                    color = if (isDark) scheme.surfaceContainerHigh else Color(0xFFFFFFFF),
                    topLeft = tl,
                    size = Size(sheetW, sheetH),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = scheme.tertiary.copy(alpha = 0.80f),
                    topLeft = tl,
                    size = Size(sheetW, sheetH),
                    cornerRadius = corner,
                    style = Stroke(width = (minDim * 0.022f).coerceAtLeast(1.2f))
                )

                val padX = sheetW * 0.2f
                val maxLineW = sheetW - padX * 2f
                val lineStroke = (minDim * 0.028f).coerceAtLeast(1.6f)
                val lineProgress = 0.35f + 0.65f * breath

                // Header accent bar
                drawLine(
                    color = scheme.tertiary,
                    start = Offset(tl.x + padX, tl.y + sheetH * 0.28f),
                    end = Offset(tl.x + padX + maxLineW * lineProgress, tl.y + sheetH * 0.28f),
                    strokeWidth = lineStroke * 1.15f,
                    cap = StrokeCap.Round
                )
                // Document body lines
                val bodyColor = (if (isDark) Color.White else scheme.onSurface).copy(alpha = 0.28f)
                drawLine(
                    color = bodyColor,
                    start = Offset(tl.x + padX, tl.y + sheetH * 0.50f),
                    end = Offset(tl.x + padX + maxLineW, tl.y + sheetH * 0.50f),
                    strokeWidth = lineStroke * 0.85f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = bodyColor,
                    start = Offset(tl.x + padX, tl.y + sheetH * 0.67f),
                    end = Offset(tl.x + padX + maxLineW * 0.72f, tl.y + sheetH * 0.67f),
                    strokeWidth = lineStroke * 0.85f,
                    cap = StrokeCap.Round
                )
            }
        }

        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Sleek dual-arc counter-rotating orbital spinner for compact buttons, chips, and inline rows.
 */
@Composable
fun DeloOrbitalSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    accentColor: Color = color.copy(alpha = 0.42f),
    strokeWidth: Dp = 2.2.dp
) {
    val transition = rememberInfiniteTransition(label = "delo_orbital_spinner")
    val outerAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbital_outer"
    )
    val innerAngle by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbital_inner"
    )

    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidth.toPx()
        val inset = sw / 2f
        val outerDiam = (this.size.minDimension - sw).coerceAtLeast(1f)
        val innerDiam = (outerDiam * 0.56f).coerceAtLeast(1f)
        val innerOffset = (this.size.minDimension - innerDiam) / 2f

        // Subtle track ring
        drawCircle(
            color = color.copy(alpha = 0.14f),
            radius = outerDiam / 2f,
            center = Offset(this.size.width / 2f, this.size.height / 2f),
            style = Stroke(width = sw * 0.7f)
        )

        rotate(outerAngle) {
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = 115f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(outerDiam, outerDiam),
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
            drawArc(
                color = color.copy(alpha = 0.65f),
                startAngle = 180f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(outerDiam, outerDiam),
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }

        rotate(innerAngle) {
            drawArc(
                color = accentColor,
                startAngle = 45f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = Offset(innerOffset, innerOffset),
                size = Size(innerDiam, innerDiam),
                style = Stroke(width = (sw * 0.78f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Flowing tri-color metallic gradient progress bar. Pass [progress] = null for an
 * indeterminate luminous sweep, or a value in 0f..1f for a smooth spring-animated fill.
 */
@Composable
fun DeloShimmerBar(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    height: Dp = 5.dp,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "delo_shimmer_bar")
    val sweep by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_sweep"
    )
    val smoothProgress by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 200, easing = DeloMotion.SilkEase),
        label = "shimmer_progress"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(percent = 50))
    ) {
        val h = size.height
        val w = size.width
        val r = CornerRadius(h / 2f, h / 2f)

        // Track
        drawRoundRect(color = trackColor, size = size, cornerRadius = r)

        if (progress == null) {
            val bandW = w * 0.42f
            val left = sweep * w - bandW / 2f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        scheme.primary.copy(alpha = 0.85f),
                        scheme.tertiary,
                        scheme.secondary.copy(alpha = 0.75f),
                        Color.Transparent
                    ),
                    startX = left,
                    endX = left + bandW
                ),
                topLeft = Offset(0f, 0f),
                size = size,
                cornerRadius = r
            )
        } else {
            val fillW = (w * smoothProgress).coerceIn(0f, w)
            if (fillW > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(scheme.primary, scheme.tertiary, scheme.secondary),
                        startX = 0f,
                        endX = w.coerceAtLeast(1f)
                    ),
                    size = Size(fillW, h),
                    cornerRadius = r
                )
                // Specular highlight shimmer riding across the filled portion
                val glintX = sweep * fillW
                val glintW = (fillW * 0.28f).coerceAtLeast(16f)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.48f),
                            Color.Transparent
                        ),
                        startX = glintX - glintW,
                        endX = glintX + glintW
                    ),
                    size = Size(fillW, h),
                    cornerRadius = r
                )
            }
        }
    }
}

/**
 * Optical laser-scan overlay displayed over the logo preview while background removal runs.
 */
@Composable
fun DeloBgRemovalScanner(
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "bg_removal_scanner")
    val scanY by transition.animateFloat(
        initialValue = 0.06f,
        targetValue = 0.94f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_line_y"
    )
    val glowPulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_glow"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val y = h * scanY

        // Soft tinted veil
        drawRect(color = scheme.surface.copy(alpha = 0.42f))

        // Trailing optical beam behind scan line
        val bandH = h * 0.20f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    scheme.tertiary.copy(alpha = 0.28f * glowPulse),
                    scheme.primary.copy(alpha = 0.42f * glowPulse)
                ),
                startY = (y - bandH).coerceAtLeast(0f),
                endY = y
            ),
            topLeft = Offset(0f, (y - bandH).coerceAtLeast(0f)),
            size = Size(w, bandH.coerceAtMost(y))
        )

        // Crisp glowing laser beam
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    scheme.tertiary,
                    Color.White,
                    scheme.primary,
                    Color.Transparent
                )
            ),
            start = Offset(0f, y),
            end = Offset(w, y),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Corner framing brackets for optical precision feel
        val bracket = (minOf(w, h) * 0.14f).coerceAtLeast(10f)
        val stroke = 2.2.dp.toPx()
        val bracketColor = scheme.tertiary.copy(alpha = 0.85f * glowPulse)
        val pad = 8.dp.toPx()
        // Top-left
        drawLine(bracketColor, Offset(pad, pad), Offset(pad + bracket, pad), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(pad, pad), Offset(pad, pad + bracket), stroke, StrokeCap.Round)
        // Top-right
        drawLine(bracketColor, Offset(w - pad, pad), Offset(w - pad - bracket, pad), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(w - pad, pad), Offset(w - pad, pad + bracket), stroke, StrokeCap.Round)
        // Bottom-left
        drawLine(bracketColor, Offset(pad, h - pad), Offset(pad + bracket, h - pad), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(pad, h - pad), Offset(pad, h - pad - bracket), stroke, StrokeCap.Round)
        // Bottom-right
        drawLine(bracketColor, Offset(w - pad, h - pad), Offset(w - pad - bracket, h - pad), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(w - pad, h - pad), Offset(w - pad, h - pad - bracket), stroke, StrokeCap.Round)

        // Subtle sparkle dots along the scan line
        val sparklePositions = listOf(0.24f, 0.52f, 0.78f)
        sparklePositions.forEachIndexed { idx, frac ->
            val r = (2.2.dp.toPx() + (idx % 2) * 1.1.dp.toPx()) * glowPulse
            drawCircle(
                color = if (idx == 1) Color.White else scheme.tertiary,
                radius = r,
                center = Offset(w * frac, y)
            )
        }
    }
}
