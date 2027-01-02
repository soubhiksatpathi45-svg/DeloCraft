package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.ui.components.DeloFolioLoader
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.DocumentFilter
import com.example.domain.model.DoodlePath
import com.example.domain.model.ImageEditConfig
import com.example.domain.model.NormalizedPoint
import com.example.domain.model.NormalizedRect
import com.example.domain.model.TargetDpiOption
import com.example.ui.components.SixDotPageCropOverlay
import com.example.ui.components.computeFittedImageRect
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloMotionProfile
import com.example.ui.theme.LocalDeloPalette
import com.example.ui.viewmodel.SharedWorkspaceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

private enum class EditorMode {
    FILTER,
    CROP,
    ADJUST,
    DOODLE,
    COMPRESS
}

private enum class AdjustChannel(val label: String, val icon: ImageVector) {
    CONTRAST("Contrast", Icons.Filled.Contrast),
    BRIGHTNESS("Brightness", Icons.Filled.Brightness6),
    DETAILS("Details", Icons.Filled.ChangeHistory)
}

private val EditorDoodleColors = listOf(
    0xFFE53935L,
    0xFF5574FFL,
    0xFF1E242BL,
    0xFF1E8E3EL,
    0xFFF59E0BL,
    0xFFFFFFFFL
)

private val FullPageCorners = listOf(
    NormalizedPoint(0f, 0f),
    NormalizedPoint(1f, 0f),
    NormalizedPoint(1f, 1f),
    NormalizedPoint(0f, 1f)
)

private val CropAutoActiveAmber = Color(0xFFF5A623)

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
    val editorContext = androidx.compose.ui.platform.LocalContext.current
    val safeInitial = initialIndex.coerceIn(0, images.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { images.size })
    val currentImage = images.getOrNull(pagerState.currentPage) ?: images.last()

    var mode by remember { mutableStateOf(EditorMode.FILTER) }
    var activeAdjustChannel by remember { mutableStateOf(AdjustChannel.CONTRAST) }
    var adjustSnapshot by remember(currentImage.id) { mutableStateOf<ImageEditConfig?>(null) }
    var fitZoomed by remember { mutableStateOf(false) }
    var isAutoDetecting by remember { mutableStateOf(false) }
    var autoCropActive by remember(currentImage.id) {
        mutableStateOf(currentImage.editConfig.perspectiveCorners != null)
    }
    var showRenameDialog by remember { mutableStateOf(false) }

    var draftCorners by remember(currentImage.id) {
        mutableStateOf(
            currentImage.editConfig.perspectiveCorners?.takeIf { it.size == 4 }
                ?: cornersFromCropRect(currentImage.editConfig.cropRect)
        )
    }
    LaunchedEffect(currentImage.id, currentImage.editConfig.perspectiveCorners, currentImage.editConfig.cropRect) {
        draftCorners = currentImage.editConfig.perspectiveCorners?.takeIf { it.size == 4 }
            ?: cornersFromCropRect(currentImage.editConfig.cropRect)
    }

    // Doodle state
    var selectedColor by remember { mutableLongStateOf(EditorDoodleColors.first()) }
    var isHighlighter by remember { mutableStateOf(false) }
    var strokeWidthNorm by remember { mutableFloatStateOf(0.012f) }
    val redoStack = remember(currentImage.id) { mutableStateListOf<DoodlePath>() }
    var activeStrokePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }

    fun updateEdit(transform: (ImageEditConfig) -> ImageEditConfig) {
        val updated = transform(currentImage.editConfig)
        workspaceViewModel.updateImageEdit(currentImage.id, updated)
    }

    // Live GPU ColorFilter so filter & adjust sliders stay 60/120fps
    val liveColorFilter = remember(
        currentImage.editConfig.filter,
        currentImage.editConfig.brightness,
        currentImage.editConfig.contrast,
        currentImage.editConfig.saturation,
        currentImage.editConfig.details
    ) {
        val androidCm = container.imageEngine.composeDocumentColorMatrix(
            filter = currentImage.editConfig.filter,
            brightness = currentImage.editConfig.brightness,
            contrast = currentImage.editConfig.contrast,
            saturation = currentImage.editConfig.saturation,
            details = currentImage.editConfig.details
        )
        ColorFilter.colorMatrix(ColorMatrix(androidCm.array))
    }

    // Real filter preview matrices (computed once, GPU-applied to small thumbnail)
    val filterPreviewMatrices = remember {
        DocumentFilter.EditorStrip.associateWith { f ->
            val cm = container.imageEngine.composeDocumentColorMatrix(filter = f)
            ColorFilter.colorMatrix(ColorMatrix(cm.array))
        }
    }

    // Estimated size for compression mode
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
        (currentImage.sizeBytes * qualityFactor * scaleFactor * dpiFactor).toLong().coerceAtLeast(18_000L)
    }

    val palette = LocalDeloPalette.current
    val scheme = MaterialTheme.colorScheme
    val canvasBg = palette.darkBgMid
    val barBg = palette.darkCardFill
    val barFg = scheme.onSurface
    val barMuted = scheme.onSurfaceVariant
    val primaryIndigo = scheme.primary

    // Small thumbnail bitmap of current page for live filter strip previews
    var stripBaseThumb by remember(currentImage.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(currentImage.id, currentImage.sourcePath, currentImage.editConfig.perspectiveCorners, currentImage.editConfig.cropRect) {
        val thumb = withContext(Dispatchers.Default) {
            val raw = container.imageEngine.decodeSampledBitmap(
                sourcePath = currentImage.sourcePath,
                maxLongEdgePx = 160,
                preferRgb565 = true
            ) ?: return@withContext null
            val geom = currentImage.editConfig.copy(
                filter = DocumentFilter.ORIGINAL,
                brightness = 0f,
                contrast = 1f,
                saturation = 1f,
                details = 0f,
                doodles = emptyList()
            )
            container.imageEngine.renderPreviewFromBase(
                base = raw,
                editConfig = geom,
                includeCropAndPerspective = true,
                includeDoodles = false
            ).also { if (it !== raw && !raw.isRecycled) raw.recycle() }
        }
        stripBaseThumb = thumb
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = canvasBg,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable { showRenameDialog = true }
                            .padding(end = 4.dp)
                    ) {
                        Text(
                            text = currentImage.displayName,
                            color = barFg,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Rename page",
                            tint = barMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (mode == EditorMode.FILTER) {
                                onBack()
                            } else {
                                mode = EditorMode.FILTER
                            }
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = barFg
                        )
                    }
                },
                actions = {
                    if (mode != EditorMode.CROP) {
                        IconButton(
                            onClick = { mode = EditorMode.CROP },
                            modifier = Modifier.testTag("editor_tab_crop")
                        ) {
                            Icon(Icons.Filled.Crop, contentDescription = "Crop page", tint = barFg)
                        }
                        IconButton(onClick = { fitZoomed = !fitZoomed }) {
                            Icon(
                                imageVector = if (fitZoomed) Icons.Filled.FitScreen else Icons.Filled.Fullscreen,
                                contentDescription = if (fitZoomed) "Fit image" else "Fill preview",
                                tint = barFg
                            )
                        }
                        IconButton(
                            onClick = {
                                val idToRemove = currentImage.id
                                workspaceViewModel.removeImage(idToRemove)
                                if (images.size <= 1) onBack()
                            }
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete page", tint = barFg)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = barBg
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Centered Preview Area + Page Pill Counter
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val maxPreviewEdge = if (container.performanceProfile.isBudgetTier) 900 else 1200
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = mode == EditorMode.FILTER,
                    modifier = Modifier.fillMaxSize()
                ) { pageIdx ->
                    val pageImg = images[pageIdx]
                    val isCurrentPage = pageIdx == pagerState.currentPage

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

                    val cropKey = Triple(
                        pageImg.editConfig.perspectiveCorners,
                        pageImg.editConfig.cropRect,
                        pageImg.editConfig.doodles
                    )
                    LaunchedEffect(baseBitmap, mode, cropKey) {
                        val base = baseBitmap ?: return@LaunchedEffect
                        if (mode == EditorMode.CROP && isCurrentPage) {
                            croppedBitmap = base
                        } else {
                            croppedBitmap = withContext(Dispatchers.Default) {
                                val geomOnly = pageImg.editConfig.copy(
                                    rotationDegrees = 0,
                                    straightenDegrees = 0f,
                                    flipHorizontal = false,
                                    flipVertical = false,
                                    filter = DocumentFilter.ORIGINAL,
                                    brightness = 0f,
                                    contrast = 1f,
                                    saturation = 1f,
                                    details = 0f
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

                    val displayBmp = if (mode == EditorMode.CROP && isCurrentPage) baseBitmap else (croppedBitmap ?: baseBitmap)
                    val pageColorFilter = if (mode == EditorMode.CROP && isCurrentPage) {
                        null
                    } else if (isCurrentPage) {
                        liveColorFilter
                    } else {
                        remember(
                            pageImg.editConfig.filter,
                            pageImg.editConfig.brightness,
                            pageImg.editConfig.contrast,
                            pageImg.editConfig.saturation,
                            pageImg.editConfig.details
                        ) {
                            val cm = container.imageEngine.composeDocumentColorMatrix(
                                filter = pageImg.editConfig.filter,
                                brightness = pageImg.editConfig.brightness,
                                contrast = pageImg.editConfig.contrast,
                                saturation = pageImg.editConfig.saturation,
                                details = pageImg.editConfig.details
                            )
                            ColorFilter.colorMatrix(ColorMatrix(cm.array))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (fitZoomed && mode == EditorMode.FILTER) 0.dp else 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = displayBmp
                        if (bmp == null || bmp.isRecycled) {
                            DeloFolioLoader(size = 64.dp, label = "Preparing image…")
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                val editorImage = remember(bmp) {
                                    bmp.takeIf { !it.isRecycled }?.asImageBitmap()
                                }
                                if (editorImage != null) {
                                    Image(
                                        bitmap = editorImage,
                                        contentDescription = pageImg.displayName,
                                        colorFilter = pageColorFilter,
                                        filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                rotationZ = pageImg.editConfig.rotationDegrees.toFloat() +
                                                    pageImg.editConfig.straightenDegrees
                                                scaleX = if (pageImg.editConfig.flipHorizontal) -1f else 1f
                                                scaleY = if (pageImg.editConfig.flipVertical) -1f else 1f
                                            },
                                        contentScale = if (fitZoomed && mode == EditorMode.FILTER) ContentScale.Crop else ContentScale.Fit
                                    )
                                }

                                if (mode == EditorMode.CROP && isCurrentPage) {
                                    SixDotPageCropOverlay(
                                        corners = draftCorners,
                                        imageWidth = bmp.width,
                                        imageHeight = bmp.height,
                                        modifier = Modifier.fillMaxSize(),
                                        onCornersChanged = { updated -> draftCorners = updated },
                                        onDragFinished = { committed ->
                                            autoCropActive = true
                                            updateEdit {
                                                it.copy(
                                                    perspectiveCorners = committed,
                                                    cropRect = NormalizedRect()
                                                )
                                            }
                                        }
                                    )
                                }

                                if (mode == EditorMode.DOODLE && isCurrentPage) {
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
                                                            size.width.toFloat(), size.height.toFloat(), bmp.width, bmp.height
                                                        )
                                                        val nx = ((start.x - rect.left) / rect.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                        val ny = ((start.y - rect.top) / rect.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                        activeStrokePoints = listOf(NormalizedPoint(nx, ny))
                                                    },
                                                    onDrag = { change, _ ->
                                                        change.consume()
                                                        val rect = computeFittedImageRect(
                                                            size.width.toFloat(), size.height.toFloat(), bmp.width, bmp.height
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
                                            val rect = computeFittedImageRect(size.width, size.height, bmp.width, bmp.height)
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

                // Floating Page Counter Pill (e.g. "1/1") matching video 0:05–0:26
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xCC24293B),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1}/${images.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }
            }

            // Bottom Control Panel (swaps smoothly between Filter Strip, Adjust, Crop, Doodle, Compress)
            Surface(
                color = barBg,
                contentColor = barFg,
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    val motion = LocalDeloMotionProfile.current
                    AnimatedContent(
                        targetState = mode,
                        transitionSpec = { DeloMotion.fadeThroughSpec(motion) },
                        label = "editor_bottom_mode"
                    ) { activeMode ->
                        when (activeMode) {
                            EditorMode.FILTER -> {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Live Filter Thumbnail Strip (exact video order & look)
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(DocumentFilter.EditorStrip, key = { it.name }) { filter ->
                                            val selected = currentImage.editConfig.filter == filter
                                            val filterMatrix = filterPreviewMatrices[filter]
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier
                                                    .width(66.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .border(
                                                        width = if (selected) 2.dp else 1.dp,
                                                        color = if (selected) primaryIndigo else barMuted.copy(alpha = 0.25f),
                                                        shape = RoundedCornerShape(8.dp)
                                                    )
                                                    .clickable {
                                                        updateEdit { it.copy(filter = filter) }
                                                    }
                                                    .testTag("editor_filter_${filter.name.lowercase()}")
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(66.dp)
                                                        .background(scheme.surfaceVariant),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    val thumb = stripBaseThumb
                                                    val thumbImage = remember(thumb) {
                                                        thumb?.takeIf { !it.isRecycled }?.asImageBitmap()
                                                    }
                                                    if (thumbImage != null) {
                                                        Image(
                                                            bitmap = thumbImage,
                                                            contentDescription = filter.label,
                                                            colorFilter = filterMatrix,
                                                            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(
                                                            if (selected) primaryIndigo
                                                            else scheme.surfaceContainerHigh
                                                        )
                                                        .padding(vertical = 4.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = filter.label,
                                                        color = if (selected) scheme.onPrimary else barFg,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }

                                        // Extra quick tool tiles after Invert: Doodle & Compress
                                        item(key = "extra_doodle") {
                                            ExtraToolStripTile(
                                                icon = Icons.Filled.Brush,
                                                label = "Doodle",
                                                fgColor = barFg,
                                                onClick = { mode = EditorMode.DOODLE }
                                            )
                                        }
                                        item(key = "extra_compress") {
                                            ExtraToolStripTile(
                                                icon = Icons.Filled.Compress,
                                                label = "Quality",
                                                fgColor = barFg,
                                                onClick = { mode = EditorMode.COMPRESS }
                                            )
                                        }
                                    }

                                    // Bottom Bar: Left | Right | Adjust | DONE
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        EditorToolbarAction(
                                            icon = Icons.AutoMirrored.Filled.RotateLeft,
                                            label = "Left",
                                            tint = barFg,
                                            onClick = { updateEdit { it.copy(rotationDegrees = (it.rotationDegrees + 270) % 360) } }
                                        )
                                        EditorToolbarAction(
                                            icon = Icons.AutoMirrored.Filled.RotateRight,
                                            label = "Right",
                                            tint = barFg,
                                            onClick = { updateEdit { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) } }
                                        )
                                        EditorToolbarAction(
                                            icon = Icons.Filled.Tune,
                                            label = "Adjust",
                                            tint = barFg,
                                            onClick = {
                                                adjustSnapshot = currentImage.editConfig
                                                mode = EditorMode.ADJUST
                                            },
                                            modifier = Modifier.testTag("editor_tab_adjust")
                                        )
                                        Button(
                                            onClick = onBack,
                                            shape = RoundedCornerShape(24.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = primaryIndigo),
                                            contentPadding = PaddingValues(horizontal = 26.dp, vertical = 12.dp),
                                            modifier = Modifier.testTag("editor_done_button")
                                        ) {
                                            Text("DONE", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            EditorMode.CROP -> {
                                // Bottom Bar: Left | Right | Auto Crop | No Crop | NEXT (exact video 0:08–0:13)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    EditorToolbarAction(
                                        icon = Icons.AutoMirrored.Filled.RotateLeft,
                                        label = "Left",
                                        tint = barFg,
                                        onClick = { updateEdit { it.copy(rotationDegrees = (it.rotationDegrees + 270) % 360) } }
                                    )
                                    EditorToolbarAction(
                                        icon = Icons.AutoMirrored.Filled.RotateRight,
                                        label = "Right",
                                        tint = barFg,
                                        onClick = { updateEdit { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) } }
                                    )
                                    EditorToolbarAction(
                                        icon = Icons.Filled.DocumentScanner,
                                        label = if (isAutoDetecting) "Scanning" else "Auto Crop",
                                        tint = if (autoCropActive) CropAutoActiveAmber else barFg,
                                        onClick = {
                                            if (isAutoDetecting) return@EditorToolbarAction
                                            val targetId = currentImage.id
                                            val targetPath = currentImage.sourcePath
                                            isAutoDetecting = true
                                            scope.launch {
                                                val detection = withContext(Dispatchers.Default) {
                                                    container.imageEngine.autoDetectPageResult(targetPath)
                                                }
                                                val cornersToApply = if (detection.isDetected) detection.corners else FullPageCorners
                                                if (currentImage.id == targetId) {
                                                    draftCorners = cornersToApply
                                                    autoCropActive = detection.isDetected
                                                }
                                                workspaceViewModel.updateImageEdit(
                                                    targetId,
                                                    (images.firstOrNull { it.id == targetId }?.editConfig ?: currentImage.editConfig).copy(
                                                        perspectiveCorners = cornersToApply,
                                                        cropRect = NormalizedRect()
                                                    )
                                                )
                                                if (!detection.isDetected) {
                                                    android.widget.Toast.makeText(
                                                        editorContext,
                                                        "No clear page border found — drag corners manually",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                                isAutoDetecting = false
                                            }
                                        },
                                        modifier = Modifier.testTag("editor_auto_crop_button")
                                    )
                                    EditorToolbarAction(
                                        icon = Icons.Filled.CropFree,
                                        label = "No Crop",
                                        tint = barFg,
                                        onClick = {
                                            autoCropActive = false
                                            draftCorners = FullPageCorners
                                            updateEdit {
                                                it.copy(
                                                    perspectiveCorners = null,
                                                    cropRect = NormalizedRect()
                                                )
                                            }
                                        },
                                        modifier = Modifier.testTag("editor_full_page_button")
                                    )
                                    Button(
                                        onClick = { mode = EditorMode.FILTER },
                                        shape = RoundedCornerShape(24.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryIndigo),
                                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
                                    ) {
                                        Text("NEXT", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            EditorMode.ADJUST -> {
                                // Inline Adjust Mode (exact match to video 0:22–0:26):
                                // Single slider with numeric readout + Contrast | Brightness | Details + X | Adjust | ✓
                                val cfg = currentImage.editConfig
                                val sliderValue: Float
                                val sliderRange: ClosedFloatingPointRange<Float>
                                val displayNumber: Int

                                when (activeAdjustChannel) {
                                    AdjustChannel.CONTRAST -> {
                                        sliderValue = ((cfg.contrast - 1f) * 100f).coerceIn(-40f, 80f)
                                        sliderRange = -40f..80f
                                        displayNumber = sliderValue.roundToInt()
                                    }
                                    AdjustChannel.BRIGHTNESS -> {
                                        sliderValue = (cfg.brightness * 100f).coerceIn(-40f, 40f)
                                        sliderRange = -40f..40f
                                        displayNumber = sliderValue.roundToInt()
                                    }
                                    AdjustChannel.DETAILS -> {
                                        sliderValue = (cfg.details * 100f).coerceIn(0f, 100f)
                                        sliderRange = 0f..100f
                                        displayNumber = sliderValue.roundToInt()
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Slider(
                                            value = sliderValue,
                                            onValueChange = { v ->
                                                when (activeAdjustChannel) {
                                                    AdjustChannel.CONTRAST -> updateEdit {
                                                        it.copy(contrast = (1f + v / 100f).coerceIn(0.6f, 1.8f))
                                                    }
                                                    AdjustChannel.BRIGHTNESS -> updateEdit {
                                                        it.copy(brightness = (v / 100f).coerceIn(-0.4f, 0.4f))
                                                    }
                                                    AdjustChannel.DETAILS -> updateEdit {
                                                        it.copy(details = (v / 100f).coerceIn(0f, 1f))
                                                    }
                                                }
                                            },
                                            valueRange = sliderRange,
                                            colors = SliderDefaults.colors(
                                                thumbColor = primaryIndigo,
                                                activeTrackColor = primaryIndigo
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "$displayNumber",
                                            color = barFg,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.width(34.dp),
                                            textAlign = TextAlign.End
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AdjustChannel.entries.forEach { channel ->
                                            val active = activeAdjustChannel == channel
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { activeAdjustChannel = channel }
                                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = if (active) primaryIndigo else scheme.surfaceVariant,
                                                    modifier = Modifier.size(40.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = channel.icon,
                                                            contentDescription = channel.label,
                                                            tint = if (active) scheme.onPrimary else barFg,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = channel.label,
                                                    color = if (active) barFg else barMuted,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = {
                                                adjustSnapshot?.let { prev ->
                                                    workspaceViewModel.updateImageEdit(currentImage.id, prev)
                                                }
                                                adjustSnapshot = null
                                                mode = EditorMode.FILTER
                                            }
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "Cancel adjust", tint = barFg)
                                        }
                                        TextButton(
                                            onClick = {
                                                workspaceViewModel.applyFilterToAll(
                                                    filter = currentImage.editConfig.filter,
                                                    brightness = currentImage.editConfig.brightness,
                                                    contrast = currentImage.editConfig.contrast,
                                                    saturation = currentImage.editConfig.saturation,
                                                    details = currentImage.editConfig.details
                                                )
                                            }
                                        ) {
                                            Text("Adjust • Apply All", color = barFg, fontWeight = FontWeight.SemiBold)
                                        }
                                        IconButton(
                                            onClick = {
                                                adjustSnapshot = null
                                                mode = EditorMode.FILTER
                                            }
                                        ) {
                                            Icon(Icons.Filled.Check, contentDescription = "Confirm adjust", tint = primaryIndigo)
                                        }
                                    }
                                }
                            }

                            EditorMode.DOODLE -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        EditorDoodleColors.forEach { argb ->
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(argb))
                                                    .border(
                                                        width = if (selectedColor == argb) 3.dp else 1.dp,
                                                        color = if (selectedColor == argb) barFg else barMuted.copy(alpha = 0.4f),
                                                        shape = CircleShape
                                                    )
                                                    .clickable { selectedColor = argb }
                                            )
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        TextButton(onClick = { updateEdit { it.copy(doodles = emptyList()) } }) {
                                            Text("Clear", color = primaryIndigo)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Highlighter", color = barFg, style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = isHighlighter, onCheckedChange = { isHighlighter = it })
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Slider(
                                            value = strokeWidthNorm,
                                            onValueChange = { strokeWidthNorm = it },
                                            valueRange = 0.005f..0.035f,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Button(
                                            onClick = { mode = EditorMode.FILTER },
                                            shape = RoundedCornerShape(20.dp)
                                        ) {
                                            Text("Done")
                                        }
                                    }
                                }
                            }

                            EditorMode.COMPRESS -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Page Quality", color = barFg, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("~${StorageHelper.formatFileSize(estimatedPageBytes)}", color = primaryIndigo, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    }
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilterChip(
                                            selected = currentImage.editConfig.compressionTierOverride == null,
                                            onClick = { updateEdit { it.copy(compressionTierOverride = null) } },
                                            label = { Text("Default") }
                                        )
                                        CompressionTier.entries.forEach { tier ->
                                            FilterChip(
                                                selected = currentImage.editConfig.compressionTierOverride == tier,
                                                onClick = { updateEdit { it.copy(compressionTierOverride = tier) } },
                                                label = { Text("${tier.label} (${tier.jpegQuality}%)") }
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = {
                                                workspaceViewModel.applyCompressionToAll(
                                                    tier = currentImage.editConfig.compressionTierOverride,
                                                    scalePercent = currentImage.editConfig.scalePercent,
                                                    targetDpi = currentImage.editConfig.targetDpi
                                                )
                                            }
                                        ) {
                                            Text("Apply to All Pages")
                                        }
                                        Button(
                                            onClick = { mode = EditorMode.FILTER },
                                            shape = RoundedCornerShape(20.dp)
                                        ) {
                                            Text("Done")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var editedName by remember(currentImage.id) { mutableStateOf(currentImage.displayName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Page") },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    label = { Text("Page name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = editedName.isNotBlank(),
                    onClick = {
                        workspaceViewModel.renameImage(currentImage.id, editedName)
                        showRenameDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ExtraToolStripTile(
    icon: ImageVector,
    label: String,
    fgColor: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(66.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, fgColor.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = fgColor, modifier = Modifier.size(26.dp))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = fgColor,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EditorToolbarAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

private fun cornersFromCropRect(rect: NormalizedRect): List<NormalizedPoint> = listOf(
    NormalizedPoint(rect.left, rect.top),
    NormalizedPoint(rect.right, rect.top),
    NormalizedPoint(rect.right, rect.bottom),
    NormalizedPoint(rect.left, rect.bottom)
)
