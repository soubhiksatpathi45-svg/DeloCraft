package com.example.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically

/**
 * Centralized hardware-friendly motion tokens tuned for 60–120fps smoothness
 * with responsive, Apple-inspired bouncy spring physics.
 */
object DeloMotion {
    val AppleEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val SilkEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    fun <T> bouncySpring(
        dampingRatio: Float = 0.50f,
        stiffness: Float = 360f
    ) = spring<T>(
        dampingRatio = dampingRatio,
        stiffness = stiffness
    )

    fun <T> liquidSpring(stiffness: Float = 280f) = spring<T>(
        dampingRatio = 0.62f,
        stiffness = stiffness
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.56f,
        stiffness = 380f
    )

    fun <T> pressSpring() = spring<T>(
        dampingRatio = 0.46f,
        stiffness = 460f
    )

    fun <T> heroPopSpring() = spring<T>(
        dampingRatio = 0.42f,
        stiffness = 310f
    )

    fun <T> smoothTween(durationMs: Int = 320) = tween<T>(
        durationMillis = durationMs,
        easing = SilkEase
    )

    fun topBarEnter(): EnterTransition =
        fadeIn(tween(240, easing = SilkEase)) +
            slideInVertically(spring(dampingRatio = 0.68f, stiffness = 340f)) { -it * 2 / 3 }

    fun topBarExit(): ExitTransition =
        fadeOut(tween(200, easing = AppleEase)) +
            slideOutVertically(tween(240, easing = AppleEase)) { -it * 2 / 3 }

    fun bottomBarEnter(): EnterTransition =
        fadeIn(tween(240, easing = SilkEase)) +
            slideInVertically(spring(dampingRatio = 0.66f, stiffness = 320f)) { it * 2 / 3 }

    fun bottomBarExit(): ExitTransition =
        fadeOut(tween(200, easing = AppleEase)) +
            slideOutVertically(tween(240, easing = AppleEase)) { it * 2 / 3 }
}
