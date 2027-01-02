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
    pressDamping = 0.92f,
    pressStiffness = 720f,
    snappyDamping = 0.91f,
    snappyStiffness = 660f,
    liquidDamping = 0.93f,
    liquidStiffness = 580f,
    heroDamping = 0.86f,
    heroStiffness = 600f,
    colorTransitionMs = 140,
    sheetCascadeDurationMs = 170,
    glintDurationMs = 320,
    navDurationMultiplier = 0.65f
)

private val FluidProfile = DeloMotionProfile(
    style = MotionStyle.FLUID,
    pressDamping = 0.86f,
    pressStiffness = 560f,
    snappyDamping = 0.88f,
    snappyStiffness = 480f,
    liquidDamping = 0.90f,
    liquidStiffness = 420f,
    heroDamping = 0.85f,
    heroStiffness = 440f,
    colorTransitionMs = 190,
    sheetCascadeDurationMs = 230,
    glintDurationMs = 380,
    navDurationMultiplier = 0.80f
)

private val CinemaProfile = DeloMotionProfile(
    style = MotionStyle.CINEMA,
    pressDamping = 0.96f,
    pressStiffness = 310f,
    snappyDamping = 0.96f,
    snappyStiffness = 285f,
    liquidDamping = 0.95f,
    liquidStiffness = 250f,
    heroDamping = 0.94f,
    heroStiffness = 265f,
    colorTransitionMs = 340,
    sheetCascadeDurationMs = 420,
    glintDurationMs = 640,
    navDurationMultiplier = 1.06f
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
        val outMs = (75f * scale).toInt().coerceIn(50, 110)
        val inMs = (165f * scale).toInt().coerceIn(115, 225)
        val driftMs = (190f * scale).toInt().coerceIn(135, 255)
        val dir = if (forward) 1 else -1

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, easing = SilkEase)) +
                slideInHorizontally(tween(driftMs, easing = EmphasizedDecel)) { dir * it / 32 },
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
        val outMs = (85f * scale).toInt().coerceIn(60, 130)
        val inMs = (185f * scale).toInt().coerceIn(130, 255)
        val dir = if (forward) 1 else -1

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, easing = SilkEase)) +
                slideInHorizontally(tween(inMs + 20, easing = EmphasizedDecel)) { dir * it / 9 },
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)) +
                slideOutHorizontally(tween(outMs + 15, easing = AppleEase)) { -dir * it / 14 },
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Clean fade-through for List ↔ Grid or tool mode swaps with zero delay.
     */
    fun viewToggleSpec(profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (65f * scale).toInt().coerceIn(45, 95)
        val inMs = (145f * scale).toInt().coerceIn(105, 200)

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, easing = SilkEase)),
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Crisp sequential dissolve for labels, titles, recognized text, and dialog bodies.
     */
    fun fadeThroughSpec(profile: DeloMotionProfile): ContentTransform {
        val scale = profile.navDurationMultiplier
        val outMs = (60f * scale).toInt().coerceIn(45, 90)
        val inMs = (130f * scale).toInt().coerceIn(95, 185)

        return ContentTransform(
            targetContentEnter = fadeIn(tween(inMs, easing = SilkEase)),
            initialContentExit = fadeOut(tween(outMs, easing = AppleEase)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Smooth expand + fade reveal for collapsible sections, range fields, and result cards.
     */
    fun revealExpand(profile: DeloMotionProfile): EnterTransition {
        val expandMs = (profile.colorTransitionMs * 0.80f).toInt().coerceIn(130, 260)
        val fadeMs = (profile.colorTransitionMs * 0.68f).toInt().coerceIn(110, 220)
        return expandVertically(tween(expandMs, easing = EmphasizedDecel)) +
            fadeIn(tween(fadeMs, easing = SilkEase))
    }

    /**
     * Crisp fade + shrink collapse matching [revealExpand].
     */
    fun revealCollapse(profile: DeloMotionProfile): ExitTransition {
        val shrinkMs = (profile.colorTransitionMs * 0.62f).toInt().coerceIn(110, 220)
        val fadeMs = (profile.colorTransitionMs * 0.42f).toInt().coerceIn(85, 165)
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
