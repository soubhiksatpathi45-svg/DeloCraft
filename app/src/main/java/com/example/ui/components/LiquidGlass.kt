package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.GlassSurfaceStyle
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloAmbientGlow
import com.example.ui.theme.LocalDeloCardCornerDp
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalDeloGlassStyle
import com.example.ui.theme.LocalDeloMotionProfile
import com.example.ui.theme.LocalDeloPalette
import com.example.ui.theme.LocalReducedGlassEffects

/**
 * Atmospheric Liquid Glass backdrop with deep midnight tones (or frosted daylight mist)
 * and subtle radial light orbs while explicitly providing readable LocalContentColor.
 */
@Composable
fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current
    val palette = LocalDeloPalette.current
    val motion = LocalDeloMotionProfile.current
    val scheme = MaterialTheme.colorScheme

    val bgTopColor by animateColorAsState(
        targetValue = if (isDark) palette.darkBgTop else palette.lightBgTop,
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "bg_top"
    )
    val bgMidColor by animateColorAsState(
        targetValue = if (isDark) palette.darkBgMid else palette.lightBgMid,
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "bg_mid"
    )
    val bgBottomColor by animateColorAsState(
        targetValue = if (isDark) palette.darkBgBottom else palette.lightBgBottom,
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "bg_bottom"
    )
    val bgBrush = remember(bgTopColor, bgMidColor, bgBottomColor) {
        Brush.verticalGradient(colors = listOf(bgTopColor, bgMidColor, bgBottomColor))
    }

    val glassStyle = LocalDeloGlassStyle.current
    val ambientGlowEnabled = LocalDeloAmbientGlow.current
    val targetGlowStrength = when {
        reducedEffects || !ambientGlowEnabled || glassStyle == GlassSurfaceStyle.MATTE -> 0f
        glassStyle == GlassSurfaceStyle.CRYSTAL -> 1.38f
        else -> 1f
    }
    val glowStrength by animateFloatAsState(
        targetValue = targetGlowStrength,
        animationSpec = tween(
            durationMillis = if (reducedEffects) 0 else motion.colorTransitionMs,
            easing = DeloMotion.SilkEase
        ),
        label = "backdrop_glow_strength"
    )

    val lightingModifier = if (reducedEffects || glowStrength <= 0.005f) {
        Modifier
    } else {
        val crownTint = scheme.primary
        val cornerTint = scheme.secondary
        val glintTint = scheme.tertiary
        val strength = glowStrength
        Modifier.drawWithCache {
            val crownCenter = Offset(size.width * 0.22f, -size.height * 0.04f)
            val crownRadius = (size.width * 0.92f).coerceAtLeast(1f)
            val crownBrush = Brush.radialGradient(
                colors = listOf(
                    crownTint.copy(alpha = ((if (isDark) 0.12f else 0.06f) * strength).coerceIn(0f, 0.26f)),
                    Color.Transparent
                ),
                center = crownCenter,
                radius = crownRadius
            )
            val cornerCenter = Offset(size.width * 0.94f, size.height * 0.96f)
            val cornerRadius = (size.width * 0.72f).coerceAtLeast(1f)
            val cornerBrush = Brush.radialGradient(
                colors = listOf(
                    cornerTint.copy(alpha = ((if (isDark) 0.075f else 0.04f) * strength).coerceIn(0f, 0.18f)),
                    Color.Transparent
                ),
                center = cornerCenter,
                radius = cornerRadius
            )
            val edgeHairline = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    glintTint.copy(alpha = ((if (isDark) 0.24f else 0.22f) * strength).coerceIn(0f, 0.48f)),
                    Color.Transparent
                )
            )
            val vignetteCenter = Offset(size.width * 0.5f, size.height * 0.42f)
            val vignetteRadius = (kotlin.math.max(size.width, size.height) * 0.88f).coerceAtLeast(1f)
            val vignetteBrush = Brush.radialGradient(
                colors = if (isDark) {
                    listOf(Color.Transparent, Color.Black.copy(alpha = (0.20f * strength).coerceIn(0f, 0.30f)))
                } else {
                    listOf(Color.White.copy(alpha = (0.34f * strength).coerceIn(0f, 0.46f)), Color.Transparent)
                },
                center = vignetteCenter,
                radius = vignetteRadius
            )
            onDrawBehind {
                drawCircle(brush = crownBrush, radius = crownRadius, center = crownCenter)
                drawCircle(brush = cornerBrush, radius = cornerRadius, center = cornerCenter)
                drawRect(brush = vignetteBrush)
                drawLine(
                    brush = edgeHairline,
                    start = Offset(0f, 0.5f),
                    end = Offset(size.width, 0.5f),
                    strokeWidth = 1f
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(brush = bgBrush)
            .then(lightingModifier),
        contentAlignment = contentAlignment
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

/**
 * High-legibility translucent Liquid Glass card with multi-stop glass fill, specular rim border,
 * explicit onSurface content color, mouse hover feedback, and TV/keyboard focus ring.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(LocalDeloCardCornerDp.current),
    accentBorderColor: Color? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current
    val glassStyle = LocalDeloGlassStyle.current
    val useFlatMatte = reducedEffects || glassStyle == GlassSurfaceStyle.MATTE
    val isCrystal = glassStyle == GlassSurfaceStyle.CRYSTAL && !reducedEffects
    val palette = LocalDeloPalette.current
    val motion = LocalDeloMotionProfile.current
    val scheme = MaterialTheme.colorScheme
    val isInteractive = onClick != null || onLongClick != null
    val interactionSource = if (isInteractive) remember { MutableInteractionSource() } else null
    val pressed = if (interactionSource != null) interactionSource.collectIsPressedAsState().value else false
    val hovered = if (interactionSource != null) interactionSource.collectIsHoveredAsState().value else false
    var focused by remember { mutableStateOf(false) }

    val scaleState = if (isInteractive) {
        animateFloatAsState(
            targetValue = when {
                pressed -> 0.978f
                focused || hovered -> 1.008f
                else -> 1f
            },
            animationSpec = motion.pressSpring(),
            label = "glass_press"
        )
    } else null

    val targetFill = if (isDark) {
        when {
            selected -> palette.darkCardSelected
            hovered || focused -> palette.darkCardHover
            else -> palette.darkCardFill
        }.copy(
            alpha = when {
                useFlatMatte -> 1f
                isCrystal -> 0.84f
                else -> 0.93f
            }
        )
    } else {
        when {
            selected -> palette.lightCardSelected
            hovered || focused -> palette.lightCardHover
            else -> palette.lightCardFill
        }
    }
    val fillColor by animateColorAsState(
        targetValue = targetFill,
        animationSpec = tween(if (reducedEffects) 0 else motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "glass_fill"
    )
    val focusColor = palette.focusRim(isDark)
    val targetBorder = when {
        focused -> focusColor
        selected -> (accentBorderColor ?: scheme.primary).copy(alpha = 0.85f)
        hovered -> focusColor.copy(alpha = 0.55f)
        isDark -> palette.darkCardBorder
        else -> palette.lightCardBorder
    }
    val borderColor by animateColorAsState(
        targetValue = targetBorder,
        animationSpec = tween(if (reducedEffects) 0 else motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "glass_border"
    )
    val borderWidth = when {
        focused -> 1.75.dp
        selected || hovered -> 1.dp
        isCrystal -> 0.85.dp
        else -> 0.5.dp
    }

    val backgroundModifier = if (useFlatMatte) {
        Modifier
            .background(fillColor, shape)
            .border(width = borderWidth, color = borderColor, shape = shape)
    } else {
        val specularBorder = Brush.linearGradient(
            colors = listOf(
                if (selected || hovered || focused) borderColor else scheme.tertiary.copy(
                    alpha = if (isCrystal) {
                        if (isDark) 0.52f else 0.45f
                    } else {
                        if (isDark) 0.30f else 0.28f
                    }
                ),
                borderColor,
                if (isDark) scheme.primary.copy(alpha = if (selected || isCrystal) 0.48f else 0.18f)
                else scheme.primary.copy(alpha = if (selected || isCrystal) 0.38f else 0.14f)
            )
        )
        val topSheen = if (isDark) {
            Color.White.copy(alpha = if (isCrystal) 0.18f else 0.09f)
        } else {
            scheme.primary.copy(alpha = if (isCrystal) 0.15f else 0.08f)
        }
        Modifier
            .background(fillColor, shape)
            .drawWithCache {
                val sheenBrush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, topSheen, Color.Transparent)
                )
                onDrawBehind {
                    drawLine(
                        brush = sheenBrush,
                        start = Offset(size.width * 0.06f, 0.5f),
                        end = Offset(size.width * 0.94f, 0.5f),
                        strokeWidth = if (isCrystal) 1.5f else 1f
                    )
                }
            }
            .border(width = borderWidth, brush = specularBorder, shape = shape)
    }

    val cardShadowModifier = if (!isDark && !useFlatMatte) {
        Modifier.shadow(
            elevation = when {
                selected || hovered || focused -> if (isCrystal) 8.dp else 6.dp
                isCrystal -> 4.dp
                else -> 2.dp
            },
            shape = shape,
            ambientColor = scheme.onBackground.copy(alpha = 0.06f),
            spotColor = scheme.primary.copy(alpha = if (selected || hovered || isCrystal) 0.18f else 0.08f)
        )
    } else Modifier

    val interactiveModifier = if (isInteractive && interactionSource != null) {
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .focusable(interactionSource = interactionSource)
            .hoverable(interactionSource = interactionSource)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick
            )
    } else Modifier

    val scaleModifier = if (scaleState != null) {
        Modifier.graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
    } else Modifier

    Box(
        modifier = modifier
            .then(scaleModifier)
            .then(cardShadowModifier)
            .clip(shape)
            .then(backgroundModifier)
            .then(interactiveModifier)
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

/**
 * Circular Liquid Glass well used for Quick Action buttons with TV focus and hover feedback.
 */
@Composable
fun LiquidGlassCircleWell(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current
    val palette = LocalDeloPalette.current
    val motion = LocalDeloMotionProfile.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val scaleState = animateFloatAsState(
        targetValue = when {
            pressed -> 0.90f
            focused || hovered -> 1.06f
            else -> 1f
        },
        animationSpec = motion.pressSpring(),
        label = "circle_glass_press"
    )

    val fill by animateColorAsState(
        targetValue = if (isDark) {
            if (hovered || focused) palette.darkCardHover else palette.darkCardFill
        } else {
            if (hovered || focused) palette.lightCardHover else palette.lightCardFill
        },
        animationSpec = tween(if (reducedEffects) 0 else motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "circle_glass_fill"
    )
    val rim by animateColorAsState(
        targetValue = when {
            focused -> palette.focusRim(isDark)
            hovered -> palette.focusRim(isDark).copy(alpha = 0.56f)
            isDark -> palette.darkCardBorder
            else -> palette.lightCardBorder
        },
        animationSpec = tween(if (reducedEffects) 0 else motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "circle_glass_rim"
    )
    val scheme = MaterialTheme.colorScheme
    val circleSurfaceModifier = if (reducedEffects) {
        Modifier
            .background(fill, CircleShape)
            .border(if (focused) 1.75.dp else 0.5.dp, rim, CircleShape)
    } else {
        val wellBrush = Brush.verticalGradient(
            colors = if (isDark) {
                listOf(fill.copy(alpha = 1f), palette.darkBgMid.copy(alpha = 0.94f))
            } else {
                listOf(Color.White, scheme.surfaceContainerLow)
            }
        )
        val rimBrush = Brush.verticalGradient(
            colors = if (isDark) {
                listOf(
                    if (focused) palette.focusRim(true) else Color.White.copy(alpha = 0.24f),
                    rim
                )
            } else {
                listOf(
                    if (focused) palette.focusRim(false) else scheme.primary.copy(alpha = 0.18f),
                    rim
                )
            }
        )
        Modifier
            .background(wellBrush, CircleShape)
            .border(if (focused) 1.75.dp else 0.7.dp, rimBrush, CircleShape)
    }

    val circleShadowModifier = if (!isDark && !reducedEffects) {
        Modifier.shadow(
            elevation = if (hovered || focused) 6.dp else 2.5.dp,
            shape = CircleShape,
            ambientColor = scheme.onBackground.copy(alpha = 0.06f),
            spotColor = scheme.primary.copy(alpha = 0.16f)
        )
    } else Modifier

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .size(size)
            .then(circleShadowModifier)
            .clip(CircleShape)
            .then(circleSurfaceModifier)
            .onFocusChanged { focused = it.isFocused }
            .focusable(interactionSource = interactionSource)
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

enum class BottomSection {
    HOME,
    FILES
}

@Composable
fun LiquidGlassBottomBar(
    currentSection: BottomSection,
    onSelectSection: (BottomSection) -> Unit,
    onCreateClick: () -> Unit,
    modifier: Modifier = Modifier,
    isWatch: Boolean = false
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current
    val palette = LocalDeloPalette.current
    val motion = LocalDeloMotionProfile.current
    val primaryAccent = MaterialTheme.colorScheme.primary
    val orbBrush = remember(isDark, palette) {
        Brush.linearGradient(
            colors = if (isDark) {
                listOf(palette.createOrbStartDark, palette.createOrbEndDark)
            } else {
                listOf(palette.createOrbStartLight, palette.createOrbEndLight)
            }
        )
    }
    val barBg by animateColorAsState(
        targetValue = palette.barBg(isDark).copy(alpha = 0.96f),
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "bottom_bar_bg"
    )
    val topRim by animateColorAsState(
        targetValue = palette.barRim(isDark),
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "bottom_bar_rim"
    )
    val orbContentColor by animateColorAsState(
        targetValue = palette.createOrbContent(isDark),
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "bottom_orb_content"
    )
    val orbInteraction = remember { MutableInteractionSource() }
    val orbPressed by orbInteraction.collectIsPressedAsState()
    val orbHovered by orbInteraction.collectIsHoveredAsState()
    var orbFocused by remember { mutableStateOf(false) }
    val orbScale by animateFloatAsState(
        targetValue = when {
            orbPressed -> 0.93f
            orbFocused || orbHovered -> 1.04f
            else -> 1f
        },
        animationSpec = motion.pressSpring(),
        label = "create_orb_scale"
    )
    val orbIconRotation by animateFloatAsState(
        targetValue = when {
            orbPressed -> 45f
            orbFocused || orbHovered -> 90f
            else -> 0f
        },
        animationSpec = motion.snappySpring(),
        label = "create_orb_rotate"
    )

    if (isWatch) {
        // Watch-safe minimalist bar: 48dp touch targets, no overlapping FAB
        Row(
            modifier = modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(52.dp)
                .background(barBg)
                .drawBehind {
                    drawLine(
                        color = topRim,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 0.75.dp.toPx()
                    )
                }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            WatchBarIconButton(
                selected = currentSection == BottomSection.HOME,
                icon = if (currentSection == BottomSection.HOME) Icons.Filled.SpaceDashboard else Icons.Outlined.SpaceDashboard,
                contentDescription = "Home",
                tag = "bottom_nav_home",
                onClick = { onSelectSection(BottomSection.HOME) }
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .padding(6.dp)
                    .graphicsLayer {
                        scaleX = orbScale
                        scaleY = orbScale
                    }
                    .clip(CircleShape)
                    .background(primaryAccent)
                    .onFocusChanged { orbFocused = it.isFocused }
                    .focusable(interactionSource = orbInteraction)
                    .clickable(
                        interactionSource = orbInteraction,
                        indication = androidx.compose.material3.ripple(bounded = true),
                        role = Role.Button,
                        onClick = onCreateClick
                    )
                    .testTag("home_fab_create"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Create PDF",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            WatchBarIconButton(
                selected = currentSection == BottomSection.FILES,
                icon = if (currentSection == BottomSection.FILES) Icons.Filled.FolderCopy else Icons.Outlined.FolderCopy,
                contentDescription = "Files",
                tag = "bottom_nav_files",
                onClick = { onSelectSection(BottomSection.FILES) }
            )
        }
        return
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(barBg)
                .drawBehind {
                    drawLine(
                        color = topRim,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 0.75.dp.toPx()
                    )
                }
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BottomNavTabItem(
                label = "Home",
                selected = currentSection == BottomSection.HOME,
                selectedIcon = Icons.Filled.SpaceDashboard,
                unselectedIcon = Icons.Outlined.SpaceDashboard,
                tag = "bottom_nav_home",
                onClick = { onSelectSection(BottomSection.HOME) },
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(84.dp))

            BottomNavTabItem(
                label = "Files",
                selected = currentSection == BottomSection.FILES,
                selectedIcon = Icons.Filled.FolderCopy,
                unselectedIcon = Icons.Outlined.FolderCopy,
                tag = "bottom_nav_files",
                onClick = { onSelectSection(BottomSection.FILES) },
                modifier = Modifier.weight(1f)
            )
        }

        Box(
            modifier = Modifier
                .offset(y = (-20).dp)
                .graphicsLayer {
                    scaleX = orbScale
                    scaleY = orbScale
                }
                .size(56.dp)
                .shadow(
                    elevation = if (isDark) 8.dp else 10.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.20f),
                    spotColor = primaryAccent.copy(alpha = 0.36f)
                )
                .clip(CircleShape)
                .background(orbBrush, CircleShape)
                .border(
                    width = if (orbFocused) 2.dp else 0.9.dp,
                    color = if (orbFocused) Color.White else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.50f),
                    shape = CircleShape
                )
                .onFocusChanged { orbFocused = it.isFocused }
                .focusable(interactionSource = orbInteraction)
                .hoverable(interactionSource = orbInteraction)
                .clickable(
                    interactionSource = orbInteraction,
                    indication = androidx.compose.material3.ripple(bounded = true),
                    role = Role.Button,
                    onClick = onCreateClick
                )
                .testTag("home_fab_create"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Create PDF",
                tint = orbContentColor,
                modifier = Modifier
                    .size(28.dp)
                    .graphicsLayer { rotationZ = orbIconRotation }
            )
        }
    }
}

@Composable
private fun WatchBarIconButton(
    selected: Boolean,
    icon: ImageVector,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val tint = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (selected) activeColor.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Responsive Navigation Rail for Tablets, Foldables, Chromebooks, and Android TV.
 */
@Composable
fun LiquidGlassNavigationRail(
    currentSection: BottomSection,
    isTv: Boolean,
    onSelectSection: (BottomSection) -> Unit,
    onCreateClick: () -> Unit,
    onToolsHubClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPrivacyClick: () -> Unit = {},
    onOpenSourceClick: () -> Unit = {}
) {
    val isDark = LocalDeloDarkTheme.current
    val palette = LocalDeloPalette.current
    val motion = LocalDeloMotionProfile.current
    val primaryAccent = MaterialTheme.colorScheme.primary
    val orbBrush = remember(isDark, palette) {
        Brush.linearGradient(
            colors = if (isDark) {
                listOf(palette.createOrbStartDark, palette.createOrbEndDark)
            } else {
                listOf(palette.createOrbStartLight, palette.createOrbEndLight)
            }
        )
    }
    val railBg by animateColorAsState(
        targetValue = palette.barBg(isDark).copy(alpha = 0.96f),
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "rail_bg_color"
    )
    val rightRim by animateColorAsState(
        targetValue = palette.barRim(isDark),
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "rail_rim_color"
    )
    val orbContentColor by animateColorAsState(
        targetValue = palette.createOrbContent(isDark),
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "rail_orb_content"
    )
    val orbInteraction = remember { MutableInteractionSource() }
    val orbPressed by orbInteraction.collectIsPressedAsState()
    var orbFocused by remember { mutableStateOf(false) }
    val orbScale by animateFloatAsState(
        targetValue = if (orbPressed) 0.90f else 1f,
        animationSpec = motion.pressSpring(),
        label = "rail_create_scale"
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(if (isTv) 104.dp else 84.dp)
            .background(railBg)
            .drawBehind {
                drawLine(
                    color = rightRim,
                    start = Offset(size.width, 0f),
                    end = Offset(size.width, size.height),
                    strokeWidth = 0.75.dp.toPx()
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = if (isTv) 24.dp else 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .graphicsLayer {
                    scaleX = orbScale
                    scaleY = orbScale
                }
                .shadow(
                    elevation = if (isDark) 4.dp else 6.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = primaryAccent.copy(alpha = 0.24f)
                )
                .clip(CircleShape)
                .background(orbBrush, CircleShape)
                .border(
                    width = if (orbFocused) 2.dp else 0.9.dp,
                    color = if (orbFocused) Color.White else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f),
                    shape = CircleShape
                )
                .onFocusChanged { orbFocused = it.isFocused }
                .focusable(interactionSource = orbInteraction)
                .hoverable(interactionSource = orbInteraction)
                .clickable(
                    interactionSource = orbInteraction,
                    indication = androidx.compose.material3.ripple(bounded = true),
                    role = Role.Button,
                    onClick = onCreateClick
                )
                .testTag("home_fab_create"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Create PDF",
                tint = orbContentColor,
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        RailNavItem(
            label = "Home",
            selected = currentSection == BottomSection.HOME,
            selectedIcon = Icons.Filled.SpaceDashboard,
            unselectedIcon = Icons.Outlined.SpaceDashboard,
            tag = "bottom_nav_home",
            onClick = { onSelectSection(BottomSection.HOME) }
        )

        RailNavItem(
            label = "Files",
            selected = currentSection == BottomSection.FILES,
            selectedIcon = Icons.Filled.FolderCopy,
            unselectedIcon = Icons.Outlined.FolderCopy,
            tag = "bottom_nav_files",
            onClick = { onSelectSection(BottomSection.FILES) }
        )

        RailNavItem(
            label = "Tools",
            selected = false,
            selectedIcon = Icons.Filled.Tune,
            unselectedIcon = Icons.Outlined.Tune,
            tag = "rail_nav_tools",
            onClick = onToolsHubClick
        )

        Spacer(modifier = Modifier.weight(1f))

        RailNavItem(
            label = "Privacy",
            selected = false,
            selectedIcon = Icons.Filled.PrivacyTip,
            unselectedIcon = Icons.Outlined.PrivacyTip,
            tag = "rail_nav_privacy",
            onClick = onPrivacyClick
        )

        RailNavItem(
            label = "Source",
            selected = false,
            selectedIcon = Icons.Filled.Code,
            unselectedIcon = Icons.Outlined.Code,
            tag = "rail_nav_open_source",
            onClick = onOpenSourceClick
        )

        RailNavItem(
            label = "Settings",
            selected = false,
            selectedIcon = Icons.Filled.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            tag = "rail_nav_settings",
            onClick = onSettingsClick
        )
    }
}

@Composable
private fun RailNavItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val motion = LocalDeloMotionProfile.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val activeColor = MaterialTheme.colorScheme.primary
    val tint by animateColorAsState(
        targetValue = if (selected || focused) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "rail_tint"
    )
    val bg by animateColorAsState(
        targetValue = when {
            selected -> activeColor.copy(alpha = if (isDark) 0.22f else 0.13f)
            focused || hovered -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "rail_bg"
    )
    val iconScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.92f
            selected -> 1.05f
            else -> 1f
        },
        animationSpec = motion.pressSpring(),
        label = "rail_icon_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .then(
                if (focused) Modifier.border(2.dp, activeColor, RoundedCornerShape(14.dp))
                else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable(interactionSource = interactionSource)
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Tab,
                onClick = onClick
            )
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = { DeloMotion.iconCrossfadeSpec() },
            label = "rail_icon_morph"
        ) { isSel ->
            Icon(
                imageVector = if (isSel) selectedIcon else unselectedIcon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        val s = iconScale.coerceAtLeast(0.5f)
                        scaleX = s
                        scaleY = s
                    }
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun BottomNavTabItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalDeloDarkTheme.current
    val motion = LocalDeloMotionProfile.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    val tint by animateColorAsState(
        targetValue = if (selected || focused) activeColor else inactiveColor,
        animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
        label = "bottom_tab_tint"
    )
    val pillProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = motion.snappySpring(),
        label = "bottom_tab_pill"
    )
    val tabScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.93f
            selected -> 1.03f
            else -> 1f
        },
        animationSpec = motion.pressSpring(),
        label = "bottom_tab_scale"
    )

    Column(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (focused || hovered) activeColor.copy(alpha = 0.08f) else Color.Transparent
            )
            .then(
                if (focused) Modifier.border(1.5.dp, activeColor, RoundedCornerShape(14.dp))
                else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable(interactionSource = interactionSource)
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Tab,
                onClick = onClick
            )
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(60.dp)
                .height(30.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-9).dp)
                    .width(28.dp)
                    .height(2.dp)
                    .graphicsLayer {
                        val p = pillProgress.coerceIn(0f, 1f)
                        alpha = p
                        scaleX = (0.35f + 0.65f * p).coerceAtLeast(0.05f)
                    }
                    .background(
                        color = if (isDark) MaterialTheme.colorScheme.tertiary else activeColor,
                        shape = RoundedCornerShape(2.dp)
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val clamped = pillProgress.coerceIn(0f, 1f)
                        alpha = clamped
                        scaleX = (0.84f + 0.16f * clamped).coerceAtLeast(0.1f)
                        scaleY = (0.92f + 0.08f * clamped).coerceAtLeast(0.1f)
                    }
                    .background(
                        color = activeColor.copy(alpha = if (isDark) 0.16f else 0.10f),
                        shape = RoundedCornerShape(15.dp)
                    )
            )
            AnimatedContent(
                targetState = selected,
                transitionSpec = { DeloMotion.iconCrossfadeSpec() },
                label = "bottom_tab_icon_morph"
            ) { isSel ->
                Icon(
                    imageVector = if (isSel) selectedIcon else unselectedIcon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            val s = tabScale.coerceAtLeast(0.5f)
                            scaleX = s
                            scaleY = s
                        }
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}

enum class DeloToolId(val title: String) {
    IMAGE_TO_PDF("Image to PDF"),
    DOCX_TO_PDF("Docx to PDF"),
    PPT_TO_PDF("PPT to PDF"),
    PDF_TO_JPG("PDF to JPG"),
    PDF_TO_WORD("PDF to Word"),
    PDF_TO_PPT("PDF to PPT"),

    SMART_SCAN("Smart Scan"),
    SCAN_ID_CARD("Scan ID Card"),
    IMPORT_PDF("Import PDF"),
    PRINT_PDF("Print PDF"),

    MERGE_PDF("Merge PDF"),
    COMPRESS("Compress"),
    DOODLE("Doodle"),
    ADD_TEXT("Add Text"),
    SIGNATURE("Signature"),
    LOCK_PDF("Lock PDF"),
    UNLOCK_PDF("Unlock PDF"),
    MANAGE_PAGES("Pages"),
    SPLIT_PDF("Split PDF"),
    PAGES_PER_SHEET("Pages / Sheet"),
    OCR_TEXT("Extract Text"),
    TRANSLATE_DOC("Translate"),
    CAMERA_TRANSLATE("Cam Translate"),
    HANDWRITING("Handwriting"),

    MORE("More")
}

@Composable
fun ToolArtworkIcon(
    toolId: DeloToolId,
    size: Dp = 32.dp
) {
    val isDark = LocalDeloDarkTheme.current
    val palette = LocalDeloPalette.current
    val icons = palette.icons(isDark)
    val motion = LocalDeloMotionProfile.current
    val animSpec = tween<Color>(motion.colorTransitionMs, easing = DeloMotion.SilkEase)

    val pdfBadge by animateColorAsState(icons.pdf, animSpec, label = "icon_pdf_badge")
    val wordBadge by animateColorAsState(icons.word, animSpec, label = "icon_word_badge")
    val slidesBadge by animateColorAsState(icons.slides, animSpec, label = "icon_slides_badge")
    val utilityBadge by animateColorAsState(icons.utility, animSpec, label = "icon_utility_badge")
    val tealBadge by animateColorAsState(icons.teal, animSpec, label = "icon_teal_badge")
    val violetBadge by animateColorAsState(icons.violet, animSpec, label = "icon_violet_badge")
    val badgeFg = icons.badgeContent

    val pdfGlyph by animateColorAsState(icons.glyphPdf, animSpec, label = "icon_pdf_glyph")
    val slidesGlyph by animateColorAsState(icons.glyphSlides, animSpec, label = "icon_slides_glyph")
    val utilityGlyph by animateColorAsState(icons.glyphUtility, animSpec, label = "icon_utility_glyph")
    val tealGlyph by animateColorAsState(icons.glyphTeal, animSpec, label = "icon_teal_glyph")
    val violetGlyph by animateColorAsState(icons.glyphViolet, animSpec, label = "icon_violet_glyph")
    val amberGlyph by animateColorAsState(icons.glyphAmber, animSpec, label = "icon_amber_glyph")

    when (toolId) {
        DeloToolId.IMAGE_TO_PDF -> DocTypePageBadge("PDF", pdfBadge, badgeFg, size)
        DeloToolId.DOCX_TO_PDF -> DocTypePageBadge("PDF", wordBadge, badgeFg, size)
        DeloToolId.PPT_TO_PDF -> DocTypePageBadge("PDF", slidesBadge, badgeFg, size)
        DeloToolId.PDF_TO_JPG -> DocTypePageBadge("JPG", pdfBadge, badgeFg, size)
        DeloToolId.PDF_TO_WORD -> DocTypePageBadge("Word", wordBadge, badgeFg, size)
        DeloToolId.PDF_TO_PPT -> DocTypePageBadge("PPT", slidesBadge, badgeFg, size)
        DeloToolId.ADD_TEXT -> DocTypePageBadge("T", tealBadge, badgeFg, size, largeGlyph = true)

        DeloToolId.SMART_SCAN -> Icon(
            imageVector = Icons.Filled.DocumentScanner,
            contentDescription = null,
            tint = utilityGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.SCAN_ID_CARD -> Icon(
            imageVector = Icons.Filled.Badge,
            contentDescription = null,
            tint = tealGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.IMPORT_PDF -> Icon(
            imageVector = Icons.Filled.Folder,
            contentDescription = null,
            tint = amberGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.PRINT_PDF -> Icon(
            imageVector = Icons.Filled.Print,
            contentDescription = null,
            tint = utilityGlyph,
            modifier = Modifier.size(size)
        )

        DeloToolId.MERGE_PDF -> MergeTilesIcon(slidesBadge, badgeFg, size)
        DeloToolId.COMPRESS -> Icon(
            imageVector = Icons.Filled.Compress,
            contentDescription = null,
            tint = pdfGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.DOODLE -> Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = null,
            tint = violetGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.SIGNATURE -> Icon(
            imageVector = Icons.Filled.Draw,
            contentDescription = null,
            tint = violetGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.LOCK_PDF -> Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = utilityGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.UNLOCK_PDF -> Icon(
            imageVector = Icons.Filled.LockOpen,
            contentDescription = null,
            tint = utilityGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.MANAGE_PAGES -> Icon(
            imageVector = Icons.Filled.NoteAdd,
            contentDescription = null,
            tint = tealGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.SPLIT_PDF -> Icon(
            imageVector = Icons.AutoMirrored.Filled.CallSplit,
            contentDescription = null,
            tint = slidesGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.PAGES_PER_SHEET -> PagesPerSheetBadgeIcon(utilityBadge, size)
        DeloToolId.OCR_TEXT -> DocTypePageBadge("OCR", tealBadge, badgeFg, size)
        DeloToolId.TRANSLATE_DOC -> Icon(
            imageVector = Icons.Filled.Translate,
            contentDescription = null,
            tint = violetGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.CAMERA_TRANSLATE -> Icon(
            imageVector = Icons.Filled.CameraAlt,
            contentDescription = null,
            tint = tealGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.HANDWRITING -> Icon(
            imageVector = Icons.Filled.EditNote,
            contentDescription = null,
            tint = slidesGlyph,
            modifier = Modifier.size(size)
        )
        DeloToolId.MORE -> MoreGridBadgeIcon(tealBadge, violetBadge, size)
    }
}

private fun brighten(color: Color, factor: Float): Color = color.copy(
    red = (color.red * factor).coerceIn(0f, 1f),
    green = (color.green * factor).coerceIn(0f, 1f),
    blue = (color.blue * factor).coerceIn(0f, 1f)
)

@Composable
private fun DocTypePageBadge(
    label: String,
    badgeColor: Color,
    contentColor: Color,
    size: Dp,
    largeGlyph: Boolean = false
) {
    val isDark = LocalDeloDarkTheme.current
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = this.size.width * 0.80f
                    val h = this.size.height * 0.92f
                    val left = (this.size.width - w) / 2f
                    val top = (this.size.height - h) / 2f
                    val fold = w * 0.28f
                    val corner = 4.dp.toPx()

                    val bodyPath = Path().apply {
                        moveTo(left + corner, top)
                        lineTo(left + w - fold, top)
                        lineTo(left + w, top + fold)
                        lineTo(left + w, top + h - corner)
                        quadraticTo(left + w, top + h, left + w - corner, top + h)
                        lineTo(left + corner, top + h)
                        quadraticTo(left, top + h, left, top + h - corner)
                        lineTo(left, top + corner)
                        quadraticTo(left, top, left + corner, top)
                        close()
                    }
                    val foldPath = Path().apply {
                        moveTo(left + w - fold, top)
                        lineTo(left + w - fold, top + fold)
                        lineTo(left + w, top + fold)
                        close()
                    }
                    val foldColor = contentColor.copy(alpha = if (isDark) 0.44f else 0.46f)
                    val foldShadow = Color.Black.copy(alpha = 0.14f)
                    val bodyBrush = Brush.verticalGradient(
                        colors = listOf(
                            brighten(badgeColor, if (isDark) 1.15f else 1.12f),
                            brighten(badgeColor, if (isDark) 0.86f else 0.88f)
                        ),
                        startY = top,
                        endY = top + h
                    )
                    val rimStroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.75.dp.toPx())
                    val rimBrush = Brush.verticalGradient(
                        colors = listOf(contentColor.copy(alpha = if (isDark) 0.48f else 0.36f), Color.Transparent),
                        startY = top,
                        endY = top + h * 0.65f
                    )
                    onDrawBehind {
                        drawPath(bodyPath, brush = bodyBrush)
                        drawPath(bodyPath, brush = rimBrush, style = rimStroke)
                        drawLine(
                            color = foldShadow,
                            start = Offset(left + w - fold, top + fold + 0.5.dp.toPx()),
                            end = Offset(left + w, top + fold + 0.5.dp.toPx()),
                            strokeWidth = 1.dp.toPx()
                        )
                        drawPath(foldPath, color = foldColor)
                    }
                }
        )

        val fontSize = when {
            largeGlyph -> (size.value * 0.44f).sp
            label.length >= 4 -> (size.value * 0.22f).sp
            else -> (size.value * 0.26f).sp
        }
        Text(
            text = label,
            color = contentColor,
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(top = 3.dp)
        )
    }
}

@Composable
private fun MergeTilesIcon(tileColor: Color, contentColor: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val boxSize = this.size.width * 0.44f
        val r = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        val tileBrush = Brush.verticalGradient(
            colors = listOf(
                brighten(tileColor, 1.14f),
                brighten(tileColor, 0.86f)
            )
        )
        val rim = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.65.dp.toPx())
        val rimColor = contentColor.copy(alpha = 0.36f)
        drawRoundRect(
            brush = tileBrush,
            topLeft = Offset(this.size.width * 0.08f, this.size.height * 0.08f),
            size = Size(boxSize, boxSize),
            cornerRadius = r
        )
        drawRoundRect(
            color = rimColor,
            topLeft = Offset(this.size.width * 0.08f, this.size.height * 0.08f),
            size = Size(boxSize, boxSize),
            cornerRadius = r,
            style = rim
        )
        drawRoundRect(
            brush = tileBrush,
            topLeft = Offset(this.size.width * 0.48f, this.size.height * 0.48f),
            size = Size(boxSize, boxSize),
            cornerRadius = r
        )
        drawRoundRect(
            color = rimColor,
            topLeft = Offset(this.size.width * 0.48f, this.size.height * 0.48f),
            size = Size(boxSize, boxSize),
            cornerRadius = r,
            style = rim
        )
        val stroke = 2.dp.toPx()
        drawLine(
            color = contentColor,
            start = Offset(this.size.width * 0.20f, this.size.height * 0.20f),
            end = Offset(this.size.width * 0.38f, this.size.height * 0.38f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = contentColor,
            start = Offset(this.size.width * 0.80f, this.size.height * 0.80f),
            end = Offset(this.size.width * 0.62f, this.size.height * 0.62f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun MoreGridBadgeIcon(primaryTile: Color, accentTile: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val pad = this.size.width * 0.10f
        val gap = this.size.width * 0.12f
        val cell = (this.size.width - pad * 2f - gap) / 2f
        val r = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
        val primaryBrush = Brush.verticalGradient(
            colors = listOf(brighten(primaryTile, 1.14f), brighten(primaryTile, 0.86f))
        )
        val accentBrush = Brush.verticalGradient(
            colors = listOf(brighten(accentTile, 1.16f), brighten(accentTile, 0.86f))
        )
        val rim = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.6.dp.toPx())
        val rimColor = Color.White.copy(alpha = 0.32f)

        listOf(
            Offset(pad, pad),
            Offset(pad + cell + gap, pad),
            Offset(pad, pad + cell + gap)
        ).forEach { topLeft ->
            drawRoundRect(brush = primaryBrush, topLeft = topLeft, size = Size(cell, cell), cornerRadius = r)
            drawRoundRect(color = rimColor, topLeft = topLeft, size = Size(cell, cell), cornerRadius = r, style = rim)
        }
        val cx = pad + cell + gap + cell / 2f
        val cy = pad + cell + gap + cell / 2f
        rotate(degrees = 45f, pivot = Offset(cx, cy)) {
            drawRoundRect(
                brush = accentBrush,
                topLeft = Offset(cx - cell * 0.45f, cy - cell * 0.45f),
                size = Size(cell * 0.90f, cell * 0.90f),
                cornerRadius = r
            )
            drawRoundRect(
                color = rimColor,
                topLeft = Offset(cx - cell * 0.45f, cy - cell * 0.45f),
                size = Size(cell * 0.90f, cell * 0.90f),
                cornerRadius = r,
                style = rim
            )
        }
    }
}

@Composable
private fun PagesPerSheetBadgeIcon(sheetColor: Color, size: Dp) {
    val isDark = LocalDeloDarkTheme.current
    Canvas(modifier = Modifier.size(size)) {
        val sheetW = this.size.width * 0.84f
        val sheetH = this.size.height * 0.92f
        val sheetL = (this.size.width - sheetW) / 2f
        val sheetT = (this.size.height - sheetH) / 2f
        val sheetR = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        drawRoundRect(
            color = sheetColor.copy(alpha = if (isDark) 0.24f else 0.16f),
            topLeft = Offset(sheetL, sheetT),
            size = Size(sheetW, sheetH),
            cornerRadius = sheetR
        )
        drawRoundRect(
            color = sheetColor.copy(alpha = if (isDark) 0.56f else 0.42f),
            topLeft = Offset(sheetL, sheetT),
            size = Size(sheetW, sheetH),
            cornerRadius = sheetR,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.65.dp.toPx())
        )
        val pad = sheetW * 0.14f
        val gap = sheetW * 0.10f
        val cellW = (sheetW - pad * 2f - gap) / 2f
        val cellH = (sheetH - pad * 2f - gap) / 2f
        val cellR = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        val cellBrush = Brush.verticalGradient(
            colors = listOf(brighten(sheetColor, 1.15f), brighten(sheetColor, 0.86f))
        )
        for (r in 0..1) {
            for (c in 0..1) {
                drawRoundRect(
                    brush = cellBrush,
                    topLeft = Offset(sheetL + pad + c * (cellW + gap), sheetT + pad + r * (cellH + gap)),
                    size = Size(cellW, cellH),
                    cornerRadius = cellR
                )
            }
        }
    }
}

/**
 * Crisp, theme-matched dropdown menu with rounded glass surface, hairline border,
 * elevation, and bounded height so long menus scroll cleanly without clipping.
 */
@Composable
fun DeloDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 6.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val palette = LocalDeloPalette.current
    val containerColor = palette.cardFill(isDark)
    val borderColor = palette.barRim(isDark)

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        shape = RoundedCornerShape(16.dp),
        containerColor = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = if (isDark) 12.dp else 8.dp,
        border = BorderStroke(0.5.dp, borderColor),
        modifier = modifier.heightIn(max = 360.dp),
        content = content
    )
}

@Composable
fun DeloDropdownMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val isDark = LocalDeloDarkTheme.current
    val accent = if (isDark) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
    val textColor = if (selected) accent else MaterialTheme.colorScheme.onSurface
    val rowBg = if (selected) accent.copy(alpha = if (isDark) 0.14f else 0.10f) else Color.Transparent

    DropdownMenuItem(
        text = {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = leadingIcon?.let { icon ->
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        trailingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else null,
        onClick = onClick,
        modifier = modifier
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(rowBg)
    )
}
