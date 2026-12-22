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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.DeloCraftBlueprintLogo
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.theme.DeloCrimson
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.DeloSapphire
import com.example.ui.theme.DeloSapphireLight
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalReducedGlassEffects
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Precision Apple keynote optical deceleration curves
private val AppleSilkOut = CubicBezierEasing(0.16f, 1f, 0.30f, 1f)
private val AppleReveal = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Brand-new Apple-style, GPU-composited 120fps intro animation for DeloCraft.
 *
 * Key engineering choices for silky frame pacing:
 * - Zero blank-frame double-exit flash: holds final crisp state while NavHost executes
 *   the synchronized SilkEase optical cross-zoom into Home / PermissionGate.
 * - Draw/Layer-phase animation reads (`graphicsLayer`, `drawBehind`, `Canvas`) keep
 *   per-frame allocations minimal and avoid unnecessary layout passes.
 * - Gracefully simplifies optical blooms on budget devices while staying razor sharp.
 */
@Composable
fun SplashScreen(
    splashDurationMs: Long = 980L,
    onFinished: () -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current

    // Optical container choreography
    val heroScale = remember { Animatable(0.76f) }
    val heroTranslateY = remember { Animatable(24f) }
    val heroTiltX = remember { Animatable(if (reducedEffects) 0f else 10f) }
    val heroAlpha = remember { Animatable(0f) }

    // Ambient glass halo & precision optical shockwave ring
    val auraAlpha = remember { Animatable(0f) }
    val auraExpand = remember { Animatable(0.65f) }
    val ringProgress = remember { Animatable(0f) }

    // Layered blueprint mark reveal
    val enclosure = remember { Animatable(0f) }
    val rearSheet = remember { Animatable(0f) }
    val frontSheet = remember { Animatable(0f) }
    val lines = remember { Animatable(0f) }
    val paperclip = remember { Animatable(0f) }
    val sheen = remember { Animatable(-0.3f) }

    // Apple-style wordmark & badge resolve
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkY = remember { Animatable(18f) }
    val badgeAlpha = remember { Animatable(0f) }
    val badgeY = remember { Animatable(12f) }

    // Subtle lift-forward cue synchronized with NavHost's SilkEase exitTransition
    val handoffScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (reducedEffects) {
            launch { heroAlpha.animateTo(1f, tween(200, easing = AppleReveal)) }
            launch { heroScale.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 280f)) }
            launch { heroTranslateY.animateTo(0f, tween(260, easing = AppleSilkOut)) }
            launch { enclosure.animateTo(1f, tween(200, easing = AppleReveal)) }
            launch { rearSheet.animateTo(1f, tween(240, easing = AppleReveal)) }
            launch { frontSheet.animateTo(1f, tween(260, easing = AppleReveal)) }
            launch { lines.animateTo(1f, tween(260, easing = AppleReveal)) }
            launch { paperclip.animateTo(1f, tween(280, easing = AppleReveal)) }
            launch {
                delay(140)
                wordmarkAlpha.animateTo(1f, tween(240, easing = AppleReveal))
            }
            launch {
                delay(140)
                wordmarkY.animateTo(0f, tween(280, easing = AppleSilkOut))
            }
            launch {
                delay(220)
                badgeAlpha.animateTo(1f, tween(220, easing = AppleReveal))
            }
            launch {
                delay(220)
                badgeY.animateTo(0f, tween(260, easing = AppleSilkOut))
            }
            delay(splashDurationMs.coerceIn(480L, 680L))
            onFinished()
        } else {
            // Stage 1: Optical light field breathes awake & squircle launches on critically damped spring
            launch { auraAlpha.animateTo(1f, tween(520, easing = AppleSilkOut)) }
            launch { auraExpand.animateTo(1f, tween(680, easing = AppleSilkOut)) }
            launch { heroAlpha.animateTo(1f, tween(260, easing = AppleReveal)) }
            launch {
                heroScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 230f)
                )
            }
            launch {
                heroTranslateY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.90f, stiffness = 250f)
                )
            }
            launch {
                heroTiltX.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(520, easing = AppleSilkOut)
                )
            }

            // Stage 2: Precision refraction ring pulses outward
            launch {
                delay(70)
                ringProgress.animateTo(1f, tween(680, easing = AppleSilkOut))
            }

            // Stage 3: Blueprint layers unfold harmoniously inside the glass enclosure
            launch { enclosure.animateTo(1f, tween(260, easing = AppleSilkOut)) }
            launch {
                delay(65)
                rearSheet.animateTo(1f, tween(340, easing = AppleSilkOut))
            }
            launch {
                delay(120)
                frontSheet.animateTo(1f, tween(360, easing = AppleSilkOut))
            }
            launch {
                delay(215)
                lines.animateTo(1f, tween(310, easing = AppleReveal))
            }
            launch {
                delay(270)
                paperclip.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 290f)
                )
            }

            // Stage 4: Wordmark & offline pill glide smoothly into optical focus
            launch {
                delay(260)
                wordmarkAlpha.animateTo(1f, tween(320, easing = AppleReveal))
            }
            launch {
                delay(260)
                wordmarkY.animateTo(0f, tween(420, easing = AppleSilkOut))
            }
            launch {
                delay(370)
                badgeAlpha.animateTo(1f, tween(280, easing = AppleReveal))
            }
            launch {
                delay(370)
                badgeY.animateTo(0f, tween(360, easing = AppleSilkOut))
            }

            // Stage 5: Liquid-glass specular sheen glides across the settled squircle
            launch {
                delay(390)
                sheen.animateTo(1.25f, tween(460, easing = DeloMotion.AppleEase))
            }

            val holdMs = splashDurationMs.coerceIn(760L, 1120L)
            delay(holdMs)

            // Stage 6: Begin subtle forward optical lift directly into NavHost cross-zoom (no blank frame!)
            handoffScale.animateTo(1.028f, tween(90, easing = AppleSilkOut))
            onFinished()
        }
    }

    val coreAuraBrush = remember(isDark) {
        Brush.radialGradient(
            colors = listOf(
                DeloSapphire.copy(alpha = if (isDark) 0.34f else 0.18f),
                DeloSapphireLight.copy(alpha = if (isDark) 0.14f else 0.08f),
                DeloCrimson.copy(alpha = if (isDark) 0.07f else 0.03f),
                Color.Transparent
            )
        )
    }

    LiquidGlassBackdrop(contentAlignment = Alignment.Center) {
        // Subtle ambient full-bleed optical glow
        if (!reducedEffects) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val alpha = auraAlpha.value
                if (alpha <= 0.01f) return@Canvas
                val radius = size.minDimension * (0.42f + 0.18f * auraExpand.value)
                drawCircle(
                    brush = coreAuraBrush,
                    radius = radius,
                    center = Offset(size.width * 0.5f, size.height * 0.46f),
                    alpha = alpha
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(24.dp)
                .graphicsLayer {
                    val s = heroScale.value * handoffScale.value
                    scaleX = s
                    scaleY = s
                    translationY = heroTranslateY.value * density
                    rotationX = heroTiltX.value
                    cameraDistance = 16f * density
                    alpha = heroAlpha.value
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(196.dp)
                    .drawBehind {
                        if (!reducedEffects) {
                            val r = ringProgress.value
                            if (r in 0.01f..0.99f) {
                                val fade = (1f - r).let { it * it }
                                val ringRadius = size.minDimension * (0.31f + 0.24f * r)
                                drawCircle(
                                    color = (if (isDark) Color(0xFFA8C3FF) else DeloSapphire)
                                        .copy(alpha = 0.45f * fade),
                                    radius = ringRadius,
                                    style = Stroke(width = (2.2f * (1f - r * 0.6f)).dp.toPx())
                                )
                            }
                        }
                    }
            ) {
                DeloCraftBlueprintLogo(
                    modifier = Modifier.size(124.dp),
                    contentDescription = "DeloCraft mark",
                    enclosureProgress = enclosure.value,
                    rearSheetProgress = rearSheet.value,
                    frontSheetProgress = frontSheet.value,
                    linesProgress = lines.value,
                    paperclipProgress = paperclip.value,
                    sheenProgress = if (reducedEffects) -1f else sheen.value
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(id = R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 34.sp,
                        letterSpacing = (-0.7).sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.graphicsLayer {
                        alpha = wordmarkAlpha.value
                        translationY = wordmarkY.value * density
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    color = if (isDark) {
                        DeloSapphire.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.graphicsLayer {
                        alpha = badgeAlpha.value
                        translationY = badgeY.value * density
                    }
                ) {
                    Text(
                        text = "100% Offline  •  Zero Watermarks",
                        style = MaterialTheme.typography.labelMedium.copy(
                            letterSpacing = 0.3.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = if (isDark) Color(0xFFB3CAFF) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
