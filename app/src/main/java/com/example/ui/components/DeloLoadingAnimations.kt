package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloMotionProfile
import kotlin.math.PI
import kotlin.math.sin

private val PlayStoreFastOutSlowIn = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/**
 * Signature Google Play Store-style icon-inside-ring loading & upgrade animation:
 *  - Idle: full-scale app icon with a subtle ambient halo.
 *  - Pending / Indeterminate ([isActive] = true, [progress] = null): icon smoothly shrinks
 *    into a circular well while a variable-sweep Material arc orbits around it.
 *  - Downloading / Upgrading ([isActive] = true, [progress] in 0f..1f): icon stays crisply
 *    framed while a rounded clockwise progress arc fills smoothly on a spring.
 *  - Verifying / Needs Permission ([isWarning] = true): gentle pulsing ring with badge.
 *  - Complete ([isComplete] = true): expanding confirmation pulse, icon springs back to full
 *    size, and a crisp check badge pops in.
 *  - Error ([isError] = true): crisp horizontal spring shake with error ring accent.
 */
@Composable
fun PlayStoreProgressRing(
    progress: Float?,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    isComplete: Boolean = false,
    isWarning: Boolean = false,
    isError: Boolean = false,
    size: Dp = 88.dp,
    strokeWidth: Dp = 4.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.secondary,
    errorColor: Color = MaterialTheme.colorScheme.error,
    badgeIcon: ImageVector? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val surfaceColor = MaterialTheme.colorScheme.surface

    val shrinkIcon = isActive || isWarning
    val iconScale by animateFloatAsState(
        targetValue = if (shrinkIcon) 0.56f else 0.90f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
        label = "ps_icon_scale"
    )
    val iconCorner by animateDpAsState(
        targetValue = if (shrinkIcon) size * 0.5f else size * 0.22f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
        label = "ps_icon_corner"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 240f),
        label = "ps_arc_progress"
    )

    val isIndeterminate = isActive && progress == null

    val burstAnim = remember { Animatable(0f) }
    val shakeAnim = remember { Animatable(0f) }

    LaunchedEffect(isComplete) {
        if (isComplete) {
            burstAnim.snapTo(0f)
            burstAnim.animateTo(1f, animationSpec = tween(680, easing = DeloMotion.SilkEase))
        } else {
            burstAnim.snapTo(0f)
        }
    }

    LaunchedEffect(isError) {
        if (isError) {
            shakeAnim.snapTo(0f)
            for (target in listOf(-8f, 8f, -5f, 5f, -2f, 0f)) {
                shakeAnim.animateTo(target, tween(55, easing = DeloMotion.AppleEase))
            }
        }
    }

    val resolvedBadgeIcon = badgeIcon ?: when {
        isComplete -> Icons.Filled.CheckCircle
        isWarning -> Icons.Filled.Security
        isError -> Icons.Filled.ErrorOutline
        else -> null
    }
    val resolvedBadgeTint = when {
        isError -> errorColor
        isWarning -> secondaryColor
        else -> accentColor
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { translationX = shakeAnim.value },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxR = this.size.minDimension / 2f
            val sw = strokeWidth.toPx()
            val inset = sw / 2f + 2.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            when {
                isActive -> {
                    // Subtle tinted circular backing behind the shrunk icon
                    drawCircle(
                        color = accentColor.copy(alpha = 0.08f),
                        radius = (maxR - inset - sw * 0.5f).coerceAtLeast(1f),
                        center = center
                    )
                    // Play Store ring track
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = sw, cap = StrokeCap.Round)
                    )
                    if (progress == null) {
                        // Rendered cleanly by dedicated child composable below to keep transitions isolated
                    } else {
                        val sweepDeg = (animatedProgress * 360f).coerceIn(8f, 360f)
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(accentColor, secondaryColor, accentColor),
                                center = center
                            ),
                            startAngle = -90f,
                            sweepAngle = sweepDeg,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = sw, cap = StrokeCap.Round)
                        )
                    }
                }

                isWarning -> {
                    drawCircle(
                        color = secondaryColor.copy(alpha = 0.10f),
                        radius = maxR * 0.66f,
                        center = center
                    )
                }

                isComplete -> {
                    val p = burstAnim.value.coerceIn(0f, 1f)
                    if (p > 0f && p < 1f) {
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - p) * 0.45f),
                            radius = maxR * (0.58f + p * 0.42f),
                            center = center,
                            style = Stroke(width = ((1f - p) * 4.dp.toPx() + 1.dp.toPx()))
                        )
                    }
                    drawCircle(
                        color = accentColor.copy(alpha = 0.10f),
                        radius = maxR * 0.78f,
                        center = center
                    )
                }

                isError -> {
                    drawCircle(
                        color = errorColor.copy(alpha = 0.10f),
                        radius = maxR * 0.78f,
                        center = center
                    )
                    drawArc(
                        color = errorColor.copy(alpha = 0.65f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = sw * 0.8f)
                    )
                }

                else -> {
                    // Calm idle ambient glow around the full-size icon
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                            center = center,
                            radius = maxR
                        ),
                        radius = maxR,
                        center = center
                    )
                }
            }
        }

        if (isIndeterminate) {
            PlayStoreIndeterminateArc(
                accentColor = accentColor,
                strokeWidth = strokeWidth,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isWarning) {
            PlayStoreWarningPulseRing(
                secondaryColor = secondaryColor,
                strokeWidth = strokeWidth,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Smoothly morphing icon container (shrinks cleanly into the Play Store ring while active)
        Box(
            modifier = Modifier
                .fillMaxSize(0.76f)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
                .clip(RoundedCornerShape(iconCorner)),
            contentAlignment = Alignment.Center,
            content = content
        )

        // Corner status badge (Complete check / Permission shield / Error)
        AnimatedVisibility(
            visible = resolvedBadgeIcon != null,
            enter = scaleIn(spring(dampingRatio = 0.60f, stiffness = 420f)) + fadeIn(tween(140)),
            exit = scaleOut(tween(120)) + fadeOut(tween(100)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-2).dp, y = (-2).dp)
        ) {
            if (resolvedBadgeIcon != null) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(surfaceColor, CircleShape)
                        .padding(2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = resolvedBadgeIcon,
                        contentDescription = null,
                        tint = resolvedBadgeTint,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

/**
 * Signature DeloCraft architectural loading animation featuring three gently fanning
 * PDF folio sheets inside a luminous rotating ring. Adapts automatically to the active
 * palette and motion feel.
 */
@Composable
fun DeloFolioLoader(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    label: String? = null
) {
    val scheme = MaterialTheme.colorScheme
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
            animation = tween(durationMillis = cycleMs / 2, easing = DeloMotion.BreathEase),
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
                        scheme.primary.copy(alpha = 0.24f * (0.65f + 0.35f * breath)),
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
                color = scheme.outlineVariant.copy(alpha = 0.28f),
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
                    color = scheme.secondary.copy(alpha = 0.55f),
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
                    color = scheme.primary.copy(alpha = 0.78f),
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
                    color = scheme.surfaceContainerHigh,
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
                val bodyColor = Color.White.copy(alpha = 0.28f)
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
 * Play Store-style variable-sweep circular spinner for compact buttons, chips, and inline rows.
 */
@Composable
fun DeloOrbitalSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    accentColor: Color = color.copy(alpha = 0.22f),
    strokeWidth: Dp = 2.2.dp
) {
    val transition = rememberInfiniteTransition(label = "delo_orbital_spinner")
    val spinDeg by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1120, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbital_spin"
    )
    val sweepDeg by transition.animateFloat(
        initialValue = 28f,
        targetValue = 28f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1120
                28f at 0 using PlayStoreFastOutSlowIn
                245f at 560 using PlayStoreFastOutSlowIn
                28f at 1120
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "orbital_sweep"
    )

    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidth.toPx()
        val inset = sw / 2f
        val diam = (this.size.minDimension - sw).coerceAtLeast(1f)

        drawCircle(
            color = accentColor.copy(alpha = 0.24f),
            radius = diam / 2f,
            center = Offset(this.size.width / 2f, this.size.height / 2f),
            style = Stroke(width = sw * 0.85f)
        )

        rotate(spinDeg - 90f) {
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = sweepDeg,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(diam, diam),
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Play Store / Material 3 Expressive rounded progress bar.
 *  - Indeterminate ([progress] = null): smooth expanding/contracting dual-head capsule sweep.
 *  - Determinate ([progress] in 0f..1f): spring-smoothed fill with trailing track gap,
 *    subtle specular glider, and the signature Material 3 end-stop dot.
 */
@Composable
fun DeloShimmerBar(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    height: Dp = 6.dp,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "delo_shimmer_bar")
    val head by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1260
                0f at 0 using PlayStoreFastOutSlowIn
                0.78f at 580 using PlayStoreFastOutSlowIn
                1f at 1260
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "ps_bar_head"
    )
    val tail by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1260
                0f at 0
                0f at 300 using PlayStoreFastOutSlowIn
                1f at 1120
                1f at 1260
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "ps_bar_tail"
    )
    val smoothProgress by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 260f),
        label = "ps_bar_progress"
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

        if (progress == null) {
            drawRoundRect(color = trackColor, size = size, cornerRadius = r)
            val startX = (tail.coerceIn(0f, 1f) * w)
            val endX = (head.coerceIn(0f, 1f) * w)
            val segW = (endX - startX).coerceAtLeast(if (endX > startX) h else 0f)
            if (segW > 0.5f) {
                drawRoundRect(
                    color = scheme.primary,
                    topLeft = Offset(startX, 0f),
                    size = Size(segW.coerceAtMost(w - startX), h),
                    cornerRadius = r
                )
            }
        } else {
            val fillW = (w * smoothProgress).coerceIn(0f, w)
            val gap = (h * 0.9f).coerceAtLeast(3.dp.toPx())
            val trackStart = if (fillW > 0f) (fillW + gap).coerceAtMost(w) else 0f
            val trackW = (w - trackStart).coerceAtLeast(0f)

            if (trackW > 0.5f) {
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(trackStart, 0f),
                    size = Size(trackW, h),
                    cornerRadius = r
                )
            }
            if (fillW > 0.5f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(scheme.primary, scheme.secondary),
                        startX = 0f,
                        endX = w.coerceAtLeast(1f)
                    ),
                    topLeft = Offset.Zero,
                    size = Size(fillW.coerceAtLeast(h.coerceAtMost(w)), h),
                    cornerRadius = r
                )
                // Soft Play Store shimmer pulse gliding across active fill
                val glintX = head * fillW
                val glintW = (fillW * 0.25f).coerceAtLeast(14f)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.36f),
                            Color.Transparent
                        ),
                        startX = glintX - glintW,
                        endX = glintX + glintW
                    ),
                    topLeft = Offset.Zero,
                    size = Size(fillW, h),
                    cornerRadius = r
                )
            }
            // Signature Material 3 Expressive end-stop indicator dot
            if (smoothProgress < 0.99f && w > h * 3f) {
                drawCircle(
                    color = scheme.primary,
                    radius = (h * 0.34f).coerceAtLeast(1.8f),
                    center = Offset(w - h * 0.5f, h * 0.5f)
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
            animation = tween(durationMillis = 1180, easing = DeloMotion.BreathEase),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_line_y"
    )
    val glowPulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = DeloMotion.BreathEase),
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

@Composable
private fun PlayStoreIndeterminateArc(
    accentColor: Color,
    strokeWidth: Dp,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "ps_indeterminate_arc")
    val spinRotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1320, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ps_spin_deg"
    )
    val headSweep by infinite.animateFloat(
        initialValue = 28f,
        targetValue = 28f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1320
                28f at 0 using PlayStoreFastOutSlowIn
                250f at 660 using PlayStoreFastOutSlowIn
                28f at 1320
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "ps_sweep_deg"
    )
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val sw = strokeWidth.toPx()
        val inset = sw / 2f + 2.dp.toPx()
        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
        val topLeft = Offset(inset, inset)
        rotate(degrees = spinRotation - 90f, pivot = center) {
            drawArc(
                color = accentColor,
                startAngle = 0f,
                sweepAngle = headSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun PlayStoreWarningPulseRing(
    secondaryColor: Color,
    strokeWidth: Dp,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "ps_warning_pulse_ring")
    val warnPulse by infinite.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = DeloMotion.BreathEase),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ps_warn_pulse"
    )
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension / 2f
        val sw = strokeWidth.toPx()
        drawCircle(
            color = secondaryColor.copy(alpha = 0.22f),
            radius = (maxR * 0.88f * warnPulse).coerceAtMost(maxR),
            center = center,
            style = Stroke(width = sw * 0.65f)
        )
    }
}
