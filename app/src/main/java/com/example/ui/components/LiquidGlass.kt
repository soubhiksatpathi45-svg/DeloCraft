package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.FolderCopy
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
import com.example.ui.theme.DeloCrimson
import com.example.ui.theme.DeloCrimsonInk
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.DeloSapphire
import com.example.ui.theme.DeloSapphireDark
import com.example.ui.theme.DeloSapphireInk
import com.example.ui.theme.DeloSapphireLight
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalReducedGlassEffects
import com.example.ui.theme.ToolBadgeAmber
import com.example.ui.theme.ToolBadgeBlue
import com.example.ui.theme.ToolBadgeOrange
import com.example.ui.theme.ToolBadgeRed
import com.example.ui.theme.ToolBadgeTeal
import com.example.ui.theme.ToolBadgeViolet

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
    val bgBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF070C10),
                    Color(0xFF0C161D),
                    Color(0xFF080E12)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFF1F7F5),
                    Color(0xFFE7F1EE),
                    Color(0xFFDFECE8)
                )
            )
        }
    }
    val drawOrbsModifier = if (reducedEffects) {
        Modifier
    } else {
        val driftTransition = rememberInfiniteTransition(label = "backdrop_aurora")
        val orbPulse by driftTransition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_pulse"
        )
        Modifier.drawWithCache {
            val topLeftCenter = Offset(size.width * 0.14f, size.height * 0.08f)
            val topLeftRadius = (size.width * 0.74f).coerceAtLeast(1f)
            val topLeftBrush = Brush.radialGradient(
                colors = listOf(
                    DeloCrimson.copy(alpha = if (isDark) 0.15f else 0.07f),
                    Color.Transparent
                ),
                center = topLeftCenter,
                radius = topLeftRadius
            )
            val topRightCenter = Offset(size.width * 0.88f, size.height * 0.24f)
            val topRightRadius = (size.width * 0.60f).coerceAtLeast(1f)
            val topRightBrush = Brush.radialGradient(
                colors = listOf(
                    DeloSapphire.copy(alpha = if (isDark) 0.12f else 0.055f),
                    Color.Transparent
                ),
                center = topRightCenter,
                radius = topRightRadius
            )
            val bottomCenter = Offset(size.width * 0.5f, size.height * 0.88f)
            val bottomRadius = (size.width * 0.68f).coerceAtLeast(1f)
            val bottomBrush = Brush.radialGradient(
                colors = listOf(
                    ToolBadgeViolet.copy(alpha = if (isDark) 0.09f else 0.035f),
                    Color.Transparent
                ),
                center = bottomCenter,
                radius = bottomRadius
            )
            onDrawBehind {
                drawCircle(brush = topLeftBrush, radius = topLeftRadius * orbPulse, center = topLeftCenter)
                drawCircle(brush = topRightBrush, radius = topRightRadius * (2f - orbPulse), center = topRightCenter)
                drawCircle(brush = bottomBrush, radius = bottomRadius, center = bottomCenter)
            }
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(brush = bgBrush)
            .then(drawOrbsModifier),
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
    shape: Shape = RoundedCornerShape(18.dp),
    accentBorderColor: Color? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current
    val isInteractive = onClick != null || onLongClick != null
    val interactionSource = if (isInteractive) remember { MutableInteractionSource() } else null
    val pressed = if (interactionSource != null) interactionSource.collectIsPressedAsState().value else false
    val hovered = if (interactionSource != null) interactionSource.collectIsHoveredAsState().value else false
    var focused by remember { mutableStateOf(false) }

    val scaleState = if (isInteractive) {
        animateFloatAsState(
            targetValue = when {
                pressed -> 0.94f
                focused || hovered -> 1.02f
                else -> 1f
            },
            animationSpec = DeloMotion.pressSpring(),
            label = "glass_press"
        )
    } else null

    val backgroundModifier = if (reducedEffects) {
        val solidFill = remember(isDark, selected, hovered, focused, accentBorderColor) {
            if (isDark) {
                when {
                    selected -> Color(0xFF173036)
                    hovered || focused -> Color(0xFF1B2E39)
                    else -> Color(0xFF111E26)
                }
            } else {
                when {
                    selected -> Color(0xFFE3F5EE)
                    hovered || focused -> Color(0xFFF3FAF8)
                    else -> Color.White
                }
            }
        }
        val solidBorder = remember(isDark, selected, focused, hovered, accentBorderColor) {
            when {
                focused -> if (isDark) DeloSapphireLight else DeloSapphireInk
                selected && accentBorderColor != null -> accentBorderColor.copy(alpha = 0.78f)
                hovered -> (if (isDark) DeloSapphireLight else DeloSapphireInk).copy(alpha = 0.55f)
                isDark -> Color.White.copy(alpha = 0.14f)
                else -> Color(0xFFCBD5E1)
            }
        }
        val bw = when {
            focused -> 2.dp
            selected || hovered -> 1.5.dp
            else -> 1.dp
        }
        Modifier
            .background(solidFill, shape)
            .border(width = bw, color = solidBorder, shape = shape)
    } else {
        val fillBrush = remember(isDark, selected, hovered, focused, accentBorderColor) {
            if (isDark) {
                when {
                    selected -> Brush.linearGradient(
                        listOf(
                            (accentBorderColor ?: DeloCrimson).copy(alpha = 0.26f),
                            Color(0xFF122029).copy(alpha = 0.94f)
                        )
                    )
                    hovered || focused -> Brush.linearGradient(
                        listOf(
                            Color(0xFF1B2E39).copy(alpha = 0.94f),
                            Color(0xFF111E26).copy(alpha = 0.92f)
                        )
                    )
                    else -> Brush.linearGradient(
                        listOf(
                            Color(0xFF14222B).copy(alpha = 0.90f),
                            Color(0xFF0E171E).copy(alpha = 0.86f)
                        )
                    )
                }
            } else {
                when {
                    selected -> Brush.linearGradient(
                        listOf(
                            (accentBorderColor ?: DeloSapphireInk).copy(alpha = 0.09f),
                            Color.White
                        )
                    )
                    hovered || focused -> Brush.linearGradient(
                        listOf(
                            Color.White,
                            Color(0xFFF0F5FD)
                        )
                    )
                    else -> Brush.linearGradient(
                        listOf(
                            Color.White,
                            Color(0xFFFAFBFD)
                        )
                    )
                }
            }
        }
        val borderBrush = remember(isDark, selected, focused, hovered, accentBorderColor) {
            when {
                focused -> Brush.linearGradient(
                    if (isDark) listOf(DeloSapphireLight, DeloSapphire)
                    else listOf(DeloSapphireInk, DeloSapphireDark)
                )
                selected && accentBorderColor != null -> Brush.linearGradient(
                    listOf(
                        accentBorderColor.copy(alpha = 0.90f),
                        accentBorderColor.copy(alpha = 0.50f)
                    )
                )
                hovered -> Brush.linearGradient(
                    if (isDark) {
                        listOf(DeloSapphireLight.copy(alpha = 0.72f), DeloSapphire.copy(alpha = 0.36f))
                    } else {
                        listOf(DeloSapphireInk.copy(alpha = 0.60f), DeloSapphireInk.copy(alpha = 0.30f))
                    }
                )
                isDark -> Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.09f),
                        Color.White.copy(alpha = 0.04f)
                    )
                )
                else -> Brush.linearGradient(
                    listOf(
                        Color(0xFFD7E0ED),
                        Color(0xFFCBD6E6)
                    )
                )
            }
        }
        val borderWidth = when {
            focused -> 2.dp
            selected || hovered -> 1.5.dp
            else -> 1.dp
        }
        Modifier
            .background(fillBrush, shape)
            .border(width = borderWidth, brush = borderBrush, shape = shape)
    }

    val cardShadowModifier = if (!isDark && !reducedEffects) {
        Modifier.shadow(
            elevation = if (selected || hovered || focused) 6.dp else 3.dp,
            shape = shape,
            ambientColor = Color(0xFF0F172A).copy(alpha = 0.14f),
            spotColor = Color(0xFF0F172A).copy(alpha = 0.16f)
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
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val scaleState = animateFloatAsState(
        targetValue = when {
            pressed -> 0.88f
            focused || hovered -> 1.07f
            else -> 1f
        },
        animationSpec = DeloMotion.pressSpring(),
        label = "circle_glass_press"
    )

    val circleSurfaceModifier = if (reducedEffects) {
        val fill = if (isDark) {
            if (hovered || focused) Color(0xFF1B2E39) else Color(0xFF122028)
        } else {
            if (hovered || focused) Color(0xFFE4F4EE) else Color.White
        }
        val rim = when {
            focused -> if (isDark) DeloCrimson else DeloCrimsonInk
            hovered -> (if (isDark) DeloCrimson else DeloCrimsonInk).copy(alpha = 0.6f)
            isDark -> Color.White.copy(alpha = 0.16f)
            else -> Color(0xFFC0D6D2)
        }
        Modifier
            .background(fill, CircleShape)
            .border(if (focused) 2.dp else 1.dp, rim, CircleShape)
    } else {
        val fillBrush = remember(isDark, hovered, focused) {
            if (isDark) {
                Brush.linearGradient(
                    listOf(
                        Color(if (hovered || focused) 0xFF213743 else 0xFF1A2C36).copy(alpha = 0.92f),
                        Color(0xFF0F1B22).copy(alpha = 0.88f)
                    )
                )
            } else {
                Brush.linearGradient(
                    listOf(
                        Color.White,
                        Color(if (hovered || focused) 0xFFE2F2EC else 0xFFF1F7F5)
                    )
                )
            }
        }
        val rimBrush = remember(isDark, focused, hovered) {
            when {
                focused -> Brush.linearGradient(
                    if (isDark) listOf(DeloSapphireLight, DeloSapphire)
                    else listOf(DeloSapphireInk, DeloSapphireDark)
                )
                hovered -> Brush.linearGradient(
                    if (isDark) {
                        listOf(DeloSapphireLight.copy(alpha = 0.75f), DeloSapphire.copy(alpha = 0.4f))
                    } else {
                        listOf(DeloSapphireInk.copy(alpha = 0.65f), DeloSapphireInk.copy(alpha = 0.35f))
                    }
                )
                isDark -> Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.08f)
                    )
                )
                else -> Brush.linearGradient(
                    listOf(
                        Color(0xFFD5DFED),
                        Color(0xFFC3CEE0)
                    )
                )
            }
        }
        Modifier
            .background(fillBrush, CircleShape)
            .border(if (focused) 2.dp else 1.dp, rimBrush, CircleShape)
    }

    val circleShadowModifier = if (!isDark && !reducedEffects) {
        Modifier.shadow(
            elevation = if (hovered || focused) 6.dp else 3.dp,
            shape = CircleShape,
            ambientColor = Color(0xFF0F172A).copy(alpha = 0.14f),
            spotColor = Color(0xFF0F172A).copy(alpha = 0.16f)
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
    modifier: Modifier = Modifier
) {
    val isDark = LocalDeloDarkTheme.current
    val reducedEffects = LocalReducedGlassEffects.current
    val barBg = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                listOf(
                    Color(0xFF122028).copy(alpha = 0.95f),
                    Color(0xFF0B141A).copy(alpha = 0.98f)
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.96f),
                    Color(0xFFF1F7F5).copy(alpha = 0.99f)
                )
            )
        }
    }
    val topRim = if (isDark) DeloCrimson.copy(alpha = 0.24f) else Color(0xFFC0D6D2)
    val orbInteraction = remember { MutableInteractionSource() }
    val orbPressed by orbInteraction.collectIsPressedAsState()
    val orbHovered by orbInteraction.collectIsHoveredAsState()
    var orbFocused by remember { mutableStateOf(false) }
    val orbScale by animateFloatAsState(
        targetValue = when {
            orbPressed -> 0.85f
            orbFocused || orbHovered -> 1.08f
            else -> 1f
        },
        animationSpec = DeloMotion.pressSpring(),
        label = "create_orb_scale"
    )
    val orbIconRotation by animateFloatAsState(
        targetValue = when {
            orbPressed -> 45f
            orbFocused || orbHovered -> 90f
            else -> 0f
        },
        animationSpec = DeloMotion.snappySpring(),
        label = "create_orb_rotate"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .background(barBg)
                .drawBehind {
                    drawLine(
                        color = topRim,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx()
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

            Spacer(modifier = Modifier.width(88.dp))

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

        val orbHaloAlphaState = if (reducedEffects) {
            null
        } else {
            val haloTransition = rememberInfiniteTransition(label = "create_orb_halo")
            haloTransition.animateFloat(
                initialValue = 0.18f,
                targetValue = 0.42f,
                animationSpec = infiniteRepeatable(
                    animation = tween(2200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "orb_halo_alpha"
            )
        }

        Box(
            modifier = Modifier
                .offset(y = (-22).dp)
                .graphicsLayer {
                    scaleX = orbScale
                    scaleY = orbScale
                }
                .size(60.dp)
                .drawBehind {
                    val haloAlpha = orbHaloAlphaState?.value ?: 0f
                    if (haloAlpha > 0f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    DeloCrimson.copy(alpha = haloAlpha),
                                    DeloSapphire.copy(alpha = haloAlpha * 0.45f),
                                    Color.Transparent
                                )
                            ),
                            radius = size.minDimension * 0.85f
                        )
                    }
                }
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = DeloCrimson,
                    spotColor = DeloSapphire
                )
                .clip(CircleShape)
                .background(
                    brush = Brush.linearGradient(
                        listOf(DeloCrimson, DeloSapphire, DeloSapphireDark)
                    ),
                    shape = CircleShape
                )
                .border(
                    width = if (orbFocused) 2.5.dp else 1.5.dp,
                    brush = if (orbFocused || orbHovered) {
                        Brush.linearGradient(listOf(Color.White, Color.White.copy(alpha = 0.85f)))
                    } else {
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.65f), Color.White.copy(alpha = 0.15f))
                        )
                    },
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
                tint = Color.White,
                modifier = Modifier
                    .size(30.dp)
                    .graphicsLayer { rotationZ = orbIconRotation }
            )
        }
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
    modifier: Modifier = Modifier
) {
    val isDark = LocalDeloDarkTheme.current
    val railBg = remember(isDark) {
        if (isDark) {
            Brush.horizontalGradient(
                listOf(
                    Color(0xFF0B141A).copy(alpha = 0.96f),
                    Color(0xFF122028).copy(alpha = 0.92f)
                )
            )
        } else {
            Brush.horizontalGradient(
                listOf(
                    Color.White.copy(alpha = 0.98f),
                    Color(0xFFF1F7F5).copy(alpha = 0.96f)
                )
            )
        }
    }
    val rightRim = if (isDark) DeloCrimson.copy(alpha = 0.18f) else Color(0xFFC0D6D2)
    val orbInteraction = remember { MutableInteractionSource() }
    var orbFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(if (isTv) 104.dp else 88.dp)
            .background(railBg)
            .drawBehind {
                drawLine(
                    color = rightRim,
                    start = Offset(size.width, 0f),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1.dp.toPx()
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = if (isTv) 24.dp else 16.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .shadow(
                    elevation = 10.dp,
                    shape = CircleShape,
                    ambientColor = DeloCrimson,
                    spotColor = DeloSapphire
                )
                .clip(CircleShape)
                .background(
                    brush = Brush.linearGradient(listOf(DeloCrimson, DeloSapphire, DeloSapphireDark)),
                    shape = CircleShape
                )
                .border(
                    width = if (orbFocused) 2.5.dp else 1.5.dp,
                    color = if (orbFocused) Color.White else Color.White.copy(alpha = 0.45f),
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
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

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
            selectedIcon = Icons.Filled.AutoFixHigh,
            unselectedIcon = Icons.Outlined.AutoFixHigh,
            tag = "rail_nav_tools",
            onClick = onToolsHubClick
        )

        Spacer(modifier = Modifier.weight(1f))

        RailNavItem(
            label = "Settings",
            selected = false,
            selectedIcon = Icons.Filled.Tune,
            unselectedIcon = Icons.Outlined.Tune,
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
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val activeColor = if (isDark) DeloCrimson else DeloCrimsonInk
    val tint by animateColorAsState(
        targetValue = if (selected || focused) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(260, easing = DeloMotion.SilkEase),
        label = "rail_tint"
    )
    val bg by animateColorAsState(
        targetValue = when {
            selected -> activeColor.copy(alpha = if (isDark) 0.20f else 0.12f)
            focused || hovered -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        animationSpec = tween(260, easing = DeloMotion.SilkEase),
        label = "rail_bg"
    )
    val iconScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.82f
            selected -> 1.12f
            else -> 1f
        },
        animationSpec = DeloMotion.pressSpring(),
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
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(DeloMotion.heroPopSpring(), initialScale = 0.72f)) togetherWith
                    (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.82f))
            },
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
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val activeColor = if (isDark) DeloCrimson else DeloCrimsonInk
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    val tint by animateColorAsState(
        targetValue = if (selected || focused) activeColor else inactiveColor,
        animationSpec = tween(260, easing = DeloMotion.SilkEase),
        label = "bottom_tab_tint"
    )
    val pillProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = DeloMotion.snappySpring(),
        label = "bottom_tab_pill"
    )
    val tabScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.82f
            selected -> 1.10f
            else -> 1f
        },
        animationSpec = DeloMotion.pressSpring(),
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
                    .fillMaxSize()
                    .graphicsLayer {
                        val clamped = pillProgress.coerceIn(0f, 1f)
                        alpha = clamped
                        scaleX = (0.58f + 0.42f * pillProgress).coerceAtLeast(0.1f)
                        scaleY = (0.82f + 0.18f * pillProgress).coerceAtLeast(0.1f)
                    }
                    .background(
                        brush = Brush.horizontalGradient(
                            listOf(
                                DeloCrimson.copy(alpha = if (isDark) 0.24f else 0.14f),
                                DeloSapphire.copy(alpha = if (isDark) 0.18f else 0.10f)
                            )
                        ),
                        shape = RoundedCornerShape(15.dp)
                    )
            )
            AnimatedContent(
                targetState = selected,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(DeloMotion.heroPopSpring(), initialScale = 0.72f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.82f))
                },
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

    MORE("More")
}

@Composable
fun ToolArtworkIcon(
    toolId: DeloToolId,
    size: Dp = 32.dp
) {
    when (toolId) {
        DeloToolId.IMAGE_TO_PDF -> DocTypePageBadge("PDF", ToolBadgeRed, size)
        DeloToolId.DOCX_TO_PDF -> DocTypePageBadge("PDF", ToolBadgeBlue, size)
        DeloToolId.PPT_TO_PDF -> DocTypePageBadge("PDF", ToolBadgeOrange, size)
        DeloToolId.PDF_TO_JPG -> DocTypePageBadge("JPG", ToolBadgeRed, size)
        DeloToolId.PDF_TO_WORD -> DocTypePageBadge("Word", ToolBadgeBlue, size)
        DeloToolId.PDF_TO_PPT -> DocTypePageBadge("PPT", ToolBadgeOrange, size)
        DeloToolId.ADD_TEXT -> DocTypePageBadge("T", ToolBadgeTeal, size, largeGlyph = true)

        DeloToolId.SMART_SCAN -> Icon(
            imageVector = Icons.Filled.DocumentScanner,
            contentDescription = null,
            tint = ToolBadgeBlue,
            modifier = Modifier.size(size)
        )
        DeloToolId.SCAN_ID_CARD -> Icon(
            imageVector = Icons.Filled.Badge,
            contentDescription = null,
            tint = ToolBadgeTeal,
            modifier = Modifier.size(size)
        )
        DeloToolId.IMPORT_PDF -> Icon(
            imageVector = Icons.Filled.Folder,
            contentDescription = null,
            tint = ToolBadgeAmber,
            modifier = Modifier.size(size)
        )
        DeloToolId.PRINT_PDF -> Icon(
            imageVector = Icons.Filled.Print,
            contentDescription = null,
            tint = ToolBadgeBlue,
            modifier = Modifier.size(size)
        )

        DeloToolId.MERGE_PDF -> MergeTilesIcon(size)
        DeloToolId.COMPRESS -> Icon(
            imageVector = Icons.Filled.Compress,
            contentDescription = null,
            tint = ToolBadgeRed,
            modifier = Modifier.size(size)
        )
        DeloToolId.DOODLE -> Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = null,
            tint = ToolBadgeViolet,
            modifier = Modifier.size(size)
        )
        DeloToolId.SIGNATURE -> Icon(
            imageVector = Icons.Filled.Draw,
            contentDescription = null,
            tint = ToolBadgeViolet,
            modifier = Modifier.size(size)
        )
        DeloToolId.LOCK_PDF -> Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = ToolBadgeBlue,
            modifier = Modifier.size(size)
        )
        DeloToolId.UNLOCK_PDF -> Icon(
            imageVector = Icons.Filled.LockOpen,
            contentDescription = null,
            tint = ToolBadgeBlue,
            modifier = Modifier.size(size)
        )
        DeloToolId.MANAGE_PAGES -> Icon(
            imageVector = Icons.Filled.NoteAdd,
            contentDescription = null,
            tint = ToolBadgeTeal,
            modifier = Modifier.size(size)
        )
        DeloToolId.SPLIT_PDF -> Icon(
            imageVector = Icons.AutoMirrored.Filled.CallSplit,
            contentDescription = null,
            tint = ToolBadgeOrange,
            modifier = Modifier.size(size)
        )
        DeloToolId.PAGES_PER_SHEET -> PagesPerSheetBadgeIcon(size)
        DeloToolId.MORE -> MoreGridBadgeIcon(size)
    }
}

@Composable
private fun DocTypePageBadge(
    label: String,
    badgeColor: Color,
    size: Dp,
    largeGlyph: Boolean = false
) {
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
                    val foldColor = Color.White.copy(alpha = 0.34f)
                    onDrawBehind {
                        drawPath(bodyPath, color = badgeColor)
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
            color = Color.White,
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(top = 3.dp)
        )
    }
}

@Composable
private fun MergeTilesIcon(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val boxSize = this.size.width * 0.44f
        val r = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        drawRoundRect(
            color = ToolBadgeOrange,
            topLeft = Offset(this.size.width * 0.08f, this.size.height * 0.08f),
            size = Size(boxSize, boxSize),
            cornerRadius = r
        )
        drawRoundRect(
            color = ToolBadgeOrange,
            topLeft = Offset(this.size.width * 0.48f, this.size.height * 0.48f),
            size = Size(boxSize, boxSize),
            cornerRadius = r
        )
        val stroke = 2.dp.toPx()
        drawLine(
            color = Color.White,
            start = Offset(this.size.width * 0.20f, this.size.height * 0.20f),
            end = Offset(this.size.width * 0.38f, this.size.height * 0.38f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White,
            start = Offset(this.size.width * 0.80f, this.size.height * 0.80f),
            end = Offset(this.size.width * 0.62f, this.size.height * 0.62f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun MoreGridBadgeIcon(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val pad = this.size.width * 0.10f
        val gap = this.size.width * 0.12f
        val cell = (this.size.width - pad * 2f - gap) / 2f
        val r = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())

        drawRoundRect(color = ToolBadgeTeal, topLeft = Offset(pad, pad), size = Size(cell, cell), cornerRadius = r)
        drawRoundRect(color = ToolBadgeTeal, topLeft = Offset(pad + cell + gap, pad), size = Size(cell, cell), cornerRadius = r)
        drawRoundRect(color = ToolBadgeTeal, topLeft = Offset(pad, pad + cell + gap), size = Size(cell, cell), cornerRadius = r)
        val cx = pad + cell + gap + cell / 2f
        val cy = pad + cell + gap + cell / 2f
        rotate(degrees = 45f, pivot = Offset(cx, cy)) {
            drawRoundRect(
                color = ToolBadgeViolet,
                topLeft = Offset(cx - cell * 0.45f, cy - cell * 0.45f),
                size = Size(cell * 0.90f, cell * 0.90f),
                cornerRadius = r
            )
        }
    }
}

@Composable
private fun PagesPerSheetBadgeIcon(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sheetW = this.size.width * 0.84f
        val sheetH = this.size.height * 0.92f
        val sheetL = (this.size.width - sheetW) / 2f
        val sheetT = (this.size.height - sheetH) / 2f
        val sheetR = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        drawRoundRect(
            color = ToolBadgeBlue.copy(alpha = 0.22f),
            topLeft = Offset(sheetL, sheetT),
            size = Size(sheetW, sheetH),
            cornerRadius = sheetR
        )
        val pad = sheetW * 0.14f
        val gap = sheetW * 0.10f
        val cellW = (sheetW - pad * 2f - gap) / 2f
        val cellH = (sheetH - pad * 2f - gap) / 2f
        val cellR = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        for (r in 0..1) {
            for (c in 0..1) {
                drawRoundRect(
                    color = ToolBadgeBlue,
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
    val containerColor = if (isDark) Color(0xFF1A2130) else Color.White
    val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFCBD5E1)

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        shape = RoundedCornerShape(16.dp),
        containerColor = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = if (isDark) 12.dp else 8.dp,
        border = BorderStroke(1.dp, borderColor),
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
    val accent = if (isDark) DeloSapphireLight else DeloSapphireInk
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
