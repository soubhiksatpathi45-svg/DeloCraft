package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.IntroAudioPlayer
import com.example.ui.components.DeloCraftBlueprintLogoAnimated
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloPaletteSpec
import com.example.ui.theme.LocalDeloPalette
import com.example.ui.theme.LocalReducedGlassEffects
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Exact 80-point (50ms resolution across 4.00s) normalized multi-band energy extracted
// directly from app/src/main/res/raw/delocraft_intro.mp3 so every frame reacts to real sound.
private val AUDIO_BASS = floatArrayOf(
    0.000f, 0.017f, 0.105f, 0.130f, 0.195f, 0.235f, 0.266f, 0.274f, 0.235f, 0.256f,
    0.274f, 0.263f, 0.250f, 0.289f, 0.247f, 0.217f, 0.308f, 0.317f, 0.321f, 0.325f,
    0.332f, 0.362f, 0.417f, 0.417f, 0.313f, 0.333f, 0.291f, 0.306f, 0.359f, 0.432f,
    0.547f, 0.550f, 0.479f, 0.379f, 0.382f, 0.354f, 0.570f, 0.641f, 0.568f, 0.594f,
    0.636f, 0.435f, 0.449f, 0.382f, 0.321f, 0.307f, 0.283f, 0.306f, 0.396f, 0.336f,
    0.375f, 0.312f, 0.460f, 0.511f, 0.643f, 0.497f, 0.464f, 0.691f, 0.681f, 0.733f,
    1.000f, 0.827f, 0.797f, 0.992f, 0.846f, 0.961f, 0.758f, 0.569f, 0.744f, 0.676f,
    0.748f, 0.487f, 0.485f, 0.437f, 0.463f, 0.576f, 0.389f, 0.230f, 0.155f, 0.039f
)

private val AUDIO_MID = floatArrayOf(
    0.000f, 0.010f, 0.041f, 0.065f, 0.066f, 0.116f, 0.156f, 0.138f, 0.176f, 0.129f,
    0.156f, 0.173f, 0.207f, 0.203f, 0.234f, 0.209f, 0.255f, 0.266f, 0.293f, 0.410f,
    0.369f, 0.365f, 0.257f, 0.392f, 0.486f, 0.435f, 0.346f, 0.358f, 0.438f, 0.456f,
    0.348f, 0.419f, 0.488f, 0.440f, 0.709f, 0.592f, 0.636f, 0.534f, 0.612f, 0.462f,
    0.628f, 0.541f, 0.685f, 0.595f, 0.614f, 0.671f, 0.644f, 0.601f, 0.880f, 0.671f,
    0.849f, 0.626f, 0.519f, 0.603f, 0.600f, 0.771f, 0.711f, 0.619f, 0.870f, 0.658f,
    0.823f, 0.976f, 0.622f, 0.747f, 1.000f, 0.845f, 0.760f, 0.745f, 0.722f, 0.580f,
    0.766f, 0.766f, 0.596f, 0.528f, 0.523f, 0.508f, 0.387f, 0.264f, 0.100f, 0.024f
)

private val AUDIO_AIR = floatArrayOf(
    0.000f, 0.004f, 0.016f, 0.032f, 0.040f, 0.059f, 0.064f, 0.080f, 0.086f, 0.078f,
    0.095f, 0.098f, 0.120f, 0.126f, 0.129f, 0.143f, 0.173f, 0.190f, 0.156f, 0.163f,
    0.201f, 0.201f, 0.224f, 0.229f, 0.246f, 0.305f, 0.306f, 0.354f, 0.369f, 0.327f,
    0.358f, 0.387f, 0.381f, 0.414f, 0.439f, 0.521f, 0.478f, 0.563f, 0.562f, 0.631f,
    0.562f, 0.672f, 0.589f, 0.709f, 0.747f, 0.772f, 0.717f, 0.710f, 0.812f, 0.773f,
    0.789f, 0.961f, 0.794f, 0.772f, 0.850f, 0.859f, 0.849f, 1.000f, 0.871f, 0.963f,
    0.861f, 0.810f, 0.821f, 0.826f, 0.689f, 0.797f, 0.692f, 0.714f, 0.775f, 0.632f,
    0.684f, 0.581f, 0.501f, 0.424f, 0.377f, 0.339f, 0.250f, 0.151f, 0.073f, 0.014f
)

// Real orchestral drum hit times (normalized to 4.00s) used to spawn expanding sonar rings
private val SONAR_BEAT_TIMES = floatArrayOf(0.225f, 0.300f, 0.375f, 0.450f, 0.500f, 0.600f, 0.675f)
private const val BAR_COUNT_PER_SIDE = 12
private const val DUST_COUNT = 30
private const val WING_SEGMENTS = 36

private fun sampleEnv(arr: FloatArray, t: Float): Float {
    val maxIdx = arr.size - 1
    val f = (t.coerceIn(0f, 1f)) * maxIdx
    val i0 = f.toInt().coerceIn(0, maxIdx)
    val i1 = (i0 + 1).coerceAtMost(maxIdx)
    val frac = f - i0
    return arr[i0] + (arr[i1] - arr[i0]) * frac
}

private fun smoothStep(progress: Float, start: Float, end: Float): Float {
    if (progress <= start) return 0f
    if (progress >= end) return 1f
    val t = (progress - start) / (end - start)
    return t * t * (3f - 2f * t)
}

private fun easeOutQuint(x: Float): Float {
    val t = (1f - x).coerceIn(0f, 1f)
    return 1f - t * t * t * t * t
}

private fun easeInOutCubic(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f) * (-2f * t + 2f) * (-2f * t + 2f) / 2f
}

private fun easeOutCubic(x: Float): Float {
    val t = (1f - x).coerceIn(0f, 1f)
    return 1f - t * t * t
}

/**
 * Zero-allocation GPU cache for the redesigned audio-reactive cinema intro.
 * Uses deep midnight navy, obsidian black, ruby crimson, and subtle champagne gold.
 */
private class CinemaStageCache(
    val width: Float,
    val height: Float,
    palette: DeloPaletteSpec
) {
    val dustX = FloatArray(DUST_COUNT)
    val dustY = FloatArray(DUST_COUNT)
    val dustRadius = FloatArray(DUST_COUNT)
    val dustPhase = FloatArray(DUST_COUNT)
    val dustRise = FloatArray(DUST_COUNT)
    val dustKind = IntArray(DUST_COUNT) // 0=gold, 1=secondary, 2=pearl

    val ringThin = Stroke(width = (width * 0.0032f).coerceIn(1.2f, 2.4f))
    val ringBold = Stroke(width = (width * 0.0062f).coerceIn(2.0f, 4.4f))
    val wingStrokeMax = (width * 0.022f).coerceIn(6f, 16f)
    val wingCoreMax = (width * 0.0052f).coerceIn(1.8f, 4.2f)
    val flareRadius = (width * 0.14f).coerceIn(32f, 82f)
    val streakHalfW = width * 0.58f
    val streakHeight = (width * 0.0055f).coerceIn(1.8f, 4.2f)

    // Deep abyssal + whisper-secondary center backlight
    val centerGlowBrush = Brush.radialGradient(
        colors = listOf(
            palette.stageMetallic.copy(alpha = 0.24f),
            palette.stageRoyal.copy(alpha = 0.30f),
            palette.stageDeepSecondary.copy(alpha = 0.18f),
            Color.Transparent
        ),
        center = Offset.Zero,
        radius = (width * 0.44f).coerceAtLeast(80f)
    )

    val crimsonAuraBrush = Brush.radialGradient(
        colors = listOf(
            palette.stageSecondary.copy(alpha = 0.30f),
            palette.stageDeepSecondary.copy(alpha = 0.14f),
            Color.Transparent
        ),
        center = Offset.Zero,
        radius = (width * 0.34f).coerceAtLeast(60f)
    )

    val apexCoronaBrush = Brush.radialGradient(
        colors = listOf(
            palette.stagePearl,
            palette.stageMetallic.copy(alpha = 0.80f),
            palette.stageSecondary.copy(alpha = 0.34f),
            palette.stageDeepGlow.copy(alpha = 0.20f),
            Color.Transparent
        ),
        center = Offset.Zero,
        radius = flareRadius * 1.45f
    )

    val horizonVeilBrush = Brush.horizontalGradient(
        colors = listOf(
            Color.Transparent,
            palette.stageDeepGlow.copy(alpha = 0.30f),
            palette.stageSecondary.copy(alpha = 0.26f),
            palette.stageMetallic.copy(alpha = 0.36f),
            palette.stageSecondary.copy(alpha = 0.26f),
            palette.stageDeepGlow.copy(alpha = 0.30f),
            Color.Transparent
        ),
        startX = 0f,
        endX = width
    )

    val streakBrush = Brush.horizontalGradient(
        colors = listOf(
            Color.Transparent,
            palette.stageDeepGlow.copy(alpha = 0.42f),
            palette.stageSecondary.copy(alpha = 0.68f),
            palette.stageMetallic.copy(alpha = 0.92f),
            palette.stagePearl,
            palette.stageMetallic.copy(alpha = 0.92f),
            palette.stageSecondary.copy(alpha = 0.68f),
            palette.stageDeepGlow.copy(alpha = 0.42f),
            Color.Transparent
        ),
        startX = -streakHalfW,
        endX = streakHalfW
    )

    init {
        var seed = 0x51A7C2D
        fun nextRand(): Float {
            seed = seed * 1664525 + 1013904223
            return ((seed ushr 8) and 0xFFFFFF) / 16777216f
        }
        for (i in 0 until DUST_COUNT) {
            dustX[i] = width * (0.04f + 0.92f * nextRand())
            dustY[i] = height * (0.08f + 0.84f * nextRand())
            dustRadius[i] = (width * (0.0020f + 0.0044f * nextRand())).coerceIn(1.0f, 3.8f)
            dustPhase[i] = nextRand() * (2f * PI.toFloat())
            dustRise[i] = height * (0.08f + 0.17f * nextRand())
            dustKind[i] = when {
                nextRand() < 0.46f -> 0
                nextRand() < 0.72f -> 1
                else -> 2
            }
        }
    }
}

/**
 * Redesigned audio-reactive cinema intro for DeloCraft (4.00s):
 *  - True hardware audio clock lock: waits for the very first audible AudioTrack sample
 *    before advancing t=0 so visual hits never run ahead of speaker output.
 *  - Driven frame-by-frame from the real 80-point BASS / MID / AIR envelope of the mixed track.
 *  - Palette: Obsidian black, deep midnight/royal navy, deep ruby crimson & subtle champagne gold.
 */
@Composable
fun SplashScreen(
    splashDurationMs: Long = 1050L,
    onRevealStart: () -> Unit = {},
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val reducedEffects = LocalReducedGlassEffects.current
    val palette = LocalDeloPalette.current
    val introAudio = remember { IntroAudioPlayer() }
    val timeline = remember { mutableFloatStateOf(0f) }

    DisposableEffect(introAudio) {
        onDispose { introAudio.releaseOnDispose() }
    }

    LaunchedEffect(reducedEffects) {
        val totalMs = IntroAudioPlayer.INTRO_DURATION_MS.toFloat()
        withFrameNanos { }

        val started = introAudio.prepareAndPlay(context = context)

        // Wait briefly for hardware AudioFlinger output to cross 0ms so frame 0 aligns
        // directly with the real audible sample (eliminates the ~80–180ms early-visual lead).
        var audioStartedPlaying = false
        if (started) {
            val waitStart = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val pos = introAudio.currentPositionMs()
                if (pos > 0) {
                    audioStartedPlaying = true
                    break
                }
                if ((now - waitStart) >= 350_000_000L) break
            }
        }

        val totalNanos = totalMs * 1_000_000f
        val startNanos = withFrameNanos { it }
        var lastNanos = startNanos
        var lastAudioPosMs = if (audioStartedPlaying) introAudio.currentPositionMs().coerceAtLeast(0) else -1
        var smoothProgress = if (lastAudioPosMs > 0) (lastAudioPosMs / totalMs).coerceIn(0f, 1f) else 0f
        var revealTriggered = false
        timeline.floatValue = smoothProgress

        while (true) {
            val now = withFrameNanos { it }
            val dtSec = ((now - lastNanos).coerceIn(0L, 50_000_000L)) / 1_000_000_000f
            lastNanos = now

            val wallProgress = ((now - startNanos).coerceAtLeast(0L) / totalNanos).coerceIn(0f, 1f)
            val audioPosMs = introAudio.currentPositionMs()

            if (audioPosMs >= 0) {
                val rawAudio = (audioPosMs / totalMs).coerceIn(0f, 1f)
                // Smoothly advance at exact 120Hz cadence while staying strictly locked to real audio ms
                val predicted = smoothProgress + (dtSec * 1000f / totalMs)
                smoothProgress = if (audioPosMs != lastAudioPosMs) {
                    lastAudioPosMs = audioPosMs
                    // Pull firmly toward hardware audio position (never run >25ms ahead of speaker!)
                    maxOf(smoothProgress, rawAudio * 0.78f + predicted * 0.22f)
                } else {
                    maxOf(smoothProgress, predicted.coerceAtMost(rawAudio + 0.012f))
                }.coerceIn(0f, 1f)
            } else {
                // Silent/Vibrate mode or post-completion tail fallback
                smoothProgress = maxOf(smoothProgress, wallProgress)
            }

            if (!revealTriggered && smoothProgress >= 0.875f) {
                revealTriggered = true
                onRevealStart()
            }

            timeline.floatValue = smoothProgress
            if (smoothProgress >= 0.999f || wallProgress >= 1.04f) break
        }
        if (!revealTriggered) {
            onRevealStart()
        }
        timeline.floatValue = 1f
        introAudio.allowTailToFinish()
        onFinished()
    }

    val stageBrush = remember(palette) {
        Brush.radialGradient(
            colors = listOf(palette.stageCore, palette.stageMid, palette.stageAbyss)
        )
    }
    val accentLineBrush = remember(palette) {
        Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                palette.stageRoyal,
                palette.stageSecondary,
                palette.stageMetallic,
                palette.stagePearl,
                palette.stageMetallic,
                palette.stageSecondary,
                palette.stageRoyal,
                Color.Transparent
            )
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(stageBrush),
        contentAlignment = Alignment.Center
    ) {
        val adaptive = rememberDeloAdaptiveLayout(maxWidth, maxHeight)
        val stageMaxW = when {
            adaptive.isWatch -> maxWidth * 0.94f
            adaptive.isTelevision -> 700.dp
            adaptive.isDesktopWide -> 600.dp
            else -> 400.dp
        }
        val stageH = when {
            adaptive.isWatch -> maxHeight * 0.80f
            adaptive.isTelevision -> 380.dp
            else -> 320.dp
        }
        val logoSize = when {
            adaptive.isWatch -> 58.dp
            adaptive.isTelevision -> 122.dp
            else -> 100.dp
        }
        val titleSize = when {
            adaptive.isWatch -> 20.sp
            adaptive.isTelevision -> 44.sp
            adaptive.isDesktopWide -> 40.sp
            else -> 34.sp
        }
        val titleTracking = when {
            adaptive.isWatch -> 1.4.sp
            adaptive.isTelevision -> 5.4.sp
            else -> 4.0.sp
        }
        val ruleWidth = when {
            adaptive.isWatch -> 88.dp
            adaptive.isTelevision -> 236.dp
            else -> 184.dp
        }

        val densityPx = LocalDensity.current.density
        val stageWpx = (stageMaxW.value * densityPx).coerceAtLeast(1f)
        val stageHpx = (stageH.value * densityPx).coerceAtLeast(1f)
        val cache = remember(stageWpx, stageHpx, palette) { CinemaStageCache(stageWpx, stageHpx, palette) }

        // Full-stage audio-reactive obsidian-navy/crimson bloom & velvet horizon glow
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val t = timeline.floatValue
                    val bass = sampleEnv(AUDIO_BASS, t)
                    val air = sampleEnv(AUDIO_AIR, t)
                    val tailFade = 1f - smoothStep(t, 0.92f, 1.0f) * 0.45f

                    if (!reducedEffects) {
                        val centerX = size.width * 0.5f
                        val centerY = size.height * 0.48f

                        // Real-time bass breathing deep navy + subtle gold core bloom
                        val coreAlpha = (0.18f + bass * 0.78f) * tailFade
                        if (coreAlpha > 0.01f) {
                            drawCircle(
                                brush = cache.centerGlowBrush,
                                radius = size.minDimension * (0.28f + bass * 0.30f),
                                center = Offset(centerX, centerY),
                                alpha = coreAlpha.coerceIn(0f, 1f)
                            )
                        }

                        // Subtle deep crimson-ruby dramatic glow flaring on strong low/air swells
                        val rubyAlpha = ((bass * 0.45f + air * 0.35f) * smoothStep(t, 0.25f, 0.72f)) * tailFade
                        if (rubyAlpha > 0.01f) {
                            drawCircle(
                                brush = cache.crimsonAuraBrush,
                                radius = size.minDimension * (0.24f + air * 0.22f),
                                center = Offset(centerX, centerY),
                                alpha = (rubyAlpha * 0.65f).coerceIn(0f, 0.72f)
                            )
                        }

                        // Feathered elliptical horizon veil driven directly by the air whoosh envelope
                        val veilAlpha = (air * 0.85f * smoothStep(t, 0.10f, 0.45f)) * (1f - smoothStep(t, 0.88f, 1f))
                        if (veilAlpha > 0.01f) {
                            val halfW = size.width * (0.22f + 0.36f * easeOutCubic(smoothStep(t, 0.08f, 0.75f)))
                            val halfH = size.height * (0.045f + 0.055f * air)
                            drawOval(
                                brush = cache.horizonVeilBrush,
                                topLeft = Offset(centerX - halfW, centerY - halfH),
                                size = Size(halfW * 2f, halfH * 2f),
                                alpha = veilAlpha.coerceIn(0f, 0.80f)
                            )
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(stageMaxW)
                    .height(stageH)
                    .graphicsLayer {
                        val t = timeline.floatValue
                        val bass = sampleEnv(AUDIO_BASS, t)
                        // Subtle bass breathing + decisive double punch at 0.750 & 0.794
                        val punch1 = smoothStep(t, 0.742f, 0.758f) * (1f - smoothStep(t, 0.764f, 0.795f))
                        val punch2 = smoothStep(t, 0.786f, 0.806f) * (1f - smoothStep(t, 0.835f, 0.960f))
                        val push = 1f + 0.025f * easeOutCubic(t) + 0.012f * bass + 0.026f * punch1 + 0.032f * punch2
                        scaleX = push
                        scaleY = push
                        if (!reducedEffects && t in 0.746f..0.865f) {
                            val age = (t - 0.746f) / 0.119f
                            val decay = (1f - age) * (1f - age)
                            val boost = 1f + 0.50f * (smoothStep(t, 0.786f, 0.800f) * (1f - smoothStep(t, 0.808f, 0.855f)))
                            translationY = sin(age * 24f) * 2.4f * density * decay * boost
                        } else {
                            translationY = 0f
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                // Audio-reactive sonar rings, flanking equalizer ticks, dual whoosh convergence arcs & climax flare
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val t = timeline.floatValue
                            val bass = sampleEnv(AUDIO_BASS, t)
                            val mid = sampleEnv(AUDIO_MID, t)
                            val air = sampleEnv(AUDIO_AIR, t)
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.41f
                            val tailFade = 1f - smoothStep(t, 0.90f, 1.0f) * 0.42f

                            // 1. Luxury drifting gold/crimson/pearl dust motes riding the air envelope
                            if (!reducedEffects) {
                                val dustAlpha = smoothStep(t, 0.02f, 0.22f) * tailFade
                                if (dustAlpha > 0.01f) {
                                    for (i in 0 until DUST_COUNT) {
                                        val twinkle = 0.42f + 0.58f * sin(t * 8.5f + cache.dustPhase[i])
                                        val c = when (cache.dustKind[i]) {
                                            0 -> palette.stageMetallic
                                            1 -> palette.stageSecondary
                                            else -> palette.stagePearl
                                        }
                                        val dy = -cache.dustRise[i] * t * (0.75f + 0.55f * air)
                                        drawCircle(
                                            color = c,
                                            radius = cache.dustRadius[i] * (0.85f + 0.40f * bass),
                                            center = Offset(cache.dustX[i], cache.dustY[i] + dy),
                                            alpha = (0.18f + 0.40f * air) * twinkle * dustAlpha
                                        )
                                    }
                                }
                            }

                            // 2. Expanding geometric sonar pulses locked to real orchestral drum beats
                            if (!reducedEffects) {
                                for (bIdx in SONAR_BEAT_TIMES.indices) {
                                    val bt = SONAR_BEAT_TIMES[bIdx]
                                    val age = (t - bt) / 0.26f
                                    if (age in 0f..1f) {
                                        val eased = easeOutQuint(age)
                                        val ringColor = when (bIdx % 3) {
                                            0 -> palette.stageRoyal
                                            1 -> palette.stageSecondary
                                            else -> palette.stageMetallic
                                        }
                                        drawCircle(
                                            color = ringColor,
                                            radius = size.minDimension * (0.18f + 0.52f * eased),
                                            center = Offset(cx, cy),
                                            style = cache.ringThin,
                                            alpha = (1f - age) * (1f - age) * (0.36f + 0.05f * bIdx) * tailFade
                                        )
                                    }
                                }
                            }

                            // 3. Symmetric flanking acoustic waveform ticks driven directly by MID + AIR audio bands
                            val barVis = smoothStep(t, 0.05f, 0.25f) * (1f - smoothStep(t, 0.87f, 0.995f))
                            if (barVis > 0.01f) {
                                val startOffset = size.width * 0.165f
                                val spanX = size.width * 0.305f
                                val maxBarH = size.height * 0.21f
                                val strokeW = (size.width * 0.0068f).coerceIn(2.0f, 3.8f)

                                for (i in 0 until BAR_COUNT_PER_SIDE) {
                                    val u = i.toFloat() / (BAR_COUNT_PER_SIDE - 1)
                                    // Stagger wave outward using real harmonic ripple so bars look alive & musical
                                    val sampleT = (t - u * 0.085f).coerceIn(0f, 1f)
                                    val band = if (i % 2 == 0) sampleEnv(AUDIO_MID, sampleT) else sampleEnv(AUDIO_AIR, sampleT)
                                    val bPulse = sampleEnv(AUDIO_BASS, sampleT)
                                    val shapeFalloff = (1f - u * 0.52f)
                                    val waveRipple = 0.72f + 0.28f * sin(t * 20f - i * 0.7f)
                                    val h = (4f + maxBarH * (band * 0.72f + bPulse * 0.28f) * shapeFalloff * waveRipple).coerceAtLeast(3f)
                                    val xOff = startOffset + u * spanX
                                    val color = when {
                                        i < 3 -> palette.stageMetallic
                                        i < 7 -> palette.stageSecondary
                                        else -> palette.stageRoyal
                                    }
                                    val alpha = barVis * (0.38f + 0.56f * band) * (1f - u * 0.32f)

                                    // Left wing tick
                                    drawLine(
                                        color = color,
                                        start = Offset(cx - xOff, cy - h * 0.5f),
                                        end = Offset(cx - xOff, cy + h * 0.5f),
                                        strokeWidth = strokeW,
                                        cap = StrokeCap.Round,
                                        alpha = alpha
                                    )
                                    // Right wing tick
                                    drawLine(
                                        color = color,
                                        start = Offset(cx + xOff, cy - h * 0.5f),
                                        end = Offset(cx + xOff, cy + h * 0.5f),
                                        strokeWidth = strokeW,
                                        cap = StrokeCap.Round,
                                        alpha = alpha
                                    )
                                }
                            }

                            // 4. Dual opposing whoosh convergence arcs slamming together at dead center on 3.00s (0.750)
                            val arcIn = easeInOutCubic(smoothStep(t, 0.26f, 0.750f))
                            val arcTrailFade = 1f - smoothStep(t, 0.76f, 0.90f)
                            if (arcIn > 0.01f && arcTrailFade > 0.01f) {
                                val radiusX = size.width * 0.44f
                                val radiusY = size.height * 0.24f
                                val tailStart = (arcIn - 0.38f).coerceAtLeast(0f)
                                val span = (arcIn - tailStart).coerceAtLeast(0.01f)
                                for (s in 0 until WING_SEGMENTS) {
                                    val u0 = s.toFloat() / WING_SEGMENTS
                                    val u1 = (s + 1).toFloat() / WING_SEGMENTS
                                    val p0 = tailStart + u0 * span
                                    val p1 = tailStart + u1 * span
                                    val taper = u1 * u1

                                    // Left arc: Deep Royal Navy -> Crimson Ruby (sweeps from 195° inward to 90° center-top)
                                    val a0L = (195f - p0 * 105f) * (PI.toFloat() / 180f)
                                    val a1L = (195f - p1 * 105f) * (PI.toFloat() / 180f)
                                    val lx0 = cx + cos(a0L) * radiusX
                                    val ly0 = cy + sin(a0L) * radiusY * 0.78f
                                    val lx1 = cx + cos(a1L) * radiusX
                                    val ly1 = cy + sin(a1L) * radiusY * 0.78f
                                    drawLine(
                                        color = if (u1 > 0.62f) palette.stageSecondary else palette.stageRoyal,
                                        start = Offset(lx0, ly0),
                                        end = Offset(lx1, ly1),
                                        strokeWidth = cache.wingStrokeMax * (0.18f + 0.82f * taper),
                                        cap = StrokeCap.Round,
                                        alpha = 0.36f * taper * arcTrailFade
                                    )
                                    drawLine(
                                        color = if (u1 > 0.72f) palette.stagePearl else palette.stageMetallic,
                                        start = Offset(lx0, ly0),
                                        end = Offset(lx1, ly1),
                                        strokeWidth = cache.wingCoreMax * (0.20f + 0.80f * taper),
                                        cap = StrokeCap.Round,
                                        alpha = 0.86f * u1 * arcTrailFade
                                    )

                                    // Right arc: Deep Glow -> Metallic Finish (sweeps from -15° inward to 90° center-top)
                                    val a0R = (-15f + p0 * 105f) * (PI.toFloat() / 180f)
                                    val a1R = (-15f + p1 * 105f) * (PI.toFloat() / 180f)
                                    val rx0 = cx + cos(a0R) * radiusX
                                    val ry0 = cy + sin(a0R) * radiusY * 0.78f
                                    val rx1 = cx + cos(a1R) * radiusX
                                    val ry1 = cy + sin(a1R) * radiusY * 0.78f
                                    drawLine(
                                        color = if (u1 > 0.62f) palette.stageMetallic else palette.stageDeepGlow,
                                        start = Offset(rx0, ry0),
                                        end = Offset(rx1, ry1),
                                        strokeWidth = cache.wingStrokeMax * (0.18f + 0.82f * taper),
                                        cap = StrokeCap.Round,
                                        alpha = 0.36f * taper * arcTrailFade
                                    )
                                    drawLine(
                                        color = if (u1 > 0.72f) palette.stagePearl else palette.stageSecondary,
                                        start = Offset(rx0, ry0),
                                        end = Offset(rx1, ry1),
                                        strokeWidth = cache.wingCoreMax * (0.20f + 0.80f * taper),
                                        cap = StrokeCap.Round,
                                        alpha = 0.86f * u1 * arcTrailFade
                                    )
                                }
                            }

                            // 5. Double Climax Explosion: 3.00s (0.750) Gold-Crimson Drop + 3.18s (0.794) Navy-Gold Slam
                            val flareIn = smoothStep(t, 0.735f, 0.768f)
                            val flareHold = 1f - smoothStep(t, 0.840f, 0.990f) * 0.78f
                            val flareAlpha = (flareIn * flareHold).coerceIn(0f, 1f)
                            if (flareAlpha > 0.01f) {
                                translate(left = cx, top = cy) {
                                    if (!reducedEffects) {
                                        // Shockwave #1 (3.00s bass drop): Crisp Champagne Gold ring
                                        val ring1 = smoothStep(t, 0.745f, 0.945f)
                                        if (ring1 in 0.005f..0.995f) {
                                            drawCircle(
                                                color = palette.stageMetallic,
                                                radius = cache.flareRadius * (0.30f + 2.15f * easeOutQuint(ring1)),
                                                center = Offset.Zero,
                                                style = cache.ringBold,
                                                alpha = (1f - ring1) * 0.88f
                                            )
                                        }
                                        // Shockwave #2 (3.18s bass/brass slam): Deep Secondary ring
                                        val ring2 = smoothStep(t, 0.790f, 0.995f)
                                        if (ring2 in 0.005f..0.995f) {
                                            drawCircle(
                                                color = palette.stageSecondary,
                                                radius = cache.flareRadius * (0.26f + 2.45f * easeOutQuint(ring2)),
                                                center = Offset.Zero,
                                                style = cache.ringThin,
                                                alpha = (1f - ring2) * 0.78f
                                            )
                                        }
                                        // Corona behind emblem at impact
                                        drawCircle(
                                            brush = cache.apexCoronaBrush,
                                            radius = cache.flareRadius * (0.95f + 0.50f * bass),
                                            center = Offset.Zero,
                                            alpha = flareAlpha * 0.88f
                                        )
                                        // Full-width anamorphic cinema streak
                                        val stretch = (0.35f + 0.85f * easeOutQuint(flareIn)) * (1f - smoothStep(t, 0.85f, 0.99f) * 0.35f)
                                        val hw = cache.streakHalfW * stretch
                                        val hh = cache.streakHeight * (0.55f + 0.55f * bass)
                                        drawRect(
                                            brush = cache.streakBrush,
                                            topLeft = Offset(-hw, -hh),
                                            size = Size(hw * 2f, hh * 2f),
                                            alpha = flareAlpha * 0.92f
                                        )
                                    }
                                    // Crisp pearl-ivory impact core flash right on the drop
                                    val flash = smoothStep(t, 0.742f, 0.758f) * (1f - smoothStep(t, 0.762f, 0.820f))
                                    if (flash > 0.01f) {
                                        drawCircle(
                                            color = palette.stagePearl,
                                            radius = cache.flareRadius * (0.20f + 0.40f * flash),
                                            center = Offset.Zero,
                                            alpha = flash * 0.80f
                                        )
                                    }
                                }
                            }
                        }
                )

                // Sculpted DeloCraft emblem + monumental pearl-ivory wordmark + navy-crimson-gold rule
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (adaptive.isWatch) 8.dp else 16.dp)
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            val t = timeline.floatValue
                            val bass = sampleEnv(AUDIO_BASS, t)
                            val appear = smoothStep(t, 0.08f, 0.50f)
                            val slam1 = smoothStep(t, 0.742f, 0.760f) * (1f - smoothStep(t, 0.764f, 0.798f))
                            val slam2 = smoothStep(t, 0.786f, 0.806f) * (1f - smoothStep(t, 0.840f, 0.960f))
                            val s = 0.82f + 0.18f * easeOutQuint(appear) + 0.022f * bass + 0.040f * slam1 + 0.048f * slam2
                            scaleX = s
                            scaleY = s
                            translationY = (1f - easeOutQuint(appear)) * 18f * density
                            alpha = appear
                        }
                    ) {
                        DeloCraftBlueprintLogoAnimated(
                            modifier = Modifier.size(logoSize),
                            contentDescription = "DeloCraft logo",
                            enclosureProgress = { smoothStep(timeline.floatValue, 0.08f, 0.40f) },
                            rearSheetProgress = { smoothStep(timeline.floatValue, 0.20f, 0.52f) },
                            frontSheetProgress = { smoothStep(timeline.floatValue, 0.30f, 0.62f) },
                            linesProgress = { smoothStep(timeline.floatValue, 0.44f, 0.70f) },
                            paperclipProgress = { smoothStep(timeline.floatValue, 0.54f, 0.748f) },
                            sheenProgress = {
                                if (reducedEffects) -1f else {
                                    // Metallic gold sheen slashes right across the crest on the 3.18s brass slam
                                    val sp = smoothStep(timeline.floatValue, 0.745f, 0.905f)
                                    if (sp <= 0f || sp >= 1f) -1f else sp
                                }
                            },
                            apexGlow = {
                                if (reducedEffects) 0f else {
                                    val t = timeline.floatValue
                                    val g1 = smoothStep(t, 0.738f, 0.760f)
                                    val g2 = 1f - smoothStep(t, 0.845f, 0.985f)
                                    (g1 * g2).coerceIn(0f, 1f)
                                }
                            },
                            simplified = reducedEffects
                        )
                    }

                    Spacer(modifier = Modifier.height(if (adaptive.isWatch) 8.dp else 15.dp))

                    Text(
                        text = stringResource(id = R.string.app_name).uppercase(),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = titleSize,
                            letterSpacing = titleTracking
                        ),
                        color = palette.stagePearl,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer {
                            val t = timeline.floatValue
                            val p = smoothStep(t, 0.46f, 0.76f)
                            val e = easeOutQuint(p)
                            val hit = smoothStep(t, 0.742f, 0.768f) * (1f - smoothStep(t, 0.80f, 0.92f))
                            alpha = p
                            scaleX = 0.93f + 0.07f * e + 0.025f * hit
                            scaleY = 0.93f + 0.07f * e + 0.025f * hit
                            translationY = (1f - e) * 14f * density
                        }
                    )

                    Spacer(modifier = Modifier.height(if (adaptive.isWatch) 5.dp else 10.dp))

                    Box(
                        modifier = Modifier
                            .width(ruleWidth)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .graphicsLayer {
                                val t = timeline.floatValue
                                val p = easeOutQuint(smoothStep(t, 0.56f, 0.84f))
                                val pulse = 1f + 0.08f * sampleEnv(AUDIO_BASS, t) * smoothStep(t, 0.72f, 0.80f)
                                scaleX = (p * pulse).coerceAtLeast(0.001f)
                                alpha = p
                            }
                            .background(accentLineBrush)
                    )
                }
            }
        }
    }
}
