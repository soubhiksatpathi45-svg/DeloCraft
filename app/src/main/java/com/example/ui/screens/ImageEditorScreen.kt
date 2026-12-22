package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.CropAspectPreset
import com.example.domain.model.DocumentFilter
import com.example.domain.model.DoodlePath
import com.example.domain.model.ImageEditConfig
import com.example.domain.model.NormalizedPoint
import com.example.domain.model.NormalizedRect
import com.example.domain.model.TargetDpiOption
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.SixDotPageCropOverlay
import com.example.ui.components.computeFittedImageRect
import com.example.ui.theme.DeloCrimson
import com.example.ui.theme.DeloSapphire
import com.example.ui.viewmodel.SharedWorkspaceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

private enum class EditorTab(val label: String, val icon: ImageVector) {
    CROP("Crop", Icons.Filled.Crop),
    FILTERS("Filters", Icons.Filled.AutoFixHigh),
    ADJUST("Adjust", Icons.Filled.Tune),
    ROTATE("Rotate", Icons.AutoMirrored.Filled.RotateRight),
    COMPRESS("Compress", Icons.Filled.Compress),
    DOODLE("Doodle", Icons.Filled.Brush)
}

private val EditorColors = listOf(
    0xFFE53935L,
    0xFF4F7DF3L,
    0xFF1E242BL,
    0xFF1E8E3EL,
    0xFFF29900L,
    0xFFFFFFFFL
)

private val FullPageCorners = listOf(
    NormalizedPoint(0f, 0f),
    NormalizedPoint(1f, 0f),
    NormalizedPoint(1f, 1f),
    NormalizedPoint(0f, 1f)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageEditorScreen(
    initialIndex: Int,
    container: AppContainer,
    workspaceViewModel: SharedWorkspaceViewModel,
    onBack: () -> Unit
) {
    val images by workspaceViewModel.images.collectAsStateWithLifecycle()
    if (images.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val scope = rememberCoroutineScope()
    val safeInitial = initialIndex.coerceIn(0, images.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { images.size })
    val currentImage = images.getOrNull(pagerState.currentPage) ?: images.last()
    var activeTab by remember { mutableStateOf(EditorTab.CROP) }
    var applyFilterToAll by remember { mutableStateOf(false) }
    var isAutoDetecting by remember { mutableStateOf(false) }

    // Local draft 6-dot corners while dragging so we never churn ViewModel/Room on every drag frame
    var draftCorners by remember(currentImage.id) {
        mutableStateOf(
            currentImage.editConfig.perspectiveCorners?.takeIf { it.size == 4 }
                ?: cornersFromCropRect(currentImage.editConfig.cropRect)
        )
    }

    // Re-sync draft corners when switching pages or external edit updates
    LaunchedEffect(currentImage.id, currentImage.editConfig.perspectiveCorners, currentImage.editConfig.cropRect) {
        draftCorners = currentImage.editConfig.perspectiveCorners?.takeIf { it.size == 4 }
            ?: cornersFromCropRect(currentImage.editConfig.cropRect)
    }

    // Doodle state & redo stack
    var selectedColor by remember { mutableStateOf(EditorColors.first()) }
    var isHighlighter by remember { mutableStateOf(false) }
    var strokeWidthNorm by remember { mutableFloatStateOf(0.012f) }
    val redoStack = remember(currentImage.id) { mutableStateListOf<DoodlePath>() }
    var activeStrokePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }

    fun updateEdit(transform: (ImageEditConfig) -> ImageEditConfig) {
        val updated = transform(currentImage.editConfig)
        workspaceViewModel.updateImageEdit(currentImage.id, updated)
    }

    // Estimated size for current page compression readout
    val activeTier = currentImage.editConfig.compressionTierOverride ?: CompressionTier.MEDIUM
    val estimatedPageBytes = remember(
        currentImage.sizeBytes,
        activeTier,
        currentImage.editConfig.scalePercent,
        currentImage.editConfig.targetDpi
    ) {
        val qualityFactor = activeTier.jpegQuality / 100f
        val scaleFactor = (currentImage.editConfig.scalePercent / 100f).let { it * it }
        val dpiFactor = when (currentImage.editConfig.targetDpi) {
            TargetDpiOption.AUTO -> 1f
            TargetDpiOption.DPI_72 -> 0.45f
            TargetDpiOption.DPI_150 -> 0.72f
            TargetDpiOption.DPI_300 -> 1f
        }
        (currentImage.sizeBytes * qualityFactor * scaleFactor * dpiFactor)
            .toLong()
            .coerceAtLeast(18_000L)
    }

    // Live GPU ColorFilter so filter & adjust sliders stay 60fps on budget phones
    val liveColorFilter = remember(
        currentImage.editConfig.filter,
        currentImage.editConfig.brightness,
        currentImage.editConfig.contrast,
        currentImage.editConfig.saturation
    ) {
        val androidCm = container.imageEngine.composeDocumentColorMatrix(
            filter = currentImage.editConfig.filter,
            brightness = currentImage.editConfig.brightness,
            contrast = currentImage.editConfig.contrast,
            saturation = currentImage.editConfig.saturation
        )
        ColorFilter.colorMatrix(ColorMatrix(androidCm.array))
    }

    LiquidGlassBackdrop {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Edit Page  ${pagerState.currentPage + 1} / ${images.size}",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                    },
                    actions = {
                        if (activeTab == EditorTab.DOODLE) {
                            IconButton(
                                onClick = {
                                    val doodles = currentImage.editConfig.doodles
                                    if (doodles.isNotEmpty()) {
                                        redoStack.add(doodles.last())
                                        updateEdit { it.copy(doodles = doodles.dropLast(1)) }
                                    }
                                },
                                enabled = currentImage.editConfig.doodles.isNotEmpty()
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = "Undo doodle",
                                    tint = if (currentImage.editConfig.doodles.isNotEmpty()) Color.White else Color.Gray
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (redoStack.isNotEmpty()) {
                                        val restored = redoStack.removeAt(redoStack.lastIndex)
                                        updateEdit { it.copy(doodles = it.doodles + restored) }
                                    }
                                },
                                enabled = redoStack.isNotEmpty()
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Redo,
                                    contentDescription = "Redo doodle",
                                    tint = if (redoStack.isNotEmpty()) Color.White else Color.Gray
                                )
                            }
                        }
                        TextButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("editor_done_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = DeloCrimson)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Done", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xCC0D1220)
                    )
                )
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isLandscape = maxWidth > maxHeight
                val availableWidth = maxWidth
                val maxPreviewEdge = if (container.performanceProfile.isBudgetTier) 900 else 1200

                val previewContent: @Composable (Modifier) -> Unit = { mod ->
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = activeTab != EditorTab.DOODLE && activeTab != EditorTab.CROP,
                        modifier = mod
                    ) { pageIdx ->
                        val pageImg = images[pageIdx]
                        val isCurrentPage = pageIdx == pagerState.currentPage

                        // Decode ONCE per page id — never re-decode on drag or slider ticks!
                        var baseBitmap by remember(pageImg.id) { mutableStateOf<Bitmap?>(null) }
                        var croppedBitmap by remember(pageImg.id) { mutableStateOf<Bitmap?>(null) }

                        LaunchedEffect(pageImg.id, pageImg.sourcePath) {
                            baseBitmap = withContext(Dispatchers.IO) {
                                container.imageEngine.decodeSampledBitmap(
                                    sourcePath = pageImg.sourcePath,
                                    maxLongEdgePx = maxPreviewEdge,
                                    preferRgb565 = false
                                )
                            }
                        }

                        // Build cropped/warped view from in-memory baseBitmap whenever crop or rotation changes (outside Crop tab)
                        val cropKey = Triple(
                            pageImg.editConfig.perspectiveCorners,
                            pageImg.editConfig.cropRect,
                            pageImg.editConfig.doodles
                        )
                        LaunchedEffect(baseBitmap, activeTab, cropKey) {
                            val base = baseBitmap ?: return@LaunchedEffect
                            if (activeTab == EditorTab.CROP && isCurrentPage) {
                                croppedBitmap = base
                            } else {
                                croppedBitmap = withContext(Dispatchers.Default) {
                                    // Fast in-memory geometry + doodles only; colors run on GPU ColorFilter!
                                    val geomOnly = pageImg.editConfig.copy(
                                        rotationDegrees = 0,
                                        straightenDegrees = 0f,
                                        flipHorizontal = false,
                                        flipVertical = false,
                                        filter = DocumentFilter.ORIGINAL,
                                        brightness = 0f,
                                        contrast = 1f,
                                        saturation = 1f
                                    )
                                    container.imageEngine.renderPreviewFromBase(
                                        base = base,
                                        editConfig = geomOnly,
                                        includeCropAndPerspective = true,
                                        includeDoodles = true
                                    )
                                }
                            }
                        }

                        val displayBmp = if (activeTab == EditorTab.CROP && isCurrentPage) {
                            baseBitmap
                        } else {
                            croppedBitmap ?: baseBitmap
                        }

                        val pageColorFilter = if (isCurrentPage) {
                            liveColorFilter
                        } else {
                            remember(
                                pageImg.editConfig.filter,
                                pageImg.editConfig.brightness,
                                pageImg.editConfig.contrast,
                                pageImg.editConfig.saturation
                            ) {
                                val cm = container.imageEngine.composeDocumentColorMatrix(
                                    filter = pageImg.editConfig.filter,
                                    brightness = pageImg.editConfig.brightness,
                                    contrast = pageImg.editConfig.contrast,
                                    saturation = pageImg.editConfig.saturation
                                )
                                ColorFilter.colorMatrix(ColorMatrix(cm.array))
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = displayBmp
                            if (bmp == null || bmp.isRecycled) {
                                CircularProgressIndicator(color = DeloSapphire)
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = pageImg.displayName,
                                        colorFilter = pageColorFilter,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                if (activeTab != EditorTab.CROP) {
                                                    rotationZ = pageImg.editConfig.rotationDegrees.toFloat() +
                                                        pageImg.editConfig.straightenDegrees
                                                    scaleX = if (pageImg.editConfig.flipHorizontal) -1f else 1f
                                                    scaleY = if (pageImg.editConfig.flipVertical) -1f else 1f
                                                }
                                            },
                                        contentScale = ContentScale.Fit
                                    )

                                    // 6-Dot Auto & Manual Perspective Crop Overlay (pixel-locked to fitted image rect)
                                    if (activeTab == EditorTab.CROP && isCurrentPage) {
                                        SixDotPageCropOverlay(
                                            corners = draftCorners,
                                            imageWidth = bmp.width,
                                            imageHeight = bmp.height,
                                            modifier = Modifier.fillMaxSize(),
                                            onCornersChanged = { updated ->
                                                draftCorners = updated
                                            },
                                            onDragFinished = { committed ->
                                                updateEdit {
                                                    it.copy(
                                                        perspectiveCorners = committed,
                                                        cropRect = NormalizedRect()
                                                    )
                                                }
                                            }
                                        )
                                    }

                                    // Interactive Doodle Overlay (mapped accurately to fitted page bounds)
                                    if (activeTab == EditorTab.DOODLE && isCurrentPage) {
                                        val effectiveStrokeNorm = if (isHighlighter) {
                                            (strokeWidthNorm * 2.2f).coerceAtMost(0.065f)
                                        } else {
                                            strokeWidthNorm
                                        }
                                        val effectiveAlpha = if (isHighlighter) 0.42f else 1f
                                        Canvas(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .pointerInput(selectedColor, effectiveStrokeNorm, effectiveAlpha, bmp.width, bmp.height) {
                                                    detectDragGestures(
                                                        onDragStart = { start ->
                                                            val rect = computeFittedImageRect(
                                                                size.width.toFloat(),
                                                                size.height.toFloat(),
                                                                bmp.width,
                                                                bmp.height
                                                            )
                                                            val nx = ((start.x - rect.left) / rect.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                            val ny = ((start.y - rect.top) / rect.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                            activeStrokePoints = listOf(NormalizedPoint(nx, ny))
                                                        },
                                                        onDrag = { change, _ ->
                                                            change.consume()
                                                            val rect = computeFittedImageRect(
                                                                size.width.toFloat(),
                                                                size.height.toFloat(),
                                                                bmp.width,
                                                                bmp.height
                                                            )
                                                            val p = change.position
                                                            val nx = ((p.x - rect.left) / rect.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                            val ny = ((p.y - rect.top) / rect.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                            activeStrokePoints = activeStrokePoints + NormalizedPoint(nx, ny)
                                                        },
                                                        onDragEnd = {
                                                            if (activeStrokePoints.isNotEmpty()) {
                                                                redoStack.clear()
                                                                val finished = DoodlePath(
                                                                    points = activeStrokePoints,
                                                                    colorArgb = selectedColor,
                                                                    strokeWidthNorm = effectiveStrokeNorm,
                                                                    alpha = effectiveAlpha,
                                                                    isHighlighter = isHighlighter
                                                                )
                                                                updateEdit { it.copy(doodles = it.doodles + finished) }
                                                            }
                                                            activeStrokePoints = emptyList()
                                                        },
                                                        onDragCancel = { activeStrokePoints = emptyList() }
                                                    )
                                                }
                                        ) {
                                            if (activeStrokePoints.size >= 2) {
                                                val rect = computeFittedImageRect(
                                                    size.width,
                                                    size.height,
                                                    bmp.width,
                                                    bmp.height
                                                )
                                                val path = Path().apply {
                                                    moveTo(
                                                        rect.left + activeStrokePoints[0].x * rect.width,
                                                        rect.top + activeStrokePoints[0].y * rect.height
                                                    )
                                                    for (i in 1 until activeStrokePoints.size) {
                                                        lineTo(
                                                            rect.left + activeStrokePoints[i].x * rect.width,
                                                            rect.top + activeStrokePoints[i].y * rect.height
                                                        )
                                                    }
                                                }
                                                drawPath(
                                                    path = path,
                                                    color = Color(selectedColor).copy(alpha = effectiveAlpha),
                                                    style = Stroke(
                                                        width = effectiveStrokeNorm * min(rect.width, rect.height),
                                                        cap = StrokeCap.Round,
                                                        join = StrokeJoin.Round
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val darkPanelChipColors = FilterChipDefaults.filterChipColors(
                    containerColor = Color(0xFF1A2236),
                    labelColor = Color(0xFFE3ECFC),
                    iconColor = Color(0xFFB8C7E8),
                    selectedContainerColor = DeloSapphire.copy(alpha = 0.34f),
                    selectedLabelColor = Color.White,
                    selectedLeadingIconColor = Color(0xFF9EBAFF)
                )

                val toolsPanel: @Composable (Modifier) -> Unit = { mod ->
                    Surface(
                        color = Color(0xE8101626),
                        contentColor = Color.White,
                        shape = if (isLandscape) {
                            RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
                        } else {
                            RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                        },
                        modifier = mod.border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.12f),
                            shape = if (isLandscape) {
                                RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
                            } else {
                                RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Tool Category Selector
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                EditorTab.entries.forEach { tab ->
                                    FilterChip(
                                        selected = activeTab == tab,
                                        onClick = { activeTab = tab },
                                        leadingIcon = {
                                            Icon(
                                                tab.icon,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        colors = darkPanelChipColors,
                                        modifier = Modifier.testTag("editor_tab_${tab.name.lowercase()}")
                                    )
                                }
                            }

                            when (activeTab) {
                                EditorTab.CROP -> {
                                    Text(
                                        text = "6-Dot Auto & Manual Crop",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "Drag 4 corners for perspective or side dots to align page edges.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF9FAAC2)
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                val targetId = currentImage.id
                                                val targetPath = currentImage.sourcePath
                                                isAutoDetecting = true
                                                scope.launch {
                                                    val detected = withContext(Dispatchers.Default) {
                                                        container.imageEngine.autoDetectPageBounds(targetPath)
                                                    }
                                                    if (currentImage.id == targetId) {
                                                        draftCorners = detected
                                                    }
                                                    workspaceViewModel.updateImageEdit(
                                                        targetId,
                                                        (images.firstOrNull { it.id == targetId }?.editConfig ?: currentImage.editConfig).copy(
                                                            perspectiveCorners = detected,
                                                            cropRect = NormalizedRect()
                                                        )
                                                    )
                                                    isAutoDetecting = false
                                                }
                                            },
                                            enabled = !isAutoDetecting,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("editor_auto_crop_button")
                                        ) {
                                            Icon(
                                                Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isAutoDetecting) "Detecting…" else "Auto Detect")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                draftCorners = FullPageCorners
                                                updateEdit {
                                                    it.copy(
                                                        perspectiveCorners = null,
                                                        cropRect = NormalizedRect()
                                                    )
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("editor_full_page_button")
                                        ) {
                                            Icon(
                                                Icons.Filled.Fullscreen,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Full Page", color = Color.White)
                                        }
                                    }

                                    Text(
                                        text = "Aspect Presets",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(0xFFB8C4DC)
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CropAspectPreset.entries.forEach { preset ->
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    val r = preset.ratio
                                                    val rect = if (r == null) {
                                                        NormalizedRect()
                                                    } else if (r >= 1f) {
                                                        val h = (1f / r).coerceAtMost(0.9f)
                                                        val padY = (1f - h) / 2f
                                                        NormalizedRect(0.05f, padY, 0.95f, 1f - padY)
                                                    } else {
                                                        val w = r.coerceAtMost(0.9f)
                                                        val padX = (1f - w) / 2f
                                                        NormalizedRect(padX, 0.05f, 1f - padX, 0.95f)
                                                    }
                                                    val nextCorners = cornersFromCropRect(rect)
                                                    draftCorners = nextCorners
                                                    updateEdit {
                                                        it.copy(
                                                            perspectiveCorners = if (r == null) null else nextCorners,
                                                            cropRect = NormalizedRect()
                                                        )
                                                    }
                                                },
                                                label = { Text(preset.label) },
                                                colors = darkPanelChipColors
                                            )
                                        }
                                    }
                                }

                                EditorTab.FILTERS -> {
                                    Text(
                                        text = "Document Filters",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        DocumentFilter.entries.forEach { f ->
                                            FilterChip(
                                                selected = currentImage.editConfig.filter == f,
                                                onClick = {
                                                    if (applyFilterToAll) {
                                                        workspaceViewModel.applyFilterToAll(
                                                            f,
                                                            currentImage.editConfig.brightness,
                                                            currentImage.editConfig.contrast,
                                                            currentImage.editConfig.saturation
                                                        )
                                                    } else {
                                                        updateEdit { it.copy(filter = f) }
                                                    }
                                                },
                                                label = { Text(f.label) },
                                                colors = darkPanelChipColors,
                                                modifier = Modifier.testTag("editor_filter_${f.name.lowercase()}")
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "Apply to All Pages",
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Switch(
                                            checked = applyFilterToAll,
                                            onCheckedChange = { checked ->
                                                applyFilterToAll = checked
                                                if (checked) {
                                                    workspaceViewModel.applyFilterToAll(
                                                        currentImage.editConfig.filter,
                                                        currentImage.editConfig.brightness,
                                                        currentImage.editConfig.contrast,
                                                        currentImage.editConfig.saturation
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }

                                EditorTab.ADJUST -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Brightness (${(currentImage.editConfig.brightness * 100).toInt()}%)", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                        TextButton(onClick = {
                                            updateEdit { it.copy(brightness = 0f, contrast = 1f, saturation = 1f) }
                                        }) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF9EBAFF))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Reset", color = Color(0xFF9EBAFF))
                                        }
                                    }
                                    Slider(
                                        value = currentImage.editConfig.brightness,
                                        onValueChange = { v -> updateEdit { it.copy(brightness = v) } },
                                        valueRange = -0.4f..0.4f
                                    )
                                    Text(
                                        "Contrast (${(currentImage.editConfig.contrast * 100).toInt()}%)",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Slider(
                                        value = currentImage.editConfig.contrast,
                                        onValueChange = { v -> updateEdit { it.copy(contrast = v) } },
                                        valueRange = 0.6f..1.8f
                                    )
                                    Text(
                                        "Saturation (${(currentImage.editConfig.saturation * 100).toInt()}%)",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Slider(
                                        value = currentImage.editConfig.saturation,
                                        onValueChange = { v -> updateEdit { it.copy(saturation = v) } },
                                        valueRange = 0f..2f
                                    )
                                    Button(
                                        onClick = {
                                            workspaceViewModel.applyFilterToAll(
                                                currentImage.editConfig.filter,
                                                currentImage.editConfig.brightness,
                                                currentImage.editConfig.contrast,
                                                currentImage.editConfig.saturation
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Apply Adjustments to All Pages")
                                    }
                                }

                                EditorTab.ROTATE -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { updateEdit { it.copy(rotationDegrees = (it.rotationDegrees + 270) % 360) } },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Rotate left", tint = Color.White)
                                        }
                                        OutlinedButton(
                                            onClick = { updateEdit { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) } },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate right", tint = Color.White)
                                        }
                                        OutlinedButton(
                                            onClick = { updateEdit { it.copy(flipHorizontal = !it.flipHorizontal) } },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.Flip, contentDescription = "Flip horizontal", tint = Color.White)
                                        }
                                        OutlinedButton(
                                            onClick = { updateEdit { it.copy(flipVertical = !it.flipVertical) } },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Flip V", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Straighten: ${currentImage.editConfig.straightenDegrees.toInt()}°",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White
                                        )
                                        TextButton(onClick = { updateEdit { it.copy(straightenDegrees = 0f, rotationDegrees = 0, flipHorizontal = false, flipVertical = false) } }) {
                                            Text("Reset", color = Color(0xFF9EBAFF))
                                        }
                                    }
                                    Slider(
                                        value = currentImage.editConfig.straightenDegrees,
                                        onValueChange = { deg -> updateEdit { it.copy(straightenDegrees = deg) } },
                                        valueRange = -45f..45f
                                    )
                                }

                                EditorTab.COMPRESS -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Compression & Size",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color.White
                                        )
                                        Surface(
                                            color = DeloSapphire.copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text(
                                                text = "~${StorageHelper.formatFileSize(estimatedPageBytes)} / page",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFFBDD1FF),
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilterChip(
                                            selected = currentImage.editConfig.compressionTierOverride == null,
                                            onClick = { updateEdit { it.copy(compressionTierOverride = null) } },
                                            label = { Text("Export Default") },
                                            colors = darkPanelChipColors
                                        )
                                        CompressionTier.entries.forEach { tier ->
                                            FilterChip(
                                                selected = currentImage.editConfig.compressionTierOverride == tier,
                                                onClick = { updateEdit { it.copy(compressionTierOverride = tier) } },
                                                label = { Text("${tier.label} (${tier.jpegQuality}%)") },
                                                colors = darkPanelChipColors,
                                                modifier = Modifier.testTag("editor_compression_${tier.name.lowercase()}")
                                            )
                                        }
                                    }
                                    Text(
                                        text = currentImage.editConfig.compressionTierOverride?.description
                                            ?: "Uses your PDF export compression setting.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF9FAAC2)
                                    )
                                    Text(
                                        text = "Page Scale: ${currentImage.editConfig.scalePercent}%",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Slider(
                                        value = currentImage.editConfig.scalePercent.toFloat(),
                                        onValueChange = { v -> updateEdit { it.copy(scalePercent = v.toInt()) } },
                                        valueRange = 25f..100f
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        TargetDpiOption.entries.forEach { dpi ->
                                            FilterChip(
                                                selected = currentImage.editConfig.targetDpi == dpi,
                                                onClick = { updateEdit { it.copy(targetDpi = dpi) } },
                                                label = { Text(dpi.label) },
                                                colors = darkPanelChipColors
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            workspaceViewModel.applyCompressionToAll(
                                                tier = currentImage.editConfig.compressionTierOverride,
                                                scalePercent = currentImage.editConfig.scalePercent,
                                                targetDpi = currentImage.editConfig.targetDpi
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Apply Compression to All Pages")
                                    }
                                }

                                EditorTab.DOODLE -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        EditorColors.forEach { argb ->
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(argb))
                                                    .border(
                                                        width = if (selectedColor == argb) 3.dp else 1.dp,
                                                        color = if (selectedColor == argb) Color.White else Color.Gray,
                                                        shape = CircleShape
                                                    )
                                                    .clickable { selectedColor = argb }
                                            )
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        TextButton(onClick = { updateEdit { it.copy(doodles = emptyList()) } }) {
                                            Text("Clear", color = DeloCrimson)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Highlighter Marker",
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Switch(
                                            checked = isHighlighter,
                                            onCheckedChange = { isHighlighter = it }
                                        )
                                    }
                                    Slider(
                                        value = strokeWidthNorm,
                                        onValueChange = { strokeWidthNorm = it },
                                        valueRange = 0.005f..0.035f
                                    )
                                }
                            }
                        }
                    }
                }

                if (isLandscape) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        previewContent(Modifier.weight(1f).fillMaxHeight())
                        toolsPanel(
                            if (availableWidth >= 900.dp) {
                                Modifier.widthIn(min = 340.dp, max = 430.dp).fillMaxHeight()
                            } else {
                                Modifier.weight(0.78f).fillMaxHeight()
                            }
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        previewContent(Modifier.weight(1f).fillMaxWidth())
                        toolsPanel(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

private fun cornersFromCropRect(rect: NormalizedRect): List<NormalizedPoint> = listOf(
    NormalizedPoint(rect.left, rect.top),
    NormalizedPoint(rect.right, rect.top),
    NormalizedPoint(rect.right, rect.bottom),
    NormalizedPoint(rect.left, rect.bottom)
)
