package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.model.ColorPalette
import com.example.domain.model.CornerStyle
import com.example.domain.model.GlassSurfaceStyle
import com.example.domain.model.MotionStyle
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalDeloMotionProfile
import com.example.ui.theme.LocalDeloPalette
import com.example.ui.theme.profile
import com.example.ui.theme.spec
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Interactive Color & Motion Lab showcasing DeloCraft's 5 luxury palettes and
 * regenerated architectural motion styles via a tactile 3-sheet PDF folio choreography.
 */
@Composable
fun ColorMotionLabCard(
    selectedPalette: ColorPalette,
    selectedMotion: MotionStyle,
    selectedGlassStyle: GlassSurfaceStyle,
    selectedCornerStyle: CornerStyle,
    ambientGlowEnabled: Boolean,
    onSelectPalette: (ColorPalette) -> Unit,
    onSelectMotion: (MotionStyle) -> Unit,
    onSelectGlassStyle: (GlassSurfaceStyle) -> Unit,
    onSelectCornerStyle: (CornerStyle) -> Unit,
    onToggleAmbientGlow: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalDeloDarkTheme.current
    val motion = LocalDeloMotionProfile.current
    val palette = LocalDeloPalette.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    val fanProgress = remember { Animatable(0f) }
    val sealLineProgress = remember { Animatable(1f) }
    val glintX = remember { Animatable(-0.6f) }
    val stackElevation = remember { Animatable(0f) }
    val previewJobHolder = remember { arrayOfNulls<Job>(1) }

    val previewSheetCorner by animateDpAsState(
        targetValue = when (selectedCornerStyle) {
            CornerStyle.SHARP -> 3.dp
            CornerStyle.SOFT -> 8.dp
            CornerStyle.ROUNDED -> 13.dp
        },
        animationSpec = motion.liquidSpring(),
        label = "lab_sheet_corner"
    )
    val previewStageCorner by animateDpAsState(
        targetValue = when (selectedCornerStyle) {
            CornerStyle.SHARP -> 7.dp
            CornerStyle.SOFT -> 14.dp
            CornerStyle.ROUNDED -> 22.dp
        },
        animationSpec = motion.liquidSpring(),
        label = "lab_stage_corner"
    )

    fun playPreview(styleOverride: MotionStyle = selectedMotion) {
        val activeProfile = styleOverride.profile()
        previewJobHolder[0]?.cancel()
        previewJobHolder[0] = scope.launch {
            sealLineProgress.snapTo(0f)
            glintX.snapTo(-0.55f)
            stackElevation.animateTo(1f, animationSpec = activeProfile.pressSpring())

            // Step 1: Fan the 3 PDF folio sheets apart using the active motion profile
            fanProgress.animateTo(1f, animationSpec = activeProfile.heroPopSpring())

            // Step 2: Draw the metallic seal rule across the front cover
            sealLineProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(activeProfile.sheetCascadeDurationMs / 2, easing = DeloMotion.SilkEase)
            )
            delay((activeProfile.sheetCascadeDurationMs * 0.25f).toLong().coerceAtLeast(60L))

            // Step 3: Snap sheets back into crisp alignment
            fanProgress.animateTo(0f, animationSpec = activeProfile.liquidSpring())

            // Step 4: Sweep a clean diagonal metallic glint across the aligned folio
            launch {
                glintX.animateTo(
                    targetValue = 1.55f,
                    animationSpec = tween(activeProfile.glintDurationMs, easing = DeloMotion.SilkEase)
                )
            }
            stackElevation.animateTo(0f, animationSpec = activeProfile.snappySpring())
        }
    }

    LiquidGlassCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Color & Motion Lab",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface
                )
                Text(
                    text = "${selectedPalette.label} · ${selectedPalette.tagline}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            // Tri-color jewel palette selector (8 curated dual-polarity palettes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ColorPalette.entries.forEach { option ->
                    PaletteSwatchItem(
                        palette = option,
                        selected = option == selectedPalette,
                        isDark = isDark,
                        onClick = {
                            onSelectPalette(option)
                            playPreview()
                        }
                    )
                }
            }

            // Motion style selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Motion Feel",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MotionStyle.entries.forEach { style ->
                        FilterChip(
                            selected = style == selectedMotion,
                            onClick = {
                                onSelectMotion(style)
                                playPreview(style)
                            },
                            label = { Text(style.label) },
                            modifier = Modifier.testTag("settings_motion_${style.name.lowercase()}")
                        )
                    }
                }
            }

            // Surface glass style selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Surface Glass",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassSurfaceStyle.entries.forEach { style ->
                        FilterChip(
                            selected = style == selectedGlassStyle,
                            onClick = {
                                onSelectGlassStyle(style)
                                playPreview()
                            },
                            label = { Text(style.label) },
                            modifier = Modifier.testTag("settings_glass_${style.name.lowercase()}")
                        )
                    }
                }
            }

            // Corner radius selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Corner Style",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CornerStyle.entries.forEach { style ->
                        FilterChip(
                            selected = style == selectedCornerStyle,
                            onClick = {
                                onSelectCornerStyle(style)
                                playPreview()
                            },
                            label = { Text(style.label) },
                            modifier = Modifier.testTag("settings_corner_${style.name.lowercase()}")
                        )
                    }
                }
            }

            // Ambient backdrop glow toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onToggleAmbientGlow(!ambientGlowEnabled)
                        playPreview()
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ambient Backdrop Glow",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurface
                    )
                    Text(
                        text = "Soft light orbs behind cards & navigation",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = ambientGlowEnabled,
                    onCheckedChange = {
                        onToggleAmbientGlow(it)
                        playPreview()
                    },
                    modifier = Modifier.testTag("settings_ambient_glow_switch")
                )
            }

            // Architectural 3-Sheet PDF Folio Choreography Stage
            val stageBg by animateColorAsState(
                targetValue = if (isDark) selectedPalette.spec().stageAbyss else scheme.surfaceContainerLow,
                animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
                label = "lab_stage_bg"
            )
            val stageHighlight by animateColorAsState(
                targetValue = when {
                    selectedGlassStyle == GlassSurfaceStyle.MATTE -> stageBg
                    !ambientGlowEnabled -> stageBg
                    isDark -> selectedPalette.spec().stageCore
                    else -> scheme.primaryContainer
                },
                animationSpec = tween(motion.colorTransitionMs, easing = DeloMotion.SilkEase),
                label = "lab_stage_hi"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(previewStageCorner.coerceAtLeast(0.dp)))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(stageHighlight.copy(alpha = if (selectedGlassStyle == GlassSurfaceStyle.CRYSTAL) 0.72f else 0.55f), stageBg)
                        )
                    )
                    .border(
                        width = if (selectedGlassStyle == GlassSurfaceStyle.CRYSTAL) 1.2.dp else 0.85.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                scheme.tertiary.copy(alpha = if (selectedGlassStyle == GlassSurfaceStyle.CRYSTAL) 0.65f else 0.42f),
                                scheme.outline.copy(alpha = 0.40f),
                                scheme.primary.copy(alpha = if (selectedGlassStyle == GlassSurfaceStyle.CRYSTAL) 0.48f else 0.30f)
                            )
                        ),
                        shape = RoundedCornerShape(previewStageCorner.coerceAtLeast(0.dp))
                    )
                    .clickable(role = Role.Button, onClick = { playPreview() })
                    .testTag("color_motion_preview_stage")
            ) {
                // Fine editorial baseline grid
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val lineColor = (if (isDark) Color.White else scheme.onSurface).copy(alpha = 0.045f)
                    val step = 28.dp.toPx()
                    var x = step
                    while (x < size.width) {
                        drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += step
                    }
                    // Sweeping specular light glint on stack restack
                    val gx = glintX.value * size.width
                    if (gx > -size.width * 0.4f && gx < size.width * 1.4f) {
                        val band = size.width * 0.18f
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    scheme.tertiary.copy(alpha = 0.18f),
                                    Color.White.copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                startX = gx - band,
                                endX = gx + band
                            ),
                            size = Size(size.width, size.height)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // 3-Sheet Miniature PDF Folio Stack
                        Box(
                            modifier = Modifier.size(width = 76.dp, height = 74.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val fan = fanProgress.value
                            val lift = stackElevation.value

                            // Rear sheet
                            FolioMiniSheet(
                                fillColor = scheme.secondary.copy(alpha = if (isDark) 0.55f else 0.72f),
                                borderColor = scheme.tertiary.copy(alpha = 0.40f),
                                corner = previewSheetCorner,
                                modifier = Modifier
                                    .size(width = 46.dp, height = 58.dp)
                                    .graphicsLayer {
                                        translationX = (-4f - fan * 20f) * density
                                        translationY = (2f - fan * 4f) * density
                                        rotationZ = -4f - fan * 11f
                                        scaleX = 0.94f + lift * 0.03f
                                        scaleY = 0.94f + lift * 0.03f
                                    }
                            )

                            // Middle sheet
                            FolioMiniSheet(
                                fillColor = scheme.primary.copy(alpha = if (isDark) 0.80f else 0.85f),
                                borderColor = scheme.tertiary.copy(alpha = 0.55f),
                                corner = previewSheetCorner,
                                modifier = Modifier
                                    .size(width = 46.dp, height = 58.dp)
                                    .graphicsLayer {
                                        translationX = (3f + fan * 20f) * density
                                        translationY = (1f - fan * 3f) * density
                                        rotationZ = 3.5f + fan * 11f
                                        scaleX = 0.96f + lift * 0.03f
                                        scaleY = 0.96f + lift * 0.03f
                                    }
                            )

                            // Front cover sheet with animated metallic ink seal
                            Box(
                                modifier = Modifier
                                    .size(width = 48.dp, height = 60.dp)
                                    .graphicsLayer {
                                        translationY = (-fan * 6f - lift * 3f) * density
                                        scaleX = 1f + lift * 0.06f
                                        scaleY = 1f + lift * 0.06f
                                    }
                                    .clip(RoundedCornerShape(previewSheetCorner.coerceAtLeast(0.dp)))
                                    .background(palette.cardFill(isDark))
                                    .border(
                                        width = if (selectedGlassStyle == GlassSurfaceStyle.CRYSTAL) 1.35.dp else 1.dp,
                                        color = scheme.tertiary.copy(alpha = 0.78f),
                                        shape = RoundedCornerShape(previewSheetCorner.coerceAtLeast(0.dp))
                                    )
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val padX = 9.dp.toPx()
                                    val seal = sealLineProgress.value.coerceIn(0f, 1f)
                                    // Metallic header rule
                                    drawLine(
                                        color = scheme.tertiary,
                                        start = Offset(padX, 16.dp.toPx()),
                                        end = Offset(padX + (size.width - padX * 2f) * seal, 16.dp.toPx()),
                                        strokeWidth = 2.4.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                    // Clean document body rules
                                    val muted = (if (isDark) Color.White else scheme.onSurface).copy(alpha = 0.24f)
                                    drawLine(muted, Offset(padX, 27.dp.toPx()), Offset(size.width - padX, 27.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Round)
                                    drawLine(muted, Offset(padX, 34.dp.toPx()), Offset(size.width - padX * 1.4f, 34.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Round)
                                    drawLine(
                                        color = scheme.primary.copy(alpha = 0.70f),
                                        start = Offset(padX, 45.dp.toPx()),
                                        end = Offset(padX + 14.dp.toPx() * seal, 45.dp.toPx()),
                                        strokeWidth = 2.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = selectedMotion.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface
                            )
                            Text(
                                text = selectedMotion.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                            Text(
                                text = "Tap to test sheet choreography",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDark) scheme.tertiary.copy(alpha = 0.85f) else scheme.primary.copy(alpha = 0.85f)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = scheme.primary.copy(alpha = if (isDark) 0.24f else 0.12f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .border(
                                width = 0.8.dp,
                                color = scheme.tertiary.copy(alpha = 0.50f),
                                shape = CircleShape
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Preview motion",
                                tint = if (isDark) scheme.tertiary else scheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolioMiniSheet(
    fillColor: Color,
    borderColor: Color,
    corner: Dp = 7.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Box(
        modifier = modifier
            .clip(shape)
            .background(fillColor)
            .border(width = 0.75.dp, color = borderColor, shape = shape)
    )
}

@Composable
private fun PaletteSwatchItem(
    palette: ColorPalette,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val spec = palette.spec()
    val motion = LocalDeloMotionProfile.current
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.07f else 1f,
        animationSpec = motion.heroPopSpring(),
        label = "swatch_scale"
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) spec.swatchTertiary else Color.Transparent,
        animationSpec = tween(motion.colorTransitionMs),
        label = "swatch_ring"
    )
    val sweepRotation = if (selected) {
        val transition = rememberInfiniteTransition(label = "active_swatch_orbit")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 9000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "swatch_orbit_angle"
        ).value
    } else 0f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp)
            .semantics { contentDescription = "${palette.label} color palette" }
            .testTag("settings_palette_${palette.name.lowercase()}")
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .border(
                    width = if (selected) 2.25.dp else 1.dp,
                    color = if (selected) ringColor else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
                .padding(4.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { rotationZ = sweepRotation }
                    .background(
                        Brush.sweepGradient(
                            colors = listOf(
                                spec.swatchPrimary,
                                spec.swatchSecondary,
                                spec.swatchTertiary,
                                spec.swatchPrimary
                            )
                        )
                    )
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (isDark) spec.stageAbyss.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = if (isDark) spec.swatchTertiary else spec.lightScheme.primary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = palette.label.substringBefore(' '),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
