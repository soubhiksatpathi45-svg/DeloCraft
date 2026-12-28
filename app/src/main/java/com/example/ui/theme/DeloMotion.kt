package com.example.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import com.example.domain.model.MotionStyle

@Immutable
data class DeloMotionProfile(
    val style: MotionStyle,
    val pressDamping: Float,
    val pressStiffness: Float,
    val snappyDamping: Float,
    val snappyStiffness: Float,
    val liquidDamping: Float,
    val liquidStiffness: Float,
    val heroDamping: Float,
    val heroStiffness: Float,
    val colorTransitionMs: Int,
    val sheetCascadeDurationMs: Int,
    val glintDurationMs: Int,
    val navDurationMultiplier: Float
) {
    fun <T> pressSpring(): SpringSpec<T> = spring(dampingRatio = pressDamping, stiffness = pressStiffness)
    fun <T> snappySpring(): SpringSpec<T> = spring(dampingRatio = snappyDamping, stiffness = snappyStiffness)
    fun <T> liquidSpring(): SpringSpec<T> = spring(dampingRatio = liquidDamping, stiffness = liquidStiffness)
    fun <T> heroPopSpring(): SpringSpec<T> = spring(dampingRatio = heroDamping, stiffness = heroStiffness)
}

private val PrecisionProfile = DeloMotionProfile(
    style = MotionStyle.PRECISION,
    pressDamping = 0.92f,
    pressStiffness = 560f,
    snappyDamping = 0.90f,
    snappyStiffness = 520f,
    liquidDamping = 0.92f,
    liquidStiffness = 460f,
    heroDamping = 0.88f,
    heroStiffness = 480f,
    colorTransitionMs = 220,
    sheetCascadeDurationMs = 260,
    glintDurationMs = 460,
    navDurationMultiplier = 0.78f
)

private val FluidProfile = DeloMotionProfile(
    style = MotionStyle.FLUID,
    pressDamping = 0.86f,
    pressStiffness = 380f,
    snappyDamping = 0.88f,
    snappyStiffness = 330f,
    liquidDamping = 0.88f,
    liquidStiffness = 280f,
    heroDamping = 0.84f,
    heroStiffness = 290f,
    colorTransitionMs = 340,
    sheetCascadeDurationMs = 420,
    glintDurationMs = 680,
    navDurationMultiplier = 1.05f
)

private val CinemaProfile = DeloMotionProfile(
    style = MotionStyle.CINEMA,
    pressDamping = 0.98f,
    pressStiffness = 210f,
    snappyDamping = 0.98f,
    snappyStiffness = 195f,
    liquidDamping = 0.97f,
    liquidStiffness = 175f,
    heroDamping = 0.96f,
    heroStiffness = 185f,
    colorTransitionMs = 560,
    sheetCascadeDurationMs = 680,
    glintDurationMs = 980,
    navDurationMultiplier = 1.38f
)

fun MotionStyle.profile(): DeloMotionProfile = when (this) {
    MotionStyle.PRECISION -> PrecisionProfile
    MotionStyle.FLUID -> FluidProfile
    MotionStyle.CINEMA -> CinemaProfile
}

val LocalDeloMotionProfile = compositionLocalOf { FluidProfile }

/**
 * Architectural motion tokens tuned for Apple-like 60–120fps precision:
 * zero-ghosting sequential fade-throughs, critically-damped springs,
 * and weighted iOS deceleration curves.
 */
object DeloMotion {
    val AppleEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
    val IosEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    val SilkEase = CubicBezierEasing(0.19f, 1f, 0.22f, 1f)
    val SettleEase = CubicBezierEasing(0.22f, 0.86f, 0.28f, 1f)

    fun <T> bouncySpring(
        dampingRatio: Float = 0.88f,
        stiffness: Float = 360f
    ) = spring<T>(
        dampingRatio = dampingRatio,
        stiffness = stiffness
    )

    fun <T> liquidSpring(stiffness: Float = 280f) = spring<T>(
        dampingRatio = 0.88f,
        stiffness = stiffness
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.90f,
        stiffness = 400f
    )

    fun <T> pressSpring() = spring<T>(
        dampingRatio = 0.90f,
        stiffness = 460f
    )

    fun <T> heroPopSpring() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = 320f
    )

    fun <T> smoothTween(durationMs: Int = 260) = tween<T>(
        durationMillis = durationMs,
        easing = IosEase
    )

    /**
     * Sequential fade-through with a subtle directional drift and zero scale warping.
     * Prevents transparent lists/cards from ghosting over one another during tab switches.
     */
    fun tabSwitchSpec(forward: Boolean, profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (92f * scale).toInt().coerceIn(70, 140)
        val delayMs = (42f * scale).toInt().coerceIn(28, 70)
        val inMs = (210f * scale).toInt().coerceIn(150, 310)
        val driftMs = (240f * scale).toInt().coerceIn(170, 350)
        val dir = if (forward) 1 else -1

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, delayMillis = delayMs, easing = IosEase)) +
                slideInHorizontally(tween(driftMs, delayMillis = delayMs, easing = IosEase)) { dir * it / 32 },
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)) +
                slideOutHorizontally(tween(outMs, easing = AppleEase)) { -dir * it / 48 },
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Clean fade-through with a whisper of scale depth for List <-> Grid or tool mode swaps.
     */
    fun viewToggleSpec(profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (85f * scale).toInt().coerceIn(65, 130)
        val delayMs = (36f * scale).toInt().coerceIn(24, 60)
        val inMs = (190f * scale).toInt().coerceIn(140, 280)

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, delayMillis = delayMs, easing = IosEase)) +
                scaleIn(tween(inMs, delayMillis = delayMs, easing = IosEase), initialScale = 0.988f),
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Crisp sequential dissolve for labels, titles, icons, and dialog bodies.
     */
    fun fadeThroughSpec(profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (80f * scale).toInt().coerceIn(60, 120)
        val delayMs = (30f * scale).toInt().coerceIn(20, 52)
        val inMs = (170f * scale).toInt().coerceIn(120, 250)

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, delayMillis = delayMs, easing = IosEase)),
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Ultra-crisp icon crossfade for nav bars and status indicators.
     */
    fun iconCrossfadeSpec(): ContentTransform =
        fadeIn(tween(150, easing = IosEase))
            .togetherWith(fadeOut(tween(90, easing = AppleEase)))

    fun topBarEnter(): EnterTransition =
        fadeIn(tween(220, easing = IosEase)) +
            slideInVertically(spring(dampingRatio = 0.92f, stiffness = 400f)) { -it / 4 }

    fun topBarExit(): ExitTransition =
        fadeOut(tween(160, easing = AppleEase)) +
            slideOutVertically(tween(180, easing = AppleEase)) { -it / 4 }

    fun bottomBarEnter(): EnterTransition =
        fadeIn(tween(220, easing = IosEase)) +
            slideInVertically(spring(dampingRatio = 0.92f, stiffness = 380f)) { it / 4 }

    fun bottomBarExit(): ExitTransition =
        fadeOut(tween(160, easing = AppleEase)) +
            slideOutVertically(tween(180, easing = AppleEase)) { it / 4 }
}
