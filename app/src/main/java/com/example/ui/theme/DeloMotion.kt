package com.example.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
    pressDamping = 0.90f,
    pressStiffness = 590f,
    snappyDamping = 0.89f,
    snappyStiffness = 540f,
    liquidDamping = 0.92f,
    liquidStiffness = 480f,
    heroDamping = 0.86f,
    heroStiffness = 500f,
    colorTransitionMs = 210,
    sheetCascadeDurationMs = 240,
    glintDurationMs = 440,
    navDurationMultiplier = 0.78f
)

private val FluidProfile = DeloMotionProfile(
    style = MotionStyle.FLUID,
    pressDamping = 0.84f,
    pressStiffness = 410f,
    snappyDamping = 0.87f,
    snappyStiffness = 350f,
    liquidDamping = 0.89f,
    liquidStiffness = 295f,
    heroDamping = 0.85f,
    heroStiffness = 310f,
    colorTransitionMs = 320,
    sheetCascadeDurationMs = 390,
    glintDurationMs = 640,
    navDurationMultiplier = 1.0f
)

private val CinemaProfile = DeloMotionProfile(
    style = MotionStyle.CINEMA,
    pressDamping = 0.97f,
    pressStiffness = 225f,
    snappyDamping = 0.97f,
    snappyStiffness = 210f,
    liquidDamping = 0.96f,
    liquidStiffness = 185f,
    heroDamping = 0.94f,
    heroStiffness = 200f,
    colorTransitionMs = 520,
    sheetCascadeDurationMs = 640,
    glintDurationMs = 920,
    navDurationMultiplier = 1.32f
)

fun MotionStyle.profile(): DeloMotionProfile = when (this) {
    MotionStyle.PRECISION -> PrecisionProfile
    MotionStyle.FLUID -> FluidProfile
    MotionStyle.CINEMA -> CinemaProfile
}

val LocalDeloMotionProfile = compositionLocalOf { FluidProfile }

/**
 * Architectural motion tokens tuned for smooth 60–120fps precision:
 * zero-ghosting sequential fade-throughs, critically-damped springs,
 * harmonic breathing loops, and weighted deceleration curves.
 */
object DeloMotion {
    val AppleEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
    val IosEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    val SilkEase = CubicBezierEasing(0.19f, 1f, 0.22f, 1f)
    val SettleEase = CubicBezierEasing(0.22f, 0.86f, 0.28f, 1f)
    val EmphasizedDecel = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val BreathEase = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

    fun <T> bouncySpring(
        dampingRatio: Float = 0.84f,
        stiffness: Float = 360f
    ) = spring<T>(
        dampingRatio = dampingRatio,
        stiffness = stiffness
    )

    fun <T> liquidSpring(stiffness: Float = 295f) = spring<T>(
        dampingRatio = 0.89f,
        stiffness = stiffness
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.88f,
        stiffness = 420f
    )

    fun <T> pressSpring() = spring<T>(
        dampingRatio = 0.88f,
        stiffness = 490f
    )

    fun <T> heroPopSpring() = spring<T>(
        dampingRatio = 0.85f,
        stiffness = 330f
    )

    fun <T> smoothTween(durationMs: Int = 250) = tween<T>(
        durationMillis = durationMs,
        easing = IosEase
    )

    /**
     * Sequential fade-through with a subtle directional drift and zero scale warping.
     * Prevents transparent lists/cards from ghosting over one another during tab switches.
     */
    fun tabSwitchSpec(forward: Boolean, profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (84f * scale).toInt().coerceIn(64, 128)
        val delayMs = (38f * scale).toInt().coerceIn(24, 62)
        val inMs = (200f * scale).toInt().coerceIn(145, 295)
        val driftMs = (240f * scale).toInt().coerceIn(170, 345)
        val dir = if (forward) 1 else -1

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, delayMillis = delayMs, easing = SilkEase)) +
                slideInHorizontally(tween(driftMs, delayMillis = delayMs, easing = EmphasizedDecel)) { dir * it / 30 },
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)) +
                slideOutHorizontally(tween(outMs, easing = AppleEase)) { -dir * it / 48 },
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Multi-step stage transition (e.g., Scanner Crop ↔ Enhance) with weighted lateral travel
     * and clean sequential crossfade so bitmaps never smear over one another.
     */
    fun stageSwitchSpec(forward: Boolean, profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (110f * scale).toInt().coerceIn(80, 165)
        val delayMs = (34f * scale).toInt().coerceIn(22, 58)
        val inMs = (240f * scale).toInt().coerceIn(175, 340)
        val dir = if (forward) 1 else -1

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, delayMillis = delayMs, easing = SilkEase)) +
                slideInHorizontally(tween(inMs + 30, delayMillis = delayMs, easing = EmphasizedDecel)) { dir * it / 7 } +
                scaleIn(tween(inMs, delayMillis = delayMs, easing = SilkEase), initialScale = 0.975f),
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)) +
                slideOutHorizontally(tween(outMs + 20, easing = AppleEase)) { -dir * it / 12 },
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Clean fade-through with a tactile touch of scale depth for List ↔ Grid or tool mode swaps.
     */
    fun viewToggleSpec(profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (80f * scale).toInt().coerceIn(60, 120)
        val delayMs = (32f * scale).toInt().coerceIn(20, 56)
        val inMs = (185f * scale).toInt().coerceIn(135, 270)

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, delayMillis = delayMs, easing = SilkEase)) +
                scaleIn(tween(inMs, delayMillis = delayMs, easing = EmphasizedDecel), initialScale = 0.978f),
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Crisp sequential dissolve for labels, titles, recognized text, and dialog bodies.
     */
    fun fadeThroughSpec(profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (75f * scale).toInt().coerceIn(55, 110)
        val delayMs = (28f * scale).toInt().coerceIn(18, 48)
        val inMs = (165f * scale).toInt().coerceIn(115, 240)

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, delayMillis = delayMs, easing = SilkEase)),
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Smooth expand + fade reveal for collapsible sections, range fields, and result cards.
     */
    fun revealExpand(profile: DeloMotionProfile): EnterTransition {
        val expandMs = (profile.colorTransitionMs * 0.82f).toInt().coerceIn(190, 420)
        val fadeMs = (profile.colorTransitionMs * 0.70f).toInt().coerceIn(150, 360)
        return expandVertically(tween(expandMs, easing = EmphasizedDecel)) +
            fadeIn(tween(fadeMs, delayMillis = 28, easing = SilkEase))
    }

    /**
     * Crisp fade + shrink collapse matching [revealExpand].
     */
    fun revealCollapse(profile: DeloMotionProfile): ExitTransition {
        val shrinkMs = (profile.colorTransitionMs * 0.65f).toInt().coerceIn(150, 320)
        val fadeMs = (profile.colorTransitionMs * 0.44f).toInt().coerceIn(110, 220)
        return fadeOut(tween(fadeMs, easing = AppleEase)) +
            shrinkVertically(tween(shrinkMs, easing = IosEase))
    }

    /**
     * Weighted floating-pill entrance for camera notices, status hints, and inline errors.
     */
    fun pillEnter(profile: DeloMotionProfile): EnterTransition {
        val scale = profile.navDurationMultiplier
        val ms = (200f * scale).toInt().coerceIn(145, 280)
        return fadeIn(tween(ms, easing = SilkEase)) +
            slideInVertically(spring(dampingRatio = 0.86f, stiffness = 420f)) { -it / 3 } +
            scaleIn(tween(ms, easing = EmphasizedDecel), initialScale = 0.94f)
    }

    /**
     * Clean floating-pill dismissal matching [pillEnter].
     */
    fun pillExit(profile: DeloMotionProfile): ExitTransition {
        val scale = profile.navDurationMultiplier
        val ms = (145f * scale).toInt().coerceIn(105, 210)
        return fadeOut(tween(ms, easing = AppleEase)) +
            slideOutVertically(tween(ms, easing = AppleEase)) { -it / 4 } +
            scaleOut(tween(ms, easing = AppleEase), targetScale = 0.95f)
    }

    /**
     * Ultra-crisp icon crossfade for nav bars and status indicators.
     */
    fun iconCrossfadeSpec(): ContentTransform =
        (fadeIn(tween(150, easing = SilkEase)) +
            scaleIn(tween(170, easing = EmphasizedDecel), initialScale = 0.88f))
            .togetherWith(
                fadeOut(tween(85, easing = AppleEase)) +
                    scaleOut(tween(85, easing = AppleEase), targetScale = 0.90f)
            )

    fun topBarEnter(): EnterTransition =
        fadeIn(tween(220, easing = SilkEase)) +
            slideInVertically(spring(dampingRatio = 0.90f, stiffness = 410f)) { -it / 4 }

    fun topBarExit(): ExitTransition =
        fadeOut(tween(155, easing = AppleEase)) +
            slideOutVertically(tween(175, easing = AppleEase)) { -it / 4 }

    fun bottomBarEnter(): EnterTransition =
        fadeIn(tween(220, easing = SilkEase)) +
            slideInVertically(spring(dampingRatio = 0.90f, stiffness = 390f)) { it / 4 }

    fun bottomBarExit(): ExitTransition =
        fadeOut(tween(155, easing = AppleEase)) +
            slideOutVertically(tween(175, easing = AppleEase)) { it / 4 }
}
