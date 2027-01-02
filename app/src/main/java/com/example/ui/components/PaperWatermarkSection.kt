package com.example.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.domain.model.PaperWatermarkConfig
import com.example.domain.model.WatermarkBgRemoveMode
import com.example.domain.model.WatermarkPageScope
import com.example.domain.model.WatermarkPlacement
import com.example.engine.PaperWatermarkEngine
import com.example.ui.theme.DeloMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private sealed interface WatermarkPreviewState {
    data object Idle : WatermarkPreviewState
    data object Loading : WatermarkPreviewState
    data class Ready(val bitmap: Bitmap) : WatermarkPreviewState
    data object Missing : WatermarkPreviewState
}

/**
 * Reusable, 100% offline "Paper Watermark" configuration section with:
 * - Zero-permission document/image picker supporting PNG, JPG, WebP, GIF, BMP, HEIC, HEIF, AVIF
 * - Smart border-connected white background removal (preserves interior white & colored logos)
 * - Paper-Press Grayscale washout toggle (ON by default)
 * - Opacity (5%–40%), Size (20%–70%), Placement, and Page Scope controls
 * - Live A4 paper preview showing the faint watermark behind crisp sample text
 */
@Composable
fun PaperWatermarkSection(
    config: PaperWatermarkConfig,
    watermarkEngine: PaperWatermarkEngine,
    onConfigChange: (PaperWatermarkConfig) -> Unit,
    onError: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var isProcessingLogo by remember { mutableStateOf(false) }
    var bgStatusNote by remember { mutableStateOf<String?>(null) }
    val currentConfig by rememberUpdatedState(config)
    val currentOnConfigChange by rememberUpdatedState(onConfigChange)
    val currentOnError by rememberUpdatedState(onError)

    fun handlePickedUri(uri: android.net.Uri?) {
        if (uri == null) return
        scope.launch {
            isProcessingLogo = true
            bgStatusNote = null
            try {
                watermarkEngine.importLogoWithMode(
                    uri = uri,
                    mode = currentConfig.bgRemoveMode,
                    tolerance = currentConfig.bgTolerance,
                    previousLogoPath = currentConfig.logoPath,
                    previousOriginalPath = currentConfig.originalLogoPath
                )
                    .onSuccess { res ->
                        bgStatusNote = res.statusNote
                        currentOnConfigChange(
                            currentConfig.copy(
                                enabled = true,
                                logoPath = res.processedPath,
                                originalLogoPath = res.originalPath
                            ).sanitized()
                        )
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        currentOnError(err.message ?: "Could not load that logo image.")
                    }
            } finally {
                isProcessingLogo = false
            }
        }
    }

    fun applyBgRemovalMode(mode: WatermarkBgRemoveMode, tolerance: Int = currentConfig.bgTolerance) {
        val updated = currentConfig.copy(bgRemoveMode = mode, bgTolerance = tolerance).sanitized()
        currentOnConfigChange(updated)
        if (updated.logoPath.isNullOrBlank()) return
        scope.launch {
            isProcessingLogo = true
            bgStatusNote = null
            try {
                watermarkEngine.reprocessExistingLogo(
                    originalPath = updated.originalLogoPath,
                    fallbackCurrentPath = updated.logoPath,
                    mode = mode,
                    tolerance = tolerance
                )
                    .onSuccess { res ->
                        bgStatusNote = res.statusNote
                        currentOnConfigChange(
                            currentConfig.copy(
                                logoPath = res.processedPath,
                                originalLogoPath = res.originalPath,
                                bgRemoveMode = mode,
                                bgTolerance = tolerance
                            ).sanitized()
                        )
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        currentOnError(err.message ?: "Could not remove background from logo.")
                    }
            } finally {
                isProcessingLogo = false
            }
        }
    }

    val documentLogoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> handlePickedUri(uri) }

    val mediaLogoPickerFallback = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> handlePickedUri(uri) }

    val previewState: WatermarkPreviewState by produceState<WatermarkPreviewState>(
        initialValue = if (config.logoPath.isNullOrBlank()) WatermarkPreviewState.Idle else WatermarkPreviewState.Loading,
        key1 = config.logoPath,
        key2 = config.grayscaleWashout
    ) {
        val path = config.logoPath
        if (path.isNullOrBlank()) {
            value = WatermarkPreviewState.Idle
            return@produceState
        }
        value = WatermarkPreviewState.Loading
        val loaded = watermarkEngine.loadPreviewBitmap(
            logoPath = path,
            grayscaleWashout = config.grayscaleWashout,
            maxEdgePx = 512
        )
        value = if (loaded != null && !loaded.isRecycled) {
            WatermarkPreviewState.Ready(loaded)
        } else {
            WatermarkPreviewState.Missing
        }
    }
    val previewBitmap: Bitmap? = (previewState as? WatermarkPreviewState.Ready)?.bitmap
    val previewImageBitmap: ImageBitmap? = remember(previewBitmap) {
        previewBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val hasLogo = !config.logoPath.isNullOrBlank()
    val logoMissing = hasLogo && !isProcessingLogo && previewState is WatermarkPreviewState.Missing

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Live A4 Paper Preview Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                A4WatermarkPreviewBox(
                    logoBitmap = previewImageBitmap,
                    config = config,
                    isProcessing = isProcessingLogo,
                    modifier = Modifier
                        .width(168.dp)
                        .aspectRatio(210f / 297f)
                        .testTag("watermark_a4_preview")
                )
                Text(
                    text = when {
                        isProcessingLogo -> "Processing logo image…"
                        logoMissing -> "Saved logo missing or unreadable — please upload again"
                        !hasLogo -> "A4 preview — upload any logo image (PNG, JPG, WebP, GIF, BMP, HEIC)"
                        !config.enabled -> "Watermark paused (logo saved locally)"
                        else -> "A4 preview • ${config.opacityPercent}% • ${config.sizePercent}% width • ${config.placement.label}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (logoMissing) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center
                )
            }
        }

        // Upload / Remove Logo Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    val launched = runCatching {
                        documentLogoPicker.launch(arrayOf("image/*"))
                    }.isSuccess
                    if (!launched) {
                        runCatching {
                            mediaLogoPickerFallback.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }.onFailure {
                            onError("No image picker app found on this device.")
                        }
                    }
                },
                enabled = !isProcessingLogo,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("watermark_upload_logo_button")
            ) {
                if (isProcessingLogo) {
                    DeloOrbitalSpinner(
                        size = 18.dp,
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Upload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (hasLogo) "Replace Logo" else "Upload Logo")
            }

            OutlinedButton(
                onClick = {
                    val oldPath = config.logoPath
                    val oldOrigPath = config.originalLogoPath
                    bgStatusNote = null
                    onConfigChange(config.copy(enabled = false, logoPath = null, originalLogoPath = null))
                    scope.launch(Dispatchers.IO) {
                        watermarkEngine.deleteLogoFile(oldPath)
                        watermarkEngine.deleteLogoFile(oldOrigPath)
                    }
                },
                enabled = hasLogo && !isProcessingLogo,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("watermark_remove_logo_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Remove Logo")
            }
        }

        // Background Remover (Free On-Device ML Kit AI + Smart Multi-Color Cutout)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Background Remover",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = bgStatusNote ?: config.bgRemoveMode.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (bgStatusNote != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WatermarkBgRemoveMode.entries.forEach { mode ->
                        FilterChip(
                            selected = config.bgRemoveMode == mode,
                            enabled = !isProcessingLogo,
                            onClick = { applyBgRemovalMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("watermark_bg_${mode.name.lowercase()}")
                        )
                    }
                }

                AnimatedVisibility(
                    visible = config.bgRemoveMode == WatermarkBgRemoveMode.SOLID_COLOR ||
                        config.bgRemoveMode == WatermarkBgRemoveMode.SMART_AI
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cutout Tolerance",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${config.bgTolerance}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = config.bgTolerance.toFloat(),
                            enabled = !isProcessingLogo,
                            onValueChange = { v ->
                                onConfigChange(config.copy(bgTolerance = v.roundToInt()).sanitized())
                            },
                            onValueChangeFinished = {
                                if (hasLogo) {
                                    applyBgRemovalMode(config.bgRemoveMode, config.bgTolerance)
                                }
                            },
                            valueRange = PaperWatermarkConfig.MIN_BG_TOLERANCE.toFloat()..
                                PaperWatermarkConfig.MAX_BG_TOLERANCE.toFloat(),
                            modifier = Modifier.testTag("watermark_bg_tolerance_slider")
                        )
                    }
                }

                if (hasLogo) {
                    OutlinedButton(
                        enabled = !isProcessingLogo,
                        onClick = { applyBgRemovalMode(WatermarkBgRemoveMode.SMART_AI) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("watermark_ai_remove_bg_button")
                    ) {
                        if (isProcessingLogo) {
                            DeloOrbitalSpinner(
                                size = 18.dp,
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Removing background…")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Run AI Background Cutout")
                        }
                    }
                }
            }
        }

        // Active toggle (only useful once a logo is saved)
        AnimatedVisibility(
            visible = hasLogo,
            enter = expandVertically(tween(280, easing = DeloMotion.SilkEase)) +
                fadeIn(tween(240, easing = DeloMotion.SilkEase)),
            exit = shrinkVertically(tween(220, easing = DeloMotion.AppleEase)) +
                fadeOut(tween(180, easing = DeloMotion.AppleEase))
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Apply Watermark on Export",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Saved on device — reused on every new PDF",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = { onConfigChange(config.copy(enabled = it)) },
                        modifier = Modifier.testTag("watermark_enabled_switch")
                    )
                }
            }
        }

        // Paper-Press Grayscale toggle
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Paper-Press Grayscale",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Print-friendly monochrome washout for B&W sheets",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = config.grayscaleWashout,
                    onCheckedChange = { onConfigChange(config.copy(grayscaleWashout = it)) },
                    modifier = Modifier.testTag("watermark_grayscale_switch")
                )
            }
        }

        // Opacity & Size sliders
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Opacity",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${config.opacityPercent}%",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = config.opacityPercent.toFloat(),
                    onValueChange = { value ->
                        onConfigChange(
                            config.copy(
                                opacityPercent = value.roundToInt().coerceIn(
                                    PaperWatermarkConfig.MIN_OPACITY_PERCENT,
                                    PaperWatermarkConfig.MAX_OPACITY_PERCENT
                                )
                            )
                        )
                    },
                    valueRange = PaperWatermarkConfig.MIN_OPACITY_PERCENT.toFloat()..
                        PaperWatermarkConfig.MAX_OPACITY_PERCENT.toFloat(),
                    steps = PaperWatermarkConfig.MAX_OPACITY_PERCENT - PaperWatermarkConfig.MIN_OPACITY_PERCENT - 1,
                    modifier = Modifier.testTag("watermark_opacity_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Size (% of page width)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${config.sizePercent}%",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = config.sizePercent.toFloat(),
                    onValueChange = { value ->
                        onConfigChange(
                            config.copy(
                                sizePercent = value.roundToInt().coerceIn(
                                    PaperWatermarkConfig.MIN_SIZE_PERCENT,
                                    PaperWatermarkConfig.MAX_SIZE_PERCENT
                                )
                            )
                        )
                    },
                    valueRange = PaperWatermarkConfig.MIN_SIZE_PERCENT.toFloat()..
                        PaperWatermarkConfig.MAX_SIZE_PERCENT.toFloat(),
                    modifier = Modifier.testTag("watermark_size_slider")
                )
            }
        }

        // Placement & Page Scope selectors
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Placement",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WatermarkPlacement.entries.forEach { mode ->
                        FilterChip(
                            selected = config.placement == mode,
                            onClick = { onConfigChange(config.copy(placement = mode)) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("watermark_placement_${mode.name.lowercase()}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "Page Scope",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WatermarkPageScope.entries.forEach { scopeOpt ->
                        FilterChip(
                            selected = config.pageScope == scopeOpt,
                            onClick = { onConfigChange(config.copy(pageScope = scopeOpt)) },
                            label = { Text(scopeOpt.label) },
                            modifier = Modifier.testTag("watermark_scope_${scopeOpt.name.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun A4WatermarkPreviewBox(
    logoBitmap: ImageBitmap?,
    config: PaperWatermarkConfig,
    isProcessing: Boolean,
    modifier: Modifier = Modifier
) {
    val clean = config.sanitized()
    val logoAlpha = if (clean.enabled) (clean.opacityPercent / 100f).coerceIn(0.05f, 0.40f) else 0f
    val sizeFraction = (clean.sizePercent / 100f).coerceIn(0.20f, 0.70f)

    BoxWithConstraints(
        modifier = modifier
            .shadow(elevation = 4.dp, shape = RoundedCornerShape(6.dp))
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFFDFDFB))
            .border(1.dp, Color(0xFFD5DCE6), RoundedCornerShape(6.dp))
    ) {
        val sheetW = maxWidth
        val sheetH = maxHeight

        // Layer 1: Watermark behind sample content
        if (logoBitmap != null && clean.enabled) {
            val aspect = logoBitmap.height.toFloat() / logoBitmap.width.toFloat().coerceAtLeast(1f)
            when (clean.placement) {
                WatermarkPlacement.CENTER -> {
                    val targetW = sheetW * sizeFraction
                    val maxH = sheetH * 0.80f
                    val drawH = (targetW * aspect).coerceAtMost(maxH)
                    val drawW = if (targetW * aspect > maxH && aspect > 0f) maxH / aspect else targetW
                    Image(
                        bitmap = logoBitmap,
                        contentDescription = "Watermark preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(width = drawW, height = drawH)
                            .alpha(logoAlpha)
                    )
                }

                WatermarkPlacement.TOP_CENTER -> {
                    val targetW = sheetW * sizeFraction
                    val maxH = sheetH * 0.42f
                    val drawH = (targetW * aspect).coerceAtMost(maxH)
                    val drawW = if (targetW * aspect > maxH && aspect > 0f) maxH / aspect else targetW
                    Image(
                        bitmap = logoBitmap,
                        contentDescription = "Watermark preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = sheetH * 0.08f)
                            .size(width = drawW, height = drawH)
                            .alpha(logoAlpha)
                    )
                }

                WatermarkPlacement.TILED -> {
                    val tileW = (sheetW * sizeFraction * 0.58f).coerceIn(sheetW * 0.14f, sheetW * 0.34f)
                    val maxTileH = sheetH * 0.24f
                    val tileH = (tileW * aspect).coerceAtMost(maxTileH)
                    val effectiveW = if (tileW * aspect > maxTileH && aspect > 0f) maxTileH / aspect else tileW
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val stepXPx = with(density) { (effectiveW * 1.48f).toPx() }.coerceAtLeast(16f)
                    val stepYPx = with(density) { (tileH * 1.65f).toPx() }.coerceAtLeast(16f)
                    val sheetWPx = with(density) { sheetW.toPx() }
                    val sheetHPx = with(density) { sheetH.toPx() }
                    val tileWPx = with(density) { effectiveW.toPx() }
                    val tileHPx = with(density) { tileH.toPx() }

                    if (sheetWPx > 0f && sheetHPx > 0f && tileWPx > 0f && tileHPx > 0f) {
                        var rowIdx = 0
                        var yPx = tileHPx * 0.15f
                        while (yPx < sheetHPx) {
                            val rowOffset = if (rowIdx % 2 == 1) stepXPx * 0.5f else 0f
                            var xPx = -tileWPx * 0.25f + rowOffset
                            while (xPx < sheetWPx + tileWPx * 0.25f) {
                                val drawX = xPx.roundToInt()
                                val drawY = yPx.roundToInt()
                                Image(
                                    bitmap = logoBitmap,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .offset { IntOffset(drawX, drawY) }
                                        .size(width = effectiveW, height = tileH)
                                        .alpha(logoAlpha)
                                )
                                xPx += stepXPx
                            }
                            yPx += stepYPx
                            rowIdx++
                        }
                    }
                }
            }
        } else if (!isProcessing && logoBitmap == null) {
            Icon(
                imageVector = Icons.Filled.BrandingWatermark,
                contentDescription = null,
                tint = Color(0xFFD1D9E6),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(42.dp)
            )
        }

        // Layer 2: Crisp simulated document text lines drawn ON TOP of the watermark
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = size.width * 0.11f
            val contentW = size.width - padX * 2f
            val ink = Color(0xFF1E293B).copy(alpha = 0.72f)
            val inkSoft = Color(0xFF334155).copy(alpha = 0.48f)

            // Title bar line
            drawRoundRect(
                color = ink,
                topLeft = Offset(padX, size.height * 0.09f),
                size = Size(contentW * 0.52f, size.height * 0.022f),
                cornerRadius = CornerRadius(2f, 2f)
            )
            // Subtitle line
            drawRoundRect(
                color = inkSoft,
                topLeft = Offset(padX, size.height * 0.128f),
                size = Size(contentW * 0.34f, size.height * 0.011f),
                cornerRadius = CornerRadius(2f, 2f)
            )

            // Paragraph blocks simulating sharp black printed text above the watermark
            val lineHeights = listOf(0.95f, 1.0f, 0.90f, 0.97f, 0.68f)
            var y = size.height * 0.21f
            val lineThick = size.height * 0.009f
            val step = size.height * 0.032f
            repeat(3) { block ->
                val factors = if (block == 2) listOf(0.92f, 0.86f, 0.58f) else lineHeights
                factors.forEach { f ->
                    drawRoundRect(
                        color = inkSoft,
                        topLeft = Offset(padX, y),
                        size = Size(contentW * f, lineThick),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                    y += step
                }
                y += size.height * 0.045f
            }

            // Thin footer indicator
            drawRoundRect(
                color = Color(0xFF64748B).copy(alpha = 0.45f),
                topLeft = Offset((size.width - size.width * 0.16f) / 2f, size.height * 0.93f),
                size = Size(size.width * 0.16f, size.height * 0.008f),
                cornerRadius = CornerRadius(2f, 2f)
            )
        }

        if (isProcessing) {
            DeloBgRemovalScanner(modifier = Modifier.fillMaxSize())
        }
    }
}

fun formatWatermarkSummary(config: PaperWatermarkConfig): String {
    if (config.logoPath.isNullOrBlank()) return "Off • Add your own logo"
    if (!config.enabled) return "Off • Logo saved"
    val grayTag = if (config.grayscaleWashout) "Grayscale" else "Color"
    return "${config.opacityPercent}% • ${config.placement.label} • $grayTag"
}
