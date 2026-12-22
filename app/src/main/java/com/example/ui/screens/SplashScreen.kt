package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.DeloCraftBlueprintLogo
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.theme.DeloCrimson
import com.example.ui.theme.DeloSapphire
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalReducedGlassEffects
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Signature Apple-style fluid deceleration curve (smooth launch settle with zero harsh bounce)
private val AppleFluidEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
fun SplashScreen(
    splashDurationMs: Long = 560L,
    onFinished: () -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current

    // Apple-style optical zoom-and-settle container motion
    val heroScale = remember { Animatable(0.84f) }
    val heroAlpha = remember { Animatable(0f) }
    val haloProgress = remember { Animatable(0f) }

    // Blueprint layer reveal inside the squircle glass enclosure
    val enclosure = remember { Animatable(0f) }
    val rearSheet = remember { Animatable(0f) }
    val frontSheet = remember { Animatable(0f) }
    val lines = remember { Animatable(0f) }
    val paperclip = remember { Animatable(0f) }
    val sheen = remember { Animatable(-0.25f) }

    // Wordmark gentle rise & crisp opacity resolve
    val titleAlpha = remember { Animatable(0f) }
    val titleTranslationY = remember { Animatable(14f) }

    // Subtle lift-off right before handing control to Home/PermissionGate
    val exitZoom = remember { Animatable(1f) }
    val exitAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (reducedEffects) {
            launch { heroAlpha.animateTo(1f, tween(180, easing = AppleFluidEaseOut)) }
            launch { heroScale.animateTo(1f, tween(240, easing = AppleFluidEaseOut)) }
            launch { enclosure.animateTo(1f, tween(180, easing = AppleFluidEaseOut)) }
            launch { rearSheet.animateTo(1f, tween(200, easing = AppleFluidEaseOut)) }
            launch { frontSheet.animateTo(1f, tween(220, easing = AppleFluidEaseOut)) }
            launch { lines.animateTo(1f, tween(220, easing = AppleFluidEaseOut)) }
            launch { paperclip.animateTo(1f, tween(240, easing = AppleFluidEaseOut)) }
            launch { titleAlpha.animateTo(1f, tween(200, easing = AppleFluidEaseOut)) }
            launch { titleTranslationY.animateTo(0f, tween(220, easing = AppleFluidEaseOut)) }
            delay(splashDurationMs.coerceIn(360L, 520L))
            launch { exitZoom.animateTo(1.06f, tween(160, easing = AppleFluidEaseOut)) }
            exitAlpha.animateTo(0f, tween(150, easing = AppleFluidEaseOut))
            onFinished()
        } else {
            // Stage 1: Squircle lifts smoothly into focus plane with critically damped spring
            launch { heroAlpha.animateTo(1f, tween(240, easing = AppleFluidEaseOut)) }
            launch {
                heroScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = 280f
                    )
                )
            }
            launch { haloProgress.animateTo(1f, tween(420, easing = AppleFluidEaseOut)) }

            // Stage 2: Crisp blueprint layers unfold harmoniously inside the glass icon
            launch { enclosure.animateTo(1f, tween(220, easing = AppleFluidEaseOut)) }
            launch {
                delay(45)
                rearSheet.animateTo(1f, tween(260, easing = AppleFluidEaseOut))
            }
            launch {
                delay(85)
                frontSheet.animateTo(1f, tween(280, easing = AppleFluidEaseOut))
            }
            launch {
                delay(150)
                lines.animateTo(1f, tween(240, easing = AppleFluidEaseOut))
            }
            launch {
                delay(185)
                paperclip.animateTo(
                    1f,
                    spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium)
                )
            }

            // Stage 3: Minimal wordmark glides up with silky optical sheen sweep
            launch {
                delay(190)
                titleAlpha.animateTo(1f, tween(260, easing = AppleFluidEaseOut))
            }
            launch {
                delay(190)
                titleTranslationY.animateTo(0f, tween(300, easing = AppleFluidEaseOut))
            }
            launch {
                delay(240)
                sheen.animateTo(1.25f, tween(360, easing = AppleFluidEaseOut))
            }

            delay(splashDurationMs.coerceIn(540L, 740L))

            // Stage 4: Subtle forward zoom dissolve mimicking iOS app launch handoff
            launch { exitZoom.animateTo(1.1f, tween(200, easing = AppleFluidEaseOut)) }
            exitAlpha.animateTo(0f, tween(180, easing = AppleFluidEaseOut))
            onFinished()
        }
    }

    val glowBrush = remember(isDark) {
        Brush.radialGradient(
            colors = listOf(
                DeloSapphire.copy(alpha = if (isDark) 0.30f else 0.16f),
                DeloCrimson.copy(alpha = if (isDark) 0.09f else 0.04f),
                Color.Transparent
            )
        )
    }

    LiquidGlassBackdrop(contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(24.dp)
                .graphicsLayer {
                    val s = heroScale.value * exitZoom.value
                    scaleX = s
                    scaleY = s
                    alpha = heroAlpha.value * exitAlpha.value
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(176.dp)
                    .drawBehind {
                        if (!reducedEffects && haloProgress.value > 0.02f) {
                            val pulse = 0.90f + 0.10f * haloProgress.value
                            drawCircle(
                                brush = glowBrush,
                                radius = size.minDimension * 0.56f * pulse,
                                alpha = haloProgress.value
                            )
                        }
                    }
            ) {
                DeloCraftBlueprintLogo(
                    modifier = Modifier.size(118.dp),
                    contentDescription = "DeloCraft mark",
                    enclosureProgress = enclosure.value,
                    rearSheetProgress = rearSheet.value,
                    frontSheetProgress = frontSheet.value,
                    linesProgress = lines.value,
                    paperclipProgress = paperclip.value,
                    sheenProgress = if (reducedEffects) -1f else sheen.value
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    translationY = titleTranslationY.value * density
                    alpha = titleAlpha.value
                }
            ) {
                Text(
                    text = stringResource(id = R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = (-0.6).sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = if (isDark) {
                        DeloSapphire.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = "100% Offline • Zero Watermarks",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isDark) Color(0xFFA8C3FF) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
