package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.draw.scale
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DeloCrimson
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.DeloSapphire
import com.example.ui.theme.DeloSapphireDark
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
                    Color(0xFF0A0D15),
                    Color(0xFF0F1422),
                    Color(0xFF0B0E17)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFF3F6FD),
                    Color(0xFFFFFFFF),
                    Color(0xFFEDF2FA)
                )
            )
        }
    }
    val drawOrbsModifier = if (reducedEffects) {
        Modifier
    } else {
        Modifier.drawBehind {
            val topLeftCenter = Offset(size.width * 0.15f, size.height * 0.08f)
            val topLeftRadius = size.width * 0.72f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        DeloSapphire.copy(alpha = if (isDark) 0.13f else 0.08f),
                        Color.Transparent
                    ),
                    center = topLeftCenter,
                    radius = topLeftRadius
                ),
                radius = topLeftRadius,
                center = topLeftCenter
            )
            val topRightCenter = Offset(size.width * 0.88f, size.height * 0.22f)
            val topRightRadius = size.width * 0.55f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        DeloCrimson.copy(alpha = if (isDark) 0.07f else 0.05f),
                        Color.Transparent
                    ),
                    center = topRightCenter,
                    radius = topRightRadius
                ),
                radius = topRightRadius,
                center = topRightCenter
            )
            val bottomCenter = Offset(size.width * 0.5f, size.height * 0.86f)
            val bottomRadius = size.width * 0.65f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ToolBadgeViolet.copy(alpha = if (isDark) 0.08f else 0.05f),
                        Color.Transparent
                    ),
                    center = bottomCenter,
                    radius = bottomRadius
                ),
                radius = bottomRadius,
                center = bottomCenter
            )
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
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    accentBorderColor: Color? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = when {
            pressed && onClick != null -> 0.96f
            (focused || hovered) && onClick != null -> 1.018f
            else -> 1f
        },
        animationSpec = DeloMotion.liquidSpring(),
        label = "glass_press"
    )

    val fillBrush = remember(isDark, selected, hovered, focused, accentBorderColor) {
        if (isDark) {
            when {
                selected -> Brush.linearGradient(
                    listOf(
                        (accentBorderColor ?: DeloSapphire).copy(alpha = 0.28f),
                        Color(0xFF161D2E).copy(alpha = 0.94f)
                    )
                )
                hovered || focused -> Brush.linearGradient(
                    listOf(
                        Color(0xFF283148).copy(alpha = 0.94f),
                        Color(0xFF182032).copy(alpha = 0.92f)
                    )
                )
                else -> Brush.linearGradient(
                    listOf(
                        Color(0xFF202739).copy(alpha = 0.90f),
                        Color(0xFF141926).copy(alpha = 0.86f)
                    )
                )
            }
        } else {
            when {
                selected -> Brush.linearGradient(
                    listOf(
                        (accentBorderColor ?: DeloSapphire).copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.96f)
                    )
                )
                hovered || focused -> Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.98f),
                        Color(0xFFEAF1FD).copy(alpha = 0.94f)
                    )
                )
                else -> Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.95f),
                        Color(0xFFF3F6FD).copy(alpha = 0.90f)
                    )
                )
            }
        }
    }

    val borderBrush = remember(isDark, selected, focused, hovered, accentBorderColor) {
        when {
            focused -> Brush.linearGradient(
                listOf(DeloSapphireLight, DeloSapphire)
            )
            selected && accentBorderColor != null -> Brush.linearGradient(
                listOf(
                    accentBorderColor.copy(alpha = 0.90f),
                    accentBorderColor.copy(alpha = 0.45f)
                )
            )
            hovered -> Brush.linearGradient(
                listOf(
                    DeloSapphireLight.copy(alpha = 0.72f),
                    DeloSapphire.copy(alpha = 0.36f)
                )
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
                    Color.White.copy(alpha = 0.98f),
                    Color(0xFFC1CEE4).copy(alpha = 0.72f)
                )
            )
        }
    }

    val borderWidth = when {
        focused -> 2.5.dp
        selected || hovered -> 1.5.dp
        else -> 1.dp
    }

    val interactiveModifier = if (onClick != null) {
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .focusable(interactionSource = interactionSource)
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            )
    } else Modifier

    Box(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(fillBrush, shape)
            .border(width = borderWidth, brush = borderBrush, shape = shape)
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
    size: Dp = 56.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.93f
            focused || hovered -> 1.06f
            else -> 1f
        },
        animationSpec = DeloMotion.liquidSpring(),
        label = "circle_glass_press"
    )

    val fillBrush = remember(isDark, hovered, focused) {
        if (isDark) {
            Brush.linearGradient(
                listOf(
                    Color(if (hovered || focused) 0xFF313B55 else 0xFF282F42).copy(alpha = 0.92f),
                    Color(0xFF1A202E).copy(alpha = 0.88f)
                )
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.98f),
                    Color(if (hovered || focused) 0xFFDCE7FA else 0xFFE9EFFA).copy(alpha = 0.92f)
                )
            )
        }
    }

    val rimBrush = remember(isDark, focused, hovered) {
        when {
            focused -> Brush.linearGradient(listOf(DeloSapphireLight, DeloSapphire))
            hovered -> Brush.linearGradient(
                listOf(DeloSapphireLight.copy(alpha = 0.75f), DeloSapphire.copy(alpha = 0.4f))
            )
            isDark -> Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.08f)
                )
            )
            else -> Brush.linearGradient(
                listOf(
                    Color.White,
                    Color(0xFFC1CEE4).copy(alpha = 0.8f)
                )
            )
        }
    }

    Box(
        modifier = modifier
            .scale(scale)
            .size(size)
            .clip(CircleShape)
            .background(fillBrush, CircleShape)
            .border(if (focused) 2.5.dp else 1.dp, rimBrush, CircleShape)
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
    val barBg = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                listOf(
                    Color(0xFF1A2030).copy(alpha = 0.94f),
                    Color(0xFF111520).copy(alpha = 0.98f)
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.95f),
                    Color(0xFFF3F6FC).copy(alpha = 0.98f)
                )
            )
        }
    }
    val topRim = if (isDark) Color.White.copy(alpha = 0.18f) else Color(0xFFC5D0E4).copy(alpha = 0.78f)
    val orbInteraction = remember { MutableInteractionSource() }
    val orbHovered by orbInteraction.collectIsHoveredAsState()
    var orbFocused by remember { mutableStateOf(false) }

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
                selectedIcon = Icons.Filled.Home,
                unselectedIcon = Icons.Outlined.Home,
                tag = "bottom_nav_home",
                onClick = { onSelectSection(BottomSection.HOME) },
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(88.dp))

            BottomNavTabItem(
                label = "Files",
                selected = currentSection == BottomSection.FILES,
                selectedIcon = Icons.Filled.Description,
                unselectedIcon = Icons.Outlined.Description,
                tag = "bottom_nav_files",
                onClick = { onSelectSection(BottomSection.FILES) },
                modifier = Modifier.weight(1f)
            )
        }

        Box(
            modifier = Modifier
                .offset(y = (-22).dp)
                .size(60.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = DeloSapphire,
                    spotColor = DeloSapphire
                )
                .clip(CircleShape)
                .background(
                    brush = Brush.linearGradient(
                        listOf(DeloSapphireLight, DeloSapphire, DeloSapphireDark)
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
                modifier = Modifier.size(30.dp)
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
                    Color(0xFF131826).copy(alpha = 0.96f),
                    Color(0xFF181F31).copy(alpha = 0.92f)
                )
            )
        } else {
            Brush.horizontalGradient(
                listOf(
                    Color.White.copy(alpha = 0.96f),
                    Color(0xFFF1F5FC).copy(alpha = 0.94f)
                )
            )
        }
    }
    val rightRim = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFC5D0E4).copy(alpha = 0.72f)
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
                    ambientColor = DeloSapphire,
                    spotColor = DeloSapphire
                )
                .clip(CircleShape)
                .background(
                    brush = Brush.linearGradient(listOf(DeloSapphireLight, DeloSapphire, DeloSapphireDark)),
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
            selectedIcon = Icons.Filled.Home,
            unselectedIcon = Icons.Outlined.Home,
            tag = "bottom_nav_home",
            onClick = { onSelectSection(BottomSection.HOME) }
        )

        RailNavItem(
            label = "Files",
            selected = currentSection == BottomSection.FILES,
            selectedIcon = Icons.Filled.Description,
            unselectedIcon = Icons.Outlined.Description,
            tag = "bottom_nav_files",
            onClick = { onSelectSection(BottomSection.FILES) }
        )

        RailNavItem(
            label = "Tools",
            selected = false,
            selectedIcon = Icons.Filled.Build,
            unselectedIcon = Icons.Outlined.Build,
            tag = "rail_nav_tools",
            onClick = onToolsHubClick
        )

        Spacer(modifier = Modifier.weight(1f))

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
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val activeColor = if (isDark) DeloSapphireLight else DeloSapphire
    val tint = if (selected || focused) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
    val bg = when {
        selected -> activeColor.copy(alpha = if (isDark) 0.22f else 0.14f)
        focused || hovered -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        else -> Color.Transparent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .then(
                if (focused) Modifier.border(2.dp, DeloSapphireLight, RoundedCornerShape(14.dp))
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
        Icon(
            imageVector = if (selected) selectedIcon else unselectedIcon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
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
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val activeColor = if (isDark) DeloSapphireLight else DeloSapphire
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    val tint = if (selected || focused) activeColor else inactiveColor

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
        Icon(
            imageVector = if (selected) selectedIcon else unselectedIcon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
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
        Canvas(modifier = Modifier.fillMaxSize()) {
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
            drawPath(bodyPath, color = badgeColor)

            val foldPath = Path().apply {
                moveTo(left + w - fold, top)
                lineTo(left + w - fold, top + fold)
                lineTo(left + w, top + fold)
                close()
            }
            drawPath(foldPath, color = Color.White.copy(alpha = 0.34f))
        }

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
