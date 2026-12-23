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
 * across flagship and budget Android phones without bouncy frame overshoot.
 */
object DeloMotion {
    val AppleEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val SilkEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    fun <T> liquidSpring(stiffness: Float = Spring.StiffnessMediumLow) = spring<T>(
        dampingRatio = 0.86f,
        stiffness = stiffness
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.90f,
        stiffness = 700f
    )

    fun <T> pressSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1800f
    )

    fun <T> smoothTween(durationMs: Int = 220) = tween<T>(
        durationMillis = durationMs,
        easing = AppleEase
    )

    fun topBarEnter(): EnterTransition =
        fadeIn(tween(220, easing = AppleEase)) +
            slideInVertically(tween(240, easing = AppleEase)) { -it / 2 }

    fun topBarExit(): ExitTransition =
        fadeOut(tween(180, easing = AppleEase)) +
            slideOutVertically(tween(200, easing = AppleEase)) { -it / 2 }

    fun bottomBarEnter(): EnterTransition =
        fadeIn(tween(220, easing = AppleEase)) +
            slideInVertically(tween(240, easing = AppleEase)) { it / 2 }

    fun bottomBarExit(): ExitTransition =
        fadeOut(tween(180, easing = AppleEase)) +
            slideOutVertically(tween(200, easing = AppleEase)) { it / 2 }
}
