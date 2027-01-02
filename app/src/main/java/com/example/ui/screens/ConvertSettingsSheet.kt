package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.domain.model.PaperWatermarkConfig
import com.example.domain.model.PdfDocument
import com.example.domain.model.ScalingOption
import com.example.domain.model.SheetOrderOption
import com.example.ui.components.DeloCraftBlueprintLogo
import com.example.ui.components.DeloShimmerBar
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.PlayStoreProgressRing
import com.example.ui.components.PaperWatermarkSection
import com.example.ui.components.formatWatermarkSummary
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloPalette
import com.example.ui.theme.LocalDeloMotionProfile
import com.example.ui.viewmodel.SharedWorkspaceViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MM_TO_PT = 72f / 25.4f

private enum class ConvertSheetView {
    MAIN,
    COMPRESSION,
    WATERMARK
}

private fun compressionDisplayTitle(tier: CompressionTier): String = when (tier) {
    CompressionTier.LOW -> "Max Compression"
    CompressionTier.MEDIUM -> "Medium Compression"
    CompressionTier.HIGH -> "Regular Compression"
    CompressionTier.ORIGINAL -> "Low Compression"
}

private fun compressionDisplaySubtitle(tier: CompressionTier): String = when (tier) {
    CompressionTier.LOW -> "Small size, low quality"
    CompressionTier.MEDIUM -> "Medium size, medium quality"
    CompressionTier.HIGH -> "Large size, high quality"
    CompressionTier.ORIGINAL -> "Max size, original quality"
}

private val compressionDisplayOrder = listOf(
    CompressionTier.LOW,
    CompressionTier.MEDIUM,
    CompressionTier.HIGH,
    CompressionTier.ORIGINAL
)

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
    var reduceSizeFurther by remember { mutableStateOf(savedDraftConfig?.reduceSizeFurther ?: false) }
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

    var paperWatermark by remember {
        mutableStateOf(savedDraftConfig?.watermark ?: PaperWatermarkConfig())
    }
    var watermarkEditedInSession by remember { mutableStateOf(false) }
    var watermarkError by remember { mutableStateOf<String?>(null) }

    val watermarkLogoReadable by androidx.compose.runtime.produceState(
        initialValue = true,
        key1 = paperWatermark.logoPath
    ) {
        val path = paperWatermark.logoPath
        value = if (path.isNullOrBlank()) {
            true
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                container.paperWatermarkEngine.isLogoFileReadable(path)
            }
        }
    }

    var activeView by remember { mutableStateOf(ConvertSheetView.MAIN) }
    var showPreviewAndAdvanced by remember { mutableStateOf(false) }
    var showPageSizeDialog by remember { mutableStateOf(false) }
    var showOrientationDialog by remember { mutableStateOf(false) }

    val effectiveCols = if (pagesPerSheet == PagesPerSheetPreset.CUSTOM) sheetCustomCols.coerceIn(1, 6) else pagesPerSheet.cols
    val effectiveRows = if (pagesPerSheet == PagesPerSheetPreset.CUSTOM) sheetCustomRows.coerceIn(1, 6) else pagesPerSheet.rows
    val perSheetCount = (effectiveCols * effectiveRows).coerceAtLeast(1)
    val expectedOutputSheets = ((images.size.coerceAtLeast(1) + perSheetCount - 1) / perSheetCount).coerceAtLeast(1)

    LaunchedEffect(Unit) {
        val prefs = workspaceViewModel.getDefaultPreferences()
        if (savedDraftConfig == null) {
            compressionTier = prefs.defaultCompression
            jpegQuality = prefs.defaultCompression.jpegQuality
            pageSize = prefs.defaultPageSize
            margin = prefs.defaultMargin
            marginMm = prefs.defaultMargin.marginPt / MM_TO_PT
        }
        // Hydrate saved logo & watermark settings only if user hasn't edited them in this session
        if (!watermarkEditedInSession) {
            paperWatermark = prefs.paperWatermark
        }
        workspaceViewModel.refreshSizeEstimate(compressionTier, jpegQuality, reduceSizeFurther)
    }

    LaunchedEffect(compressionTier, jpegQuality, reduceSizeFurther, images.size) {
        workspaceViewModel.refreshSizeEstimate(compressionTier, jpegQuality, reduceSizeFurther)
    }

    fun buildConfig(): ConversionConfig {
        val customW = customWidthInput.toFloatOrNull()?.coerceIn(30f, 1000f) ?: 210f
        val customH = customHeightInput.toFloatOrNull()?.coerceIn(30f, 1000f) ?: 297f
        val customQ = if (jpegQuality == compressionTier.jpegQuality) null else jpegQuality
        val presetMm = margin.marginPt / MM_TO_PT
        val customMargin = if (abs(marginMm - presetMm) < 0.25f) null else marginMm
        return ConversionConfig(
            fileName = fileName.trim().ifEmpty { container.storageHelper.defaultPdfFileName() },
            compressionTier = compressionTier,
            customJpegQuality = customQ,
            reduceSizeFurther = reduceSizeFurther,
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
            password = if (protectWithPassword) password else null,
            watermark = paperWatermark
        )
    }

    val passwordMismatch = protectWithPassword && password != confirmPassword
    val passwordEmpty = protectWithPassword && password.isEmpty()

    val palette = LocalDeloPalette.current
    val scheme = MaterialTheme.colorScheme

    ModalBottomSheet(
        onDismissRequest = {
            if (!conversionState.isConverting) {
                workspaceViewModel.updateDraftConfig(buildConfig())
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = palette.darkCardFill,
        contentColor = scheme.onSurface,
        dragHandle = null,
        modifier = Modifier.statusBarsPadding()
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            val motion = LocalDeloMotionProfile.current
            AnimatedContent(
                targetState = activeView,
                transitionSpec = {
                    DeloMotion.tabSwitchSpec(
                        forward = targetState.ordinal >= initialState.ordinal,
                        profile = motion
                    )
                },
                label = "convert_sheet_view",
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
            ) { view ->
                when (view) {
                    ConvertSheetView.MAIN -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Header: Convert to PDF + Close X
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Convert to PDF",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                IconButton(
                                    onClick = {
                                        workspaceViewModel.updateDraftConfig(buildConfig())
                                        onDismiss()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Close convert sheet"
                                    )
                                }
                            }

                            // Filename input with pencil + clear button
                            OutlinedTextField(
                                value = fileName,
                                onValueChange = { fileName = it },
                                label = { Text("File Name") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (fileName.isNotEmpty()) {
                                        IconButton(onClick = { fileName = "" }) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Clear file name",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                suffix = { Text(".pdf") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("convert_filename_input")
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            // Clean settings rows
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    // Password row (checkbox)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { protectWithPassword = !protectWithPassword }
                                            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Password",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (protectWithPassword) {
                                                Text(
                                                    text = "AES-256 encrypted",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Checkbox(
                                            checked = protectWithPassword,
                                            onCheckedChange = { protectWithPassword = it }
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = protectWithPassword,
                                        enter = expandVertically(tween(250, easing = DeloMotion.SilkEase)) + fadeIn(tween(230, easing = DeloMotion.SilkEase)),
                                        exit = shrinkVertically(tween(200, easing = DeloMotion.AppleEase)) + fadeOut(tween(170, easing = DeloMotion.AppleEase))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = password,
                                                onValueChange = { password = it },
                                                label = { Text("Enter password") },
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
                                                label = { Text("Confirm password") },
                                                singleLine = true,
                                                isError = passwordMismatch,
                                                supportingText = if (passwordMismatch) {
                                                    { Text("Passwords do not match") }
                                                } else null,
                                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )

                                    // White Margins row (checkbox)
                                    val whiteMarginsEnabled = marginMm > 1f
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (whiteMarginsEnabled) {
                                                    margin = PageMarginOption.NONE
                                                    marginMm = 0f
                                                } else {
                                                    margin = PageMarginOption.NORMAL
                                                    marginMm = 16f
                                                }
                                            }
                                            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.BorderOuter,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Text(
                                            text = "White Margins",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Checkbox(
                                            checked = whiteMarginsEnabled,
                                            onCheckedChange = { checked ->
                                                if (checked) {
                                                    margin = PageMarginOption.NORMAL
                                                    marginMm = 16f
                                                } else {
                                                    margin = PageMarginOption.NONE
                                                    marginMm = 0f
                                                }
                                            }
                                        )
                                    }

                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )

                                    // Compression Settings chevron row
                                    val compressionSubtitle = buildString {
                                        append(compressionDisplayTitle(compressionTier))
                                        if (reduceSizeFurther) append(" • Further reduced")
                                        if (estimatedSize > 0) append(" (~${StorageHelper.formatFileSize(estimatedSize)})")
                                    }
                                    ConvertSheetChevronRow(
                                        icon = Icons.Filled.Compress,
                                        title = "Compression Settings",
                                        subtitle = compressionSubtitle,
                                        onClick = { activeView = ConvertSheetView.COMPRESSION },
                                        testTag = "convert_row_compression"
                                    )

                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )

                                    // PDF Page Size chevron row
                                    ConvertSheetChevronRow(
                                        icon = Icons.Filled.Description,
                                        title = "PDF Page Size",
                                        subtitle = pageSize.label,
                                        onClick = { showPageSizeDialog = true },
                                        testTag = "convert_row_pagesize"
                                    )

                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )

                                    // Orientation chevron row
                                    ConvertSheetChevronRow(
                                        icon = Icons.Filled.ScreenRotation,
                                        title = "Orientation",
                                        subtitle = orientation.label,
                                        onClick = { showOrientationDialog = true },
                                        testTag = "convert_row_orientation"
                                    )

                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )

                                    // Paper Watermark chevron row
                                    val watermarkSubtitle = if (!paperWatermark.logoPath.isNullOrBlank() && !watermarkLogoReadable) {
                                        "Logo missing — tap to re-upload"
                                    } else {
                                        formatWatermarkSummary(paperWatermark)
                                    }
                                    ConvertSheetChevronRow(
                                        icon = Icons.Filled.BrandingWatermark,
                                        title = "Paper Watermark",
                                        subtitle = watermarkSubtitle,
                                        onClick = { activeView = ConvertSheetView.WATERMARK },
                                        testTag = "convert_row_watermark"
                                    )
                                }
                            }

                            // Expandable Live Preview & Advanced Layout Options
                            AnimatedVisibility(
                                visible = showPreviewAndAdvanced,
                                enter = expandVertically(tween(270, easing = DeloMotion.SilkEase)) + fadeIn(tween(240, easing = DeloMotion.SilkEase)),
                                exit = shrinkVertically(tween(220, easing = DeloMotion.AppleEase)) + fadeOut(tween(180, easing = DeloMotion.AppleEase))
                            ) {
                                Column(
                                    modifier = Modifier.padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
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

                                    // Custom page size inputs if CUSTOM preset chosen
                                    if (pageSize == PageSizePreset.CUSTOM) {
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

                                    // Fine JPEG quality + scaling + margin slider
                                    LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Fine JPEG Quality",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "$jpegQuality%",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Slider(
                                                value = jpegQuality.toFloat(),
                                                onValueChange = { jpegQuality = it.roundToInt().coerceIn(20, 100) },
                                                valueRange = 20f..100f,
                                                modifier = Modifier.testTag("convert_quality_slider")
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Margin Width",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${marginMm.roundToInt()} mm",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Slider(
                                                value = marginMm,
                                                onValueChange = { marginMm = it.coerceIn(0f, 36f) },
                                                valueRange = 0f..36f,
                                                modifier = Modifier.testTag("convert_margin_slider")
                                            )
                                            Row(
                                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                ScalingOption.entries.forEach { sc ->
                                                    FilterChip(
                                                        selected = scaling == sc,
                                                        onClick = { scaling = sc },
                                                        label = { Text(sc.label) }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Pages Per Sheet (N-up)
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
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Filled.GridView,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = "Pages Per Sheet",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                Text(
                                                    text = if (perSheetCount == 1) "1/sheet" else "${effectiveCols}×${effectiveRows}",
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
                                                        label = { Text(preset.label) }
                                                    )
                                                }
                                            }
                                            if (pagesPerSheet == PagesPerSheetPreset.CUSTOM) {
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
                                            if (perSheetCount > 1) {
                                                Row(
                                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    SheetOrderOption.entries.forEach { ord ->
                                                        FilterChip(
                                                            selected = sheetOrder == ord,
                                                            onClick = { sheetOrder = ord },
                                                            label = { Text(ord.label) }
                                                        )
                                                    }
                                                }
                                                Slider(
                                                    value = cellGapMm,
                                                    onValueChange = { cellGapMm = it.coerceIn(0f, 16f) },
                                                    valueRange = 0f..16f
                                                )
                                            }
                                        }
                                    }

                                    // Background, border & page numbers
                                    LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "Page Background & Extras",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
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
                                                        label = { Text(bg.label) }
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
                                                    Text("Image Border Frame", style = MaterialTheme.typography.bodyMedium)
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
                                                    Text("Include Page Numbers", style = MaterialTheme.typography.bodyMedium)
                                                }
                                                Switch(checked = includePageNumbers, onCheckedChange = { includePageNumbers = it })
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Bottom Action Row: PREVIEW (outlined pill) + CONVERT (filled pill)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showPreviewAndAdvanced = !showPreviewAndAdvanced },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                        .testTag("convert_preview_toggle")
                                ) {
                                    Text(
                                        text = if (showPreviewAndAdvanced) "HIDE PREVIEW" else "PREVIEW",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = {
                                        val cfg = buildConfig()
                                        workspaceViewModel.updateDraftConfig(cfg)
                                        workspaceViewModel.convertToPdf(cfg, onSuccess = onSuccess)
                                    },
                                    enabled = !conversionState.isConverting && !passwordMismatch && !passwordEmpty,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                        .testTag("convert_start_button")
                                ) {
                                    Text(
                                        text = "CONVERT",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    ConvertSheetView.COMPRESSION -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { activeView = ConvertSheetView.MAIN }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back to convert settings"
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Compression Settings",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (estimatedSize > 0) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = "~${StorageHelper.formatFileSize(estimatedSize)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }

                            // Reduce Size Further toggle card
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { reduceSizeFurther = !reduceSizeFurther }
                                    .testTag("compression_reduce_further")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Reduce Size Further",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Conversion time will be slightly longer",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Switch(
                                        checked = reduceSizeFurther,
                                        onCheckedChange = { reduceSizeFurther = it }
                                    )
                                }
                            }

                            // Radio cards matching video order
                            compressionDisplayOrder.forEach { tier ->
                                val selected = compressionTier == tier
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            compressionTier = tier
                                            jpegQuality = tier.jpegQuality
                                        }
                                        .testTag("convert_compression_${tier.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = compressionDisplayTitle(tier),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = compressionDisplaySubtitle(tier),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        RadioButton(
                                            selected = selected,
                                            onClick = {
                                                compressionTier = tier
                                                jpegQuality = tier.jpegQuality
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Button(
                                onClick = { activeView = ConvertSheetView.MAIN },
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("compression_ok_button")
                            ) {
                                Text(
                                    text = "OK",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    ConvertSheetView.WATERMARK -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { activeView = ConvertSheetView.MAIN }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back to convert settings"
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Paper Watermark",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            PaperWatermarkSection(
                                config = paperWatermark,
                                watermarkEngine = container.paperWatermarkEngine,
                                onConfigChange = { updated ->
                                    watermarkEditedInSession = true
                                    paperWatermark = updated
                                    watermarkError = null
                                    container.persistPaperWatermark(updated)
                                },
                                onError = { msg -> watermarkError = msg }
                            )

                            watermarkError?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Button(
                                onClick = { activeView = ConvertSheetView.MAIN },
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("watermark_done_button")
                            ) {
                                Text(
                                    text = "DONE",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }

    // PDF Page Size Radio Dialog
    if (showPageSizeDialog) {
        var pendingSize by remember(pageSize) { mutableStateOf(pageSize) }
        AlertDialog(
            onDismissRequest = { showPageSizeDialog = false },
            title = { Text("PDF Page Size") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    PageSizePreset.entries.forEach { preset ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { pendingSize = preset }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = pendingSize == preset,
                                onClick = { pendingSize = preset }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pageSize = pendingSize
                        if (pendingSize == PageSizePreset.CUSTOM) {
                            showPreviewAndAdvanced = true
                        }
                        showPageSizeDialog = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPageSizeDialog = false }) { Text("CANCEL") }
            }
        )
    }

    // Orientation Radio Dialog
    if (showOrientationDialog) {
        var pendingOrientation by remember(orientation) { mutableStateOf(orientation) }
        AlertDialog(
            onDismissRequest = { showOrientationDialog = false },
            title = { Text("Orientation") },
            text = {
                Column {
                    PageOrientationOption.entries.forEach { opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { pendingOrientation = opt }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = pendingOrientation == opt,
                                onClick = { pendingOrientation = opt }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        orientation = pendingOrientation
                        showOrientationDialog = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showOrientationDialog = false }) { Text("CANCEL") }
            }
        )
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
            title = { Text("Creating PDF…") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PlayStoreProgressRing(
                        progress = if (cur > 0) smoothProgress else null,
                        isActive = true,
                        size = 76.dp,
                        strokeWidth = 4.dp
                    ) {
                        DeloCraftBlueprintLogo(
                            modifier = Modifier.fillMaxSize(),
                            contentDescription = "Creating PDF"
                        )
                    }
                    val pct = (smoothProgress * 100f).toInt().coerceIn(0, 100)
                    Text(
                        text = if (perSheetCount > 1) "Building sheet $cur of $total ($pct%)…" else "Building page $cur of $total ($pct%)…",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    DeloShimmerBar(
                        progress = if (cur > 0) smoothProgress else null,
                        height = 7.dp,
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
private fun ConvertSheetChevronRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                    val paperAccent = Color(0xFF1E3A8A)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val mPx = min(size.width, size.height) * marginFraction
                        val footerPx = if (includePageNumbers) size.height * 0.10f else 0f
                        val availW = (size.width - mPx * 2f).coerceAtLeast(6f)
                        val availH = (size.height - mPx * 2f - footerPx).coerceAtLeast(6f)

                        if (mPx > 1f) {
                            drawRect(
                                color = paperAccent.copy(alpha = 0.45f),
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
                                color = paperAccent.copy(alpha = 0.22f),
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
                                        color = if (pageBackground == PageBackgroundOption.DARK) Color.White else paperAccent,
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
