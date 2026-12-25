package com.example.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically

/**
 * Refined Apple-inspired motion tokens tuned for silky 60–120fps smoothness:
 * critically-damped springs and long-tail bezier curves with zero jitter.
 */
object DeloMotion {
    val AppleEase = CubicBezierEasing(0.22f, 0.1f, 0.25f, 1f)
    val SilkEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val SettleEase = CubicBezierEasing(0.20f, 0.90f, 0.28f, 1f)

    fun <T> bouncySpring(
        dampingRatio: Float = 0.80f,
        stiffness: Float = 320f
    ) = spring<T>(
        dampingRatio = dampingRatio,
        stiffness = stiffness
    )

    fun <T> liquidSpring(stiffness: Float = 280f) = spring<T>(
        dampingRatio = 0.84f,
        stiffness = stiffness
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.84f,
        stiffness = 340f
    )

    fun <T> pressSpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = 400f
    )

    fun <T> heroPopSpring() = spring<T>(
        dampingRatio = 0.74f,
        stiffness = 300f
    )

    fun <T> smoothTween(durationMs: Int = 300) = tween<T>(
        durationMillis = durationMs,
        easing = SilkEase
    )

    fun topBarEnter(): EnterTransition =
        fadeIn(tween(260, easing = SilkEase)) +
            slideInVertically(spring(dampingRatio = 0.86f, stiffness = 320f)) { -it / 3 }

    fun topBarExit(): ExitTransition =
        fadeOut(tween(200, easing = AppleEase)) +
            slideOutVertically(tween(240, easing = AppleEase)) { -it / 3 }

    fun bottomBarEnter(): EnterTransition =
        fadeIn(tween(260, easing = SilkEase)) +
            slideInVertically(spring(dampingRatio = 0.86f, stiffness = 300f)) { it / 3 }

    fun bottomBarExit(): ExitTransition =
        fadeOut(tween(200, easing = AppleEase)) +
            slideOutVertically(tween(240, easing = AppleEase)) { it / 3 }
}
