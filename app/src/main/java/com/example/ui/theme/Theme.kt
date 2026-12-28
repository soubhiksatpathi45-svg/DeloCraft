package com.example.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.domain.model.ColorPalette
import com.example.domain.model.CornerStyle
import com.example.domain.model.GlassSurfaceStyle
import com.example.domain.model.MotionStyle
import com.example.domain.model.ThemeMode

val LocalDeloDarkTheme = compositionLocalOf { true }
val LocalReducedGlassEffects = compositionLocalOf { false }
val LocalDeloGlassStyle = compositionLocalOf { GlassSurfaceStyle.FROSTED }
val LocalDeloCornerStyle = compositionLocalOf { CornerStyle.SOFT }
val LocalDeloAmbientGlow = compositionLocalOf { true }
val LocalDeloCardCornerDp = compositionLocalOf<Dp> { 18.dp }

val DeloShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun DeloCraftTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    colorPalette: ColorPalette = ColorPalette.IMPERIAL_NAVY,
    motionStyle: MotionStyle = MotionStyle.FLUID,
    glassSurfaceStyle: GlassSurfaceStyle = GlassSurfaceStyle.FROSTED,
    cornerStyle: CornerStyle = CornerStyle.SOFT,
    ambientGlowEnabled: Boolean = true,
    reducedGlassEffects: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val paletteSpec = colorPalette.spec()
    val motionProfile = motionStyle.profile()
    val baseScheme = if (darkTheme) paletteSpec.darkScheme else paletteSpec.lightScheme

    val colorAnimSpec = tween<Color>(
        durationMillis = if (reducedGlassEffects) 0 else motionProfile.colorTransitionMs,
        easing = DeloMotion.SilkEase
    )

    // Animate corner radii when switching Sharp <-> Soft <-> Pill for fluid architectural morphing.
    val radiusAnimSpec = if (reducedGlassEffects) tween<Dp>(0) else motionProfile.liquidSpring()
    val targetXs = when (cornerStyle) {
        CornerStyle.SHARP -> 4.dp
        CornerStyle.SOFT -> 8.dp
        CornerStyle.ROUNDED -> 12.dp
    }
    val targetSm = when (cornerStyle) {
        CornerStyle.SHARP -> 6.dp
        CornerStyle.SOFT -> 12.dp
        CornerStyle.ROUNDED -> 18.dp
    }
    val targetMd = when (cornerStyle) {
        CornerStyle.SHARP -> 8.dp
        CornerStyle.SOFT -> 18.dp
        CornerStyle.ROUNDED -> 24.dp
    }
    val targetLg = when (cornerStyle) {
        CornerStyle.SHARP -> 12.dp
        CornerStyle.SOFT -> 22.dp
        CornerStyle.ROUNDED -> 28.dp
    }
    val targetXl = when (cornerStyle) {
        CornerStyle.SHARP -> 14.dp
        CornerStyle.SOFT -> 28.dp
        CornerStyle.ROUNDED -> 34.dp
    }
    val xsCorner by animateDpAsState(targetXs, radiusAnimSpec, label = "shape_xs")
    val smCorner by animateDpAsState(targetSm, radiusAnimSpec, label = "shape_sm")
    val mdCorner by animateDpAsState(targetMd, radiusAnimSpec, label = "shape_md")
    val lgCorner by animateDpAsState(targetLg, radiusAnimSpec, label = "shape_lg")
    val xlCorner by animateDpAsState(targetXl, radiusAnimSpec, label = "shape_xl")

    val animatedShapes = Shapes(
        extraSmall = RoundedCornerShape(xsCorner.coerceAtLeast(0.dp)),
        small = RoundedCornerShape(smCorner.coerceAtLeast(0.dp)),
        medium = RoundedCornerShape(mdCorner.coerceAtLeast(0.dp)),
        large = RoundedCornerShape(lgCorner.coerceAtLeast(0.dp)),
        extraLarge = RoundedCornerShape(xlCorner.coerceAtLeast(0.dp))
    )

    // Animate every primary, content, surface-container, and outline token together so
    // switching Light <-> Dark or palettes never flashes mismatched text or icon contrast.
    val animPrimary by animateColorAsState(baseScheme.primary, colorAnimSpec, label = "theme_primary")
    val animOnPrimary by animateColorAsState(baseScheme.onPrimary, colorAnimSpec, label = "theme_on_primary")
    val animPrimaryContainer by animateColorAsState(baseScheme.primaryContainer, colorAnimSpec, label = "theme_primary_c")
    val animOnPrimaryContainer by animateColorAsState(baseScheme.onPrimaryContainer, colorAnimSpec, label = "theme_on_primary_c")
    val animSecondary by animateColorAsState(baseScheme.secondary, colorAnimSpec, label = "theme_secondary")
    val animOnSecondary by animateColorAsState(baseScheme.onSecondary, colorAnimSpec, label = "theme_on_secondary")
    val animSecondaryContainer by animateColorAsState(baseScheme.secondaryContainer, colorAnimSpec, label = "theme_secondary_c")
    val animOnSecondaryContainer by animateColorAsState(baseScheme.onSecondaryContainer, colorAnimSpec, label = "theme_on_secondary_c")
    val animTertiary by animateColorAsState(baseScheme.tertiary, colorAnimSpec, label = "theme_tertiary")
    val animOnTertiary by animateColorAsState(baseScheme.onTertiary, colorAnimSpec, label = "theme_on_tertiary")
    val animBackground by animateColorAsState(baseScheme.background, colorAnimSpec, label = "theme_bg")
    val animOnBackground by animateColorAsState(baseScheme.onBackground, colorAnimSpec, label = "theme_on_bg")
    val animSurface by animateColorAsState(baseScheme.surface, colorAnimSpec, label = "theme_surface")
    val animOnSurface by animateColorAsState(baseScheme.onSurface, colorAnimSpec, label = "theme_on_surface")
    val animSurfaceVariant by animateColorAsState(baseScheme.surfaceVariant, colorAnimSpec, label = "theme_surface_v")
    val animOnSurfaceVariant by animateColorAsState(baseScheme.onSurfaceVariant, colorAnimSpec, label = "theme_on_surface_v")
    val animContainerLowest by animateColorAsState(baseScheme.surfaceContainerLowest, colorAnimSpec, label = "theme_sc_lowest")
    val animContainerLow by animateColorAsState(baseScheme.surfaceContainerLow, colorAnimSpec, label = "theme_sc_low")
    val animContainer by animateColorAsState(baseScheme.surfaceContainer, colorAnimSpec, label = "theme_sc")
    val animContainerHigh by animateColorAsState(baseScheme.surfaceContainerHigh, colorAnimSpec, label = "theme_sc_high")
    val animContainerHighest by animateColorAsState(baseScheme.surfaceContainerHighest, colorAnimSpec, label = "theme_sc_highest")
    val animOutline by animateColorAsState(baseScheme.outline, colorAnimSpec, label = "theme_outline")
    val animOutlineVariant by animateColorAsState(baseScheme.outlineVariant, colorAnimSpec, label = "theme_outline_v")
    val animError by animateColorAsState(baseScheme.error, colorAnimSpec, label = "theme_error")
    val animOnError by animateColorAsState(baseScheme.onError, colorAnimSpec, label = "theme_on_error")

    val colorScheme = baseScheme.copy(
        primary = animPrimary,
        onPrimary = animOnPrimary,
        primaryContainer = animPrimaryContainer,
        onPrimaryContainer = animOnPrimaryContainer,
        secondary = animSecondary,
        onSecondary = animOnSecondary,
        secondaryContainer = animSecondaryContainer,
        onSecondaryContainer = animOnSecondaryContainer,
        tertiary = animTertiary,
        onTertiary = animOnTertiary,
        background = animBackground,
        onBackground = animOnBackground,
        surface = animSurface,
        onSurface = animOnSurface,
        surfaceVariant = animSurfaceVariant,
        onSurfaceVariant = animOnSurfaceVariant,
        surfaceContainerLowest = animContainerLowest,
        surfaceContainerLow = animContainerLow,
        surfaceContainer = animContainer,
        surfaceContainerHigh = animContainerHigh,
        surfaceContainerHighest = animContainerHighest,
        outline = animOutline,
        outlineVariant = animOutlineVariant,
        error = animError,
        onError = animOnError
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalDeloDarkTheme provides darkTheme,
        LocalReducedGlassEffects provides reducedGlassEffects,
        LocalDeloPalette provides paletteSpec,
        LocalDeloMotionProfile provides motionProfile,
        LocalDeloGlassStyle provides glassSurfaceStyle,
        LocalDeloCornerStyle provides cornerStyle,
        LocalDeloAmbientGlow provides ambientGlowEnabled,
        LocalDeloCardCornerDp provides mdCorner.coerceAtLeast(0.dp)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DeloTypography,
            shapes = animatedShapes
        ) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
                content()
            }
        }
    }
}
