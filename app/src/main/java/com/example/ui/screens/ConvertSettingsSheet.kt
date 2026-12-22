package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.ConversionConfig
import com.example.domain.model.PageBackgroundOption
import com.example.domain.model.PageMarginOption
import com.example.domain.model.PageOrientationOption
import com.example.domain.model.PageSizePreset
import com.example.domain.model.PagesPerSheetPreset
import com.example.domain.model.PdfDocument
import com.example.domain.model.ScalingOption
import com.example.domain.model.SheetOrderOption
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.DeloSapphire
import com.example.ui.viewmodel.SharedWorkspaceViewModel
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MM_TO_PT = 72f / 25.4f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConvertSettingsSheet(
    container: AppContainer,
    workspaceViewModel: SharedWorkspaceViewModel,
    onDismiss: () -> Unit,
    onSuccess: (PdfDocument) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val estimatedSize by workspaceViewModel.estimatedSizeBytes.collectAsStateWithLifecycle()
    val conversionState by workspaceViewModel.conversionState.collectAsStateWithLifecycle()
    val images by workspaceViewModel.images.collectAsStateWithLifecycle()
    val savedDraftConfig by workspaceViewModel.draftConfig.collectAsStateWithLifecycle()

    var fileName by remember { mutableStateOf(savedDraftConfig?.fileName ?: container.storageHelper.defaultPdfFileName()) }
    var compressionTier by remember { mutableStateOf(savedDraftConfig?.compressionTier ?: CompressionTier.MEDIUM) }
    var jpegQuality by remember {
        mutableIntStateOf(savedDraftConfig?.customJpegQuality ?: compressionTier.jpegQuality)
    }
    var pageSize by remember { mutableStateOf(savedDraftConfig?.pageSize ?: PageSizePreset.FIT_TO_IMAGE) }
    var customWidthInput by remember { mutableStateOf((savedDraftConfig?.customWidthMm ?: 210f).roundToInt().toString()) }
    var customHeightInput by remember { mutableStateOf((savedDraftConfig?.customHeightMm ?: 297f).roundToInt().toString()) }
    var orientation by remember { mutableStateOf(savedDraftConfig?.orientation ?: PageOrientationOption.AUTO) }
    var margin by remember { mutableStateOf(savedDraftConfig?.margin ?: PageMarginOption.NONE) }
    var marginMm by remember {
        mutableFloatStateOf(savedDraftConfig?.customMarginMm ?: (margin.marginPt / MM_TO_PT))
    }
    var scaling by remember { mutableStateOf(savedDraftConfig?.scaling ?: ScalingOption.FIT_INSIDE) }
    var pageBackground by remember { mutableStateOf(savedDraftConfig?.pageBackground ?: PageBackgroundOption.WHITE) }
    var includePageNumbers by remember { mutableStateOf(savedDraftConfig?.includePageNumbers ?: false) }
    var addThinBorder by remember { mutableStateOf(savedDraftConfig?.addThinBorder ?: false) }
    var pagesPerSheet by remember { mutableStateOf(savedDraftConfig?.pagesPerSheet ?: PagesPerSheetPreset.ONE) }
    var sheetCustomCols by remember { mutableIntStateOf(savedDraftConfig?.sheetCustomCols ?: 2) }
    var sheetCustomRows by remember { mutableIntStateOf(savedDraftConfig?.sheetCustomRows ?: 2) }
    var sheetOrder by remember { mutableStateOf(savedDraftConfig?.sheetOrder ?: SheetOrderOption.HORIZONTAL) }
    var cellGapMm by remember { mutableFloatStateOf(savedDraftConfig?.cellGapMm ?: 4f) }

    var protectWithPassword by remember { mutableStateOf(!savedDraftConfig?.password.isNullOrEmpty()) }
    var password by remember { mutableStateOf(savedDraftConfig?.password ?: "") }
    var confirmPassword by remember { mutableStateOf(savedDraftConfig?.password ?: "") }
    var passwordVisible by remember { mutableStateOf(false) }

    val effectiveCols = if (pagesPerSheet == PagesPerSheetPreset.CUSTOM) sheetCustomCols.coerceIn(1, 6) else pagesPerSheet.cols
    val effectiveRows = if (pagesPerSheet == PagesPerSheetPreset.CUSTOM) sheetCustomRows.coerceIn(1, 6) else pagesPerSheet.rows
    val perSheetCount = (effectiveCols * effectiveRows).coerceAtLeast(1)
    val expectedOutputSheets = ((images.size.coerceAtLeast(1) + perSheetCount - 1) / perSheetCount).coerceAtLeast(1)

    LaunchedEffect(Unit) {
        if (savedDraftConfig == null) {
            val prefs = workspaceViewModel.getDefaultPreferences()
            compressionTier = prefs.defaultCompression
            jpegQuality = prefs.defaultCompression.jpegQuality
            pageSize = prefs.defaultPageSize
            margin = prefs.defaultMargin
            marginMm = prefs.defaultMargin.marginPt / MM_TO_PT
        }
        workspaceViewModel.refreshSizeEstimate(compressionTier, jpegQuality)
    }

    LaunchedEffect(compressionTier, jpegQuality, images.size) {
        workspaceViewModel.refreshSizeEstimate(compressionTier, jpegQuality)
    }

    fun buildConfig(): ConversionConfig {
        val customW = customWidthInput.toFloatOrNull()?.coerceIn(30f, 1000f) ?: 210f
        val customH = customHeightInput.toFloatOrNull()?.coerceIn(30f, 1000f) ?: 297f
        val customQ = if (jpegQuality == compressionTier.jpegQuality) null else jpegQuality
        val presetMm = margin.marginPt / MM_TO_PT
        val customMargin = if (kotlin.math.abs(marginMm - presetMm) < 0.25f) null else marginMm
        return ConversionConfig(
            fileName = fileName,
            compressionTier = compressionTier,
            customJpegQuality = customQ,
            pageSize = pageSize,
            customWidthMm = customW,
            customHeightMm = customH,
            orientation = orientation,
            margin = margin,
            customMarginMm = customMargin,
            scaling = scaling,
            pageBackground = pageBackground,
            includePageNumbers = includePageNumbers,
            addThinBorder = addThinBorder,
            pagesPerSheet = pagesPerSheet,
            sheetCustomCols = sheetCustomCols,
            sheetCustomRows = sheetCustomRows,
            sheetOrder = sheetOrder,
            cellGapMm = cellGapMm,
            password = if (protectWithPassword) password else null
        )
    }

    val passwordMismatch = protectWithPassword && password != confirmPassword
    val passwordEmpty = protectWithPassword && password.isEmpty()

    ModalBottomSheet(
        onDismissRequest = {
            if (!conversionState.isConverting) {
                workspaceViewModel.updateDraftConfig(buildConfig())
                onDismiss()
            }
        },
        sheetState = sheetState
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "PDF Export Customization",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (perSheetCount > 1) {
                                "${images.size} image${if (images.size == 1) "" else "s"} → $expectedOutputSheets sheet${if (expectedOutputSheets == 1) "" else "s"} ($perSheetCount/sheet)"
                            } else {
                                "${images.size} page${if (images.size == 1) "" else "s"} ready to craft offline"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (estimatedSize > 0) "~${StorageHelper.formatFileSize(estimatedSize)}" else "Calculating…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Live Page Layout Preview + Active Summary
                PageLayoutPreviewCard(
                    pageSize = pageSize,
                    customWidthMm = customWidthInput.toFloatOrNull() ?: 210f,
                    customHeightMm = customHeightInput.toFloatOrNull() ?: 297f,
                    orientation = orientation,
                    marginMm = marginMm,
                    scaling = scaling,
                    pageBackground = pageBackground,
                    addThinBorder = addThinBorder,
                    includePageNumbers = includePageNumbers,
                    jpegQuality = jpegQuality,
                    cols = effectiveCols,
                    rows = effectiveRows,
                    sheetOrder = sheetOrder,
                    cellGapMm = cellGapMm,
                    totalImages = images.size.coerceAtLeast(1),
                    totalSheets = expectedOutputSheets
                )

                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("PDF File Name") },
                    suffix = { Text(".pdf") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("convert_filename_input")
                )

                // 1. Compression Quality & Fine JPEG Quality Slider
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Compression Quality",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$jpegQuality% JPEG",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CompressionTier.entries.forEach { tier ->
                                FilterChip(
                                    selected = compressionTier == tier,
                                    onClick = {
                                        compressionTier = tier
                                        jpegQuality = tier.jpegQuality
                                    },
                                    label = { Text(tier.label) },
                                    modifier = Modifier.testTag("convert_compression_${tier.name.lowercase()}")
                                )
                            }
                        }
                        Slider(
                            value = jpegQuality.toFloat(),
                            onValueChange = { jpegQuality = it.roundToInt().coerceIn(20, 100) },
                            valueRange = 20f..100f,
                            modifier = Modifier.testTag("convert_quality_slider")
                        )
                        Text(
                            text = "${compressionTier.description} • Custom quality: $jpegQuality%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 2. Page Size & Orientation
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Page Size",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PageSizePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = pageSize == preset,
                                    onClick = { pageSize = preset },
                                    label = { Text(preset.label) },
                                    modifier = Modifier.testTag("convert_pagesize_${preset.name.lowercase()}")
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = pageSize == PageSizePreset.CUSTOM,
                            enter = expandVertically(tween(220, easing = DeloMotion.AppleEase)) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(180, easing = DeloMotion.AppleEase)) + fadeOut(tween(150))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = customWidthInput,
                                    onValueChange = { v -> customWidthInput = v.filter { it.isDigit() || it == '.' } },
                                    label = { Text("Width (mm)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("convert_custom_width")
                                )
                                OutlinedTextField(
                                    value = customHeightInput,
                                    onValueChange = { v -> customHeightInput = v.filter { it.isDigit() || it == '.' } },
                                    label = { Text("Height (mm)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("convert_custom_height")
                                )
                            }
                        }

                        HorizontalDivider()

                        Text(
                            text = "Orientation & Scaling",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PageOrientationOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = orientation == opt,
                                    onClick = { orientation = opt },
                                    label = { Text(opt.label) },
                                    modifier = Modifier.testTag("convert_orient_${opt.name.lowercase()}")
                                )
                            }
                            ScalingOption.entries.forEach { sc ->
                                FilterChip(
                                    selected = scaling == sc,
                                    onClick = { scaling = sc },
                                    label = { Text(sc.label) },
                                    modifier = Modifier.testTag("convert_scale_${sc.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                // 2b. Multiple Pages Per Sheet (N-Up)
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GridView,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Pages Per Sheet",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = if (perSheetCount == 1) "1 page/sheet" else "${effectiveCols}×${effectiveRows} ($perSheetCount/sheet)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PagesPerSheetPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = pagesPerSheet == preset,
                                    onClick = {
                                        pagesPerSheet = preset
                                        if (preset != PagesPerSheetPreset.CUSTOM) {
                                            sheetCustomCols = preset.cols
                                            sheetCustomRows = preset.rows
                                        }
                                    },
                                    label = { Text(preset.label) },
                                    modifier = Modifier.testTag("convert_nup_${preset.name.lowercase()}")
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = pagesPerSheet == PagesPerSheetPreset.CUSTOM,
                            enter = expandVertically(tween(220, easing = DeloMotion.AppleEase)) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(180, easing = DeloMotion.AppleEase)) + fadeOut(tween(150))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SheetCountStepper(
                                    label = "Columns",
                                    value = sheetCustomCols,
                                    onDecrement = { if (sheetCustomCols > 1) sheetCustomCols-- },
                                    onIncrement = { if (sheetCustomCols < 6) sheetCustomCols++ },
                                    modifier = Modifier.weight(1f)
                                )
                                SheetCountStepper(
                                    label = "Rows",
                                    value = sheetCustomRows,
                                    onDecrement = { if (sheetCustomRows > 1) sheetCustomRows-- },
                                    onIncrement = { if (sheetCustomRows < 6) sheetCustomRows++ },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = perSheetCount > 1,
                            enter = expandVertically(tween(220, easing = DeloMotion.AppleEase)) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(180, easing = DeloMotion.AppleEase)) + fadeOut(tween(150))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HorizontalDivider()
                                Text(
                                    text = "Reading Order",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SheetOrderOption.entries.forEach { ord ->
                                        FilterChip(
                                            selected = sheetOrder == ord,
                                            onClick = { sheetOrder = ord },
                                            label = { Text(ord.label) },
                                            modifier = Modifier.testTag("convert_nup_order_${ord.name.lowercase()}")
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Page Cell Gap", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                    Text("${cellGapMm.roundToInt()} mm", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                }
                                Slider(
                                    value = cellGapMm,
                                    onValueChange = { cellGapMm = it.coerceIn(0f, 16f) },
                                    valueRange = 0f..16f,
                                    modifier = Modifier.testTag("convert_nup_gap_slider")
                                )
                            }
                        }
                    }
                }

                // 3. Page Margin Presets + Custom Margin Slider (0–36 mm)
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Page Margin",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${marginMm.roundToInt()} mm",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PageMarginOption.entries.forEach { m ->
                                FilterChip(
                                    selected = margin == m && kotlin.math.abs(marginMm - (m.marginPt / MM_TO_PT)) < 0.5f,
                                    onClick = {
                                        margin = m
                                        marginMm = m.marginPt / MM_TO_PT
                                    },
                                    label = { Text(m.label) },
                                    modifier = Modifier.testTag("convert_margin_${m.name.lowercase()}")
                                )
                            }
                        }
                        Slider(
                            value = marginMm,
                            onValueChange = { marginMm = it.coerceIn(0f, 36f) },
                            valueRange = 0f..36f,
                            modifier = Modifier.testTag("convert_margin_slider")
                        )
                    }
                }

                // 4. Page Background, Image Border, Page Numbers & Password
                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Page Background & Extras",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PageBackgroundOption.entries.forEach { bg ->
                                FilterChip(
                                    selected = pageBackground == bg,
                                    onClick = { pageBackground = bg },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(Color(bg.r, bg.g, bg.b))
                                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                        )
                                    },
                                    label = { Text(bg.label) },
                                    modifier = Modifier.testTag("convert_bg_${bg.name.lowercase()}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.BorderOuter, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Image Border Frame", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    Text("Subtle crisp hairline around each photo", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(checked = addThinBorder, onCheckedChange = { addThinBorder = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.FormatListNumbered, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Include Page Numbers", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    Text("Footer label (e.g. 1 / ${images.size})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(checked = includePageNumbers, onCheckedChange = { includePageNumbers = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Protect with Password", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    Text("AES-128 PDF password encryption", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(checked = protectWithPassword, onCheckedChange = { protectWithPassword = it })
                        }

                        AnimatedVisibility(
                            visible = protectWithPassword,
                            enter = expandVertically(tween(220, easing = DeloMotion.AppleEase)) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(180, easing = DeloMotion.AppleEase)) + fadeOut(tween(150))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text("Password") },
                                    singleLine = true,
                                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    trailingIcon = {
                                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                            Icon(
                                                if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = "Toggle password visibility"
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = confirmPassword,
                                    onValueChange = { confirmPassword = it },
                                    label = { Text("Confirm Password") },
                                    singleLine = true,
                                    isError = passwordMismatch,
                                    supportingText = if (passwordMismatch) { { Text("Passwords do not match") } } else null,
                                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val cfg = buildConfig()
                        workspaceViewModel.updateDraftConfig(cfg)
                        workspaceViewModel.convertToPdf(cfg, onSuccess = onSuccess)
                    },
                    enabled = !conversionState.isConverting && !passwordMismatch && !passwordEmpty,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("convert_start_button")
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (perSheetCount > 1) {
                            "Craft PDF ($expectedOutputSheets sheet${if (expectedOutputSheets == 1) "" else "s"} • $perSheetCount/sheet)"
                        } else {
                            "Craft PDF (${images.size} pages)"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (conversionState.isConverting) {
        val total = conversionState.totalPages.coerceAtLeast(1)
        val cur = conversionState.currentPage.coerceIn(0, total)
        val smoothProgress by animateFloatAsState(
            targetValue = cur.toFloat() / total.toFloat(),
            animationSpec = tween(180, easing = DeloMotion.AppleEase),
            label = "convert_progress"
        )
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Crafting PDF…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = if (perSheetCount > 1) "Crafting sheet $cur of $total…" else "Crafting page $cur of $total…",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    LinearProgressIndicator(
                        progress = { smoothProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { workspaceViewModel.cancelConversion() }) {
                    Text("Cancel")
                }
            }
        )
    }

    conversionState.errorMessage?.let { err ->
        AlertDialog(
            onDismissRequest = { workspaceViewModel.clearConversionError() },
            title = { Text("Conversion Error") },
            text = { Text(err) },
            confirmButton = {
                TextButton(onClick = { workspaceViewModel.clearConversionError() }) { Text("OK") }
            }
        )
    }
}

@Composable
private fun SheetCountStepper(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onDecrement,
                enabled = value > 1
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "Decrease $label", modifier = Modifier.size(18.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = "$value",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = onIncrement,
                enabled = value < 6
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Increase $label", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun PageLayoutPreviewCard(
    pageSize: PageSizePreset,
    customWidthMm: Float,
    customHeightMm: Float,
    orientation: PageOrientationOption,
    marginMm: Float,
    scaling: ScalingOption,
    pageBackground: PageBackgroundOption,
    addThinBorder: Boolean,
    includePageNumbers: Boolean,
    jpegQuality: Int,
    cols: Int,
    rows: Int,
    sheetOrder: SheetOrderOption,
    cellGapMm: Float,
    totalImages: Int,
    totalSheets: Int
) {
    val perSheet = (cols * rows).coerceAtLeast(1)
    val baseW = when (pageSize) {
        PageSizePreset.FIT_TO_IMAGE -> 210f
        PageSizePreset.CUSTOM -> customWidthMm.coerceIn(30f, 1000f)
        else -> pageSize.widthPt
    }
    val baseH = when (pageSize) {
        PageSizePreset.FIT_TO_IMAGE -> 297f
        PageSizePreset.CUSTOM -> customHeightMm.coerceIn(30f, 1000f)
        else -> pageSize.heightPt
    }
    val (effW, effH) = when (orientation) {
        PageOrientationOption.PORTRAIT -> min(baseW, baseH) to max(baseW, baseH)
        PageOrientationOption.LANDSCAPE -> max(baseW, baseH) to min(baseW, baseH)
        PageOrientationOption.AUTO -> {
            if (perSheet > 1 && cols > rows) max(baseW, baseH) to min(baseW, baseH) else baseW to baseH
        }
    }
    val animatedAspect by animateFloatAsState(
        targetValue = (effW / effH.coerceAtLeast(1f)).coerceIn(0.45f, 2.2f),
        animationSpec = DeloMotion.snappySpring(),
        label = "preview_aspect"
    )
    val animatedBgColor by animateColorAsState(
        targetValue = Color(pageBackground.r, pageBackground.g, pageBackground.b),
        animationSpec = tween(220, easing = DeloMotion.AppleEase),
        label = "preview_bg"
    )
    val marginFraction by animateFloatAsState(
        targetValue = (marginMm / 120f).coerceIn(0f, 0.24f),
        animationSpec = tween(180, easing = DeloMotion.AppleEase),
        label = "preview_margin"
    )
    val gapFraction by animateFloatAsState(
        targetValue = (cellGapMm / 110f).coerceIn(0f, 0.12f),
        animationSpec = tween(180, easing = DeloMotion.AppleEase),
        label = "preview_gap"
    )
    val textMeasurer = rememberTextMeasurer()

    LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.size(width = 82.dp, height = 90.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .then(
                            if (animatedAspect >= 1f) {
                                Modifier.fillMaxWidth().aspectRatio(animatedAspect)
                            } else {
                                Modifier.height(84.dp).aspectRatio(animatedAspect)
                            }
                        )
                        .clip(RoundedCornerShape(4.dp))
                        .background(animatedBgColor)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val mPx = min(size.width, size.height) * marginFraction
                        val footerPx = if (includePageNumbers) size.height * 0.10f else 0f
                        val availW = (size.width - mPx * 2f).coerceAtLeast(6f)
                        val availH = (size.height - mPx * 2f - footerPx).coerceAtLeast(6f)

                        if (mPx > 1f) {
                            drawRect(
                                color = DeloSapphire.copy(alpha = 0.45f),
                                topLeft = Offset(mPx, mPx),
                                size = Size(availW, availH),
                                style = Stroke(
                                    width = 1.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                                )
                            )
                        }

                        val gapPx = if (perSheet > 1) min(size.width, size.height) * gapFraction else 0f
                        val cellW = ((availW - gapPx * (cols - 1)) / cols).coerceAtLeast(3f)
                        val cellH = ((availH - gapPx * (rows - 1)) / rows).coerceAtLeast(3f)

                        for (slot in 0 until perSheet) {
                            val (col, row) = when (sheetOrder) {
                                SheetOrderOption.HORIZONTAL -> (slot % cols) to (slot / cols)
                                SheetOrderOption.VERTICAL -> (slot / rows) to (slot % rows)
                            }
                            val cellLeft = mPx + col * (cellW + gapPx)
                            val cellTop = mPx + row * (cellH + gapPx)
                            val imgPad = if (scaling == ScalingOption.FILL_PAGE) 0f else min(cellW, cellH) * 0.08f
                            val imgLeft = cellLeft + imgPad
                            val imgTop = cellTop + imgPad
                            val imgW = (cellW - imgPad * 2f).coerceAtLeast(2f)
                            val imgH = (cellH - imgPad * 2f).coerceAtLeast(2f)

                            drawRoundRect(
                                color = DeloSapphire.copy(alpha = 0.24f),
                                topLeft = Offset(imgLeft, imgTop),
                                size = Size(imgW, imgH),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )

                            if (addThinBorder) {
                                drawRect(
                                    color = if (pageBackground == PageBackgroundOption.DARK) Color(0xFF94A3B8) else Color(0xFF475569),
                                    topLeft = Offset(imgLeft, imgTop),
                                    size = Size(imgW, imgH),
                                    style = Stroke(width = 0.9.dp.toPx())
                                )
                            }

                            if (perSheet in 2..16 && imgW > 10f && imgH > 10f) {
                                val labelLayout = textMeasurer.measure(
                                    text = "${slot + 1}",
                                    style = TextStyle(
                                        color = if (pageBackground == PageBackgroundOption.DARK) Color.White else DeloSapphire,
                                        fontSize = if (perSheet <= 6) 7.sp else 5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                drawText(
                                    textLayoutResult = labelLayout,
                                    topLeft = Offset(
                                        imgLeft + (imgW - labelLayout.size.width) / 2f,
                                        imgTop + (imgH - labelLayout.size.height) / 2f
                                    )
                                )
                            }
                        }

                        if (includePageNumbers) {
                            val barW = size.width * 0.24f
                            drawRoundRect(
                                color = if (pageBackground == PageBackgroundOption.DARK) Color(0xFFCBD5E1) else Color(0xFF64748B),
                                topLeft = Offset((size.width - barW) / 2f, size.height - footerPx * 0.65f),
                                size = Size(barW, 2.5.dp.toPx()),
                                cornerRadius = CornerRadius(2f, 2f)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Live Layout Preview",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = if (perSheet > 1) {
                        "${pageSize.label} • ${orientation.label} • $perSheet/sheet (${cols}×${rows})"
                    } else {
                        "${pageSize.label} • ${orientation.label}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Margin ${marginMm.roundToInt()}mm • ${scaling.label} • $jpegQuality% Quality",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (perSheet > 1) {
                        "$totalImages imgs → $totalSheets sheet${if (totalSheets == 1) "" else "s"} • ${pageBackground.label}"
                    } else {
                        "${pageBackground.label} • ${if (includePageNumbers) "Footer 1/$totalSheets" else "No footer"}${if (addThinBorder) " • Border" else ""}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
