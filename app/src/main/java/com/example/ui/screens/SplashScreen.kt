package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.DeloCraftBlueprintLogoAnimated
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.theme.DeloCrimson
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.DeloSapphire
import com.example.ui.theme.DeloSapphireLight
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalReducedGlassEffects
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Precision optical deceleration curves
private val KineticOut = CubicBezierEasing(0.14f, 1f, 0.28f, 1f)
private val CrispSnap = CubicBezierEasing(0.20f, 1f, 0.34f, 1f)

/**
 * Brand-new "Magnetic Prism Shutter" 120fps intro animation for DeloCraft.
 *
 * Strictly zero-recomposition during playback:
 * - Every Animatable is read ONLY inside `graphicsLayer`, `drawBehind`, or `Canvas` lambdas.
 * - Pre-allocated paths/brushes in [DeloCraftBlueprintLogoAnimated] avoid per-frame GC pauses.
 * - Budget/Lite mode skips ambient bloom, dual orbital arcs, 3D perspective tilt, and sheen clip
 *   so 2–4 GB RAM devices hit buttery-smooth frame pacing with minimal GPU overdraw.
 */
@Composable
fun SplashScreen(
    splashDurationMs: Long = 980L,
    onFinished: () -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current

    // 1. Center horizontal aperture flash line
    val beamProgress = remember { Animatable(0f) }
    val beamAlpha = remember { Animatable(0f) }

    // 2. Hero squircle kinetic 3D swing + paperclip impact pulse
    val heroScale = remember { Animatable(0.56f) }
    val heroPulse = remember { Animatable(1f) }
    val heroAlpha = remember { Animatable(0f) }
    val heroRotZ = remember { Animatable(if (reducedEffects) -4f else -9f) }
    val heroRotY = remember { Animatable(if (reducedEffects) 0f else -20f) }
    val heroLiftY = remember { Animatable(18f) }

    // 3. Counter-rotating precision orbital arcs (flagship/balanced)
    val arcProgress = remember { Animatable(0f) }
    val arcAlpha = remember { Animatable(0f) }
    val auraAlpha = remember { Animatable(0f) }

    // 4. Layered blueprint mark drivers (lambda-read -> zero recomposition!)
    val enclosure = remember { Animatable(0f) }
    val rearSheet = remember { Animatable(0f) }
    val frontSheet = remember { Animatable(0f) }
    val lines = remember { Animatable(0f) }
    val paperclip = remember { Animatable(0f) }
    val sheen = remember { Animatable(-0.25f) }

    // 5. Kinetic wordmark, accent bar, and minimal subtitle
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkY = remember { Animatable(20f) }
    val wordmarkScale = remember { Animatable(0.94f) }
    val barExpand = remember { Animatable(0f) }
    val subAlpha = remember { Animatable(0f) }
    val subY = remember { Animatable(10f) }

    // 6. Seamless lift-forward handoff straight into NavHost exitTransition
    val handoffScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (reducedEffects) {
            // Fast, crisp, ultra-light path locked for budget devices
            launch {
                beamAlpha.animateTo(1f, tween(80))
                beamProgress.animateTo(1f, tween(220, easing = KineticOut))
                beamAlpha.animateTo(0f, tween(140, easing = CrispSnap))
            }
            launch { heroAlpha.animateTo(1f, tween(170, easing = CrispSnap)) }
            launch { heroScale.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 360f)) }
            launch { heroRotZ.animateTo(0f, tween(260, easing = KineticOut)) }
            launch { heroLiftY.animateTo(0f, tween(260, easing = KineticOut)) }

            launch { enclosure.animateTo(1f, tween(170, easing = CrispSnap)) }
            launch {
                delay(45)
                rearSheet.animateTo(1f, tween(200, easing = KineticOut))
            }
            launch {
                delay(85)
                frontSheet.animateTo(1f, tween(210, easing = KineticOut))
            }
            launch {
                delay(145)
                lines.animateTo(1f, tween(210, easing = CrispSnap))
            }
            launch {
                delay(190)
                paperclip.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 380f))
            }

            launch {
                delay(170)
                wordmarkAlpha.animateTo(1f, tween(200, easing = CrispSnap))
            }
            launch {
                delay(170)
                wordmarkY.animateTo(0f, tween(250, easing = KineticOut))
            }
            launch {
                delay(170)
                wordmarkScale.animateTo(1f, tween(250, easing = KineticOut))
            }
            launch {
                delay(240)
                barExpand.animateTo(1f, tween(240, easing = KineticOut))
            }
            launch {
                delay(270)
                subAlpha.animateTo(1f, tween(190, easing = CrispSnap))
            }
            launch {
                delay(270)
                subY.animateTo(0f, tween(220, easing = KineticOut))
            }

            delay(splashDurationMs.coerceIn(560L, 760L))
            handoffScale.animateTo(1.03f, tween(70, easing = KineticOut))
            onFinished()
        } else {
            // Full 120fps "Magnetic Prism Shutter" choreography
            launch {
                beamAlpha.animateTo(1f, tween(70))
                beamProgress.animateTo(1f, tween(280, easing = KineticOut))
                beamAlpha.animateTo(0f, tween(220, easing = CrispSnap))
            }
            launch { auraAlpha.animateTo(1f, tween(460, easing = KineticOut)) }
            launch { heroAlpha.animateTo(1f, tween(200, easing = CrispSnap)) }
            launch {
                heroScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 270f)
                )
            }
            launch {
                heroRotZ.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 240f)
                )
            }
            launch {
                heroRotY.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(520, easing = KineticOut)
                )
            }
            launch {
                heroLiftY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 260f)
                )
            }

            // Counter-rotating shutter arcs tighten and dissolve crisply
            launch {
                delay(40)
                arcAlpha.animateTo(1f, tween(140, easing = CrispSnap))
                arcProgress.animateTo(1f, tween(640, easing = KineticOut))
            }
            launch {
                delay(460)
                arcAlpha.animateTo(0f, tween(220, easing = CrispSnap))
            }

            // Staggered blueprint mark unfold
            launch { enclosure.animateTo(1f, tween(210, easing = KineticOut)) }
            launch {
                delay(55)
                rearSheet.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 290f))
            }
            launch {
                delay(110)
                frontSheet.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 280f))
            }
            launch {
                delay(210)
                lines.animateTo(1f, tween(280, easing = CrispSnap))
            }
            launch {
                delay(275)
                paperclip.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.70f, stiffness = 340f)
                )
            }
            // Subtle tactile micro-pulse right when the paperclip locks onto the corner
            launch {
                delay(330)
                heroPulse.animateTo(1.045f, tween(110, easing = KineticOut))
                heroPulse.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 360f))
            }

            // Single diagonal liquid-glass sheen sweep
            launch {
                delay(360)
                sheen.animateTo(1.22f, tween(460, easing = DeloMotion.AppleEase))
            }

            // Wordmark, signature color bar, and clean tagline
            launch {
                delay(250)
                wordmarkAlpha.animateTo(1f, tween(270, easing = CrispSnap))
            }
            launch {
                delay(250)
                wordmarkY.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 280f))
            }
            launch {
                delay(250)
                wordmarkScale.animateTo(1f, tween(340, easing = KineticOut))
            }
            launch {
                delay(360)
                barExpand.animateTo(1f, tween(320, easing = KineticOut))
            }
            launch {
                delay(410)
                subAlpha.animateTo(1f, tween(250, easing = CrispSnap))
            }
            launch {
                delay(410)
                subY.animateTo(0f, tween(300, easing = KineticOut))
            }

            val holdMs = splashDurationMs.coerceIn(820L, 1140L)
            delay(holdMs)

            handoffScale.animateTo(1.04f, tween(85, easing = KineticOut))
            onFinished()
        }
    }

    val beamBrush = remember(isDark) {
        Brush.horizontalGradient(
            colors = if (isDark) {
                listOf(Color.Transparent, DeloSapphireLight, Color.White, DeloCrimson, Color.Transparent)
            } else {
                listOf(Color.Transparent, DeloSapphire, Color(0xFF1D4ED8), DeloCrimson, Color.Transparent)
            }
        )
    }
    val accentBarBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(DeloSapphire, DeloSapphireLight, DeloCrimson)
        )
    }
    val auraBrush = remember(isDark) {
        Brush.radialGradient(
            colors = listOf(
                DeloSapphire.copy(alpha = if (isDark) 0.30f else 0.14f),
                DeloCrimson.copy(alpha = if (isDark) 0.08f else 0.04f),
                Color.Transparent
            )
        )
    }
    val primaryArcColor = if (isDark) Color(0xFF9EBAFF) else Color(0xFF2554D9)
    val secondaryArcColor = if (isDark) Color(0xFFFF6D8A) else Color(0xFFC62828)
    val arcStroke = remember { Stroke(width = 6f, cap = StrokeCap.Round) }
    val fineArcStroke = remember { Stroke(width = 3.5f, cap = StrokeCap.Round) }

    LiquidGlassBackdrop(contentAlignment = Alignment.Center) {
        // Full-bleed ambient glow + opening aperture flash beam (draw-phase only)
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (!reducedEffects) {
                val aAlpha = auraAlpha.value
                if (aAlpha > 0.01f) {
                    drawCircle(
                        brush = auraBrush,
                        radius = size.minDimension * 0.50f,
                        center = Offset(size.width * 0.5f, size.height * 0.45f),
                        alpha = aAlpha
                    )
                }
            }

            val bAlpha = beamAlpha.value
            if (bAlpha > 0.01f) {
                val bw = size.width * 0.86f * beamProgress.value
                val bh = 3.dp.toPx() * (1f - 0.55f * beamProgress.value)
                drawRoundRect(
                    brush = beamBrush,
                    topLeft = Offset((size.width - bw) * 0.5f, size.height * 0.45f - bh * 0.5f),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(bh, bh),
                    alpha = bAlpha * 0.9f
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(24.dp)
                .graphicsLayer {
                    val s = heroScale.value * heroPulse.value * handoffScale.value
                    scaleX = s
                    scaleY = s
                    translationY = heroLiftY.value * density
                    rotationZ = heroRotZ.value
                    if (!reducedEffects) {
                        rotationY = heroRotY.value
                        cameraDistance = 18f * density
                    }
                    alpha = heroAlpha.value
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(196.dp)
                    .drawBehind {
                        if (!reducedEffects) {
                            val aa = arcAlpha.value
                            if (aa > 0.01f) {
                                val p = arcProgress.value
                                val outerR = size.minDimension * (0.48f - 0.06f * p)
                                val innerR = outerR - 10.dp.toPx()
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.5f
                                val outerSweep = 68f + 56f * p
                                val innerSweep = 48f + 42f * p

                                // Primary sapphire shutter arc (clockwise)
                                drawArc(
                                    color = primaryArcColor.copy(alpha = 0.72f * aa),
                                    startAngle = -140f + 160f * p,
                                    sweepAngle = outerSweep,
                                    useCenter = false,
                                    topLeft = Offset(cx - outerR, cy - outerR),
                                    size = Size(outerR * 2f, outerR * 2f),
                                    style = arcStroke
                                )
                                // Counter-arc (crimson accent, counter-clockwise)
                                drawArc(
                                    color = secondaryArcColor.copy(alpha = 0.65f * aa),
                                    startAngle = 45f - 150f * p,
                                    sweepAngle = innerSweep,
                                    useCenter = false,
                                    topLeft = Offset(cx - innerR, cy - innerR),
                                    size = Size(innerR * 2f, innerR * 2f),
                                    style = fineArcStroke
                                )
                            }
                        }
                    }
            ) {
                DeloCraftBlueprintLogoAnimated(
                    modifier = Modifier.size(124.dp),
                    contentDescription = "DeloCraft logo",
                    enclosureProgress = { enclosure.value },
                    rearSheetProgress = { rearSheet.value },
                    frontSheetProgress = { frontSheet.value },
                    linesProgress = { lines.value },
                    paperclipProgress = { paperclip.value },
                    sheenProgress = { if (reducedEffects) -1f else sheen.value },
                    simplified = reducedEffects
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(id = R.string.app_name),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 34.sp,
                    letterSpacing = (-0.6).sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer {
                    alpha = wordmarkAlpha.value
                    translationY = wordmarkY.value * density
                    scaleX = wordmarkScale.value
                    scaleY = wordmarkScale.value
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Expanding signature hairline bar
            Box(
                modifier = Modifier
                    .width(58.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .graphicsLayer {
                        scaleX = barExpand.value
                        alpha = barExpand.value
                    }
                    .drawBehind {
                        drawRect(brush = accentBarBrush)
                    }
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Offline PDF tools",
                style = MaterialTheme.typography.labelLarge.copy(
                    letterSpacing = 0.2.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer {
                    alpha = subAlpha.value
                    translationY = subY.value * density
                }
            )
        }
    }
}
