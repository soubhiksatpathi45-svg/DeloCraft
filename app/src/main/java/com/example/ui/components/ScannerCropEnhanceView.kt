package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloMotionProfile
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.AppContainer
import com.example.domain.model.NormalizedPoint
import com.example.engine.DocumentEdgeDetector
import com.example.engine.ScannerFilterEngine
import com.example.engine.ScannerFilterParams
import com.example.engine.ScannerFilterPreset
import com.example.ui.theme.LocalDeloPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

private enum class ScannerReviewStage {
    CROP,
    ENHANCE
}

/**
 * Dedicated two-stage post-capture Scanner Studio:
 *  1. **Crop & Perspective**: Interactive 6-dot edge crop with auto-detection, full-page reset,
 *     and 90° rotation.
 *  2. **Enhance & Filters**: Perspective-corrected page with real integral-image shadow-free
 *     B&W filters, Magic Color, Grayscale, live thumbnail strip, fine-tune sliders
 *     (Threshold / Brightness / Contrast), and press-and-hold Before/After compare.
 */
@Composable
fun ScannerCropEnhanceView(
    imagePath: String,
    initialFilterPreset: ScannerFilterPreset,
    container: AppContainer,
    pageIndicatorLabel: String? = null,
    showAddMoreAction: Boolean = false,
    onRetake: () -> Unit,
    onConfirmed: (finalPath: String, addAnotherPage: Boolean, selectedPreset: ScannerFilterPreset) -> Unit
) {
    val scope = rememberCoroutineScope()
    val stageAbyss = LocalDeloPalette.current.stageAbyss

    var stage by remember(imagePath) { mutableStateOf(ScannerReviewStage.CROP) }
    var rawSourceBitmap by remember(imagePath) { mutableStateOf<Bitmap?>(null) }
    var warpedBitmap by remember(imagePath) { mutableStateOf<Bitmap?>(null) }
    var filteredPreview by remember(imagePath) { mutableStateOf<Bitmap?>(null) }
    var stripThumbs by remember(imagePath) { mutableStateOf<Map<ScannerFilterPreset, Bitmap>>(emptyMap()) }

    var isDetecting by remember(imagePath) { mutableStateOf(true) }
    var isProcessing by remember(imagePath) { mutableStateOf(false) }
    var corners by remember(imagePath) {
        mutableStateOf(DocumentEdgeDetector.fullFrameCorners())
    }
    var cropRotationDegrees by remember(imagePath) { mutableIntStateOf(0) }
    var postWarpRotationDegrees by remember(imagePath) { mutableIntStateOf(0) }

    var selectedPreset by remember(imagePath) { mutableStateOf(initialFilterPreset) }
    var thresholdBias by remember(imagePath) { mutableFloatStateOf(0f) }
    var brightness by remember(imagePath) { mutableFloatStateOf(0f) }
    var contrast by remember(imagePath) { mutableFloatStateOf(1f) }
    var showAdjustSliders by remember(imagePath) { mutableStateOf(false) }
    var isComparingOriginal by remember(imagePath) { mutableStateOf(false) }
    var upscale2x by remember(imagePath) { mutableStateOf(false) }

    // Safe cleanup of all bitmaps on exit or image change
    DisposableEffect(imagePath) {
        onDispose {
            rawSourceBitmap?.takeIf { !it.isRecycled }?.recycle()
            rawSourceBitmap = null
            warpedBitmap?.takeIf { !it.isRecycled }?.recycle()
            warpedBitmap = null
            filteredPreview?.takeIf { !it.isRecycled }?.recycle()
            filteredPreview = null
            stripThumbs.values.forEach { if (!it.isRecycled) it.recycle() }
            stripThumbs = emptyMap()
        }
    }

    // Load preview bitmap and run automatic document edge detection
    LaunchedEffect(imagePath) {
        isDetecting = true
        val loaded = withContext(Dispatchers.IO) {
            val previewCap = if (container.performanceProfile.isBudgetTier) 1080 else 1400
            val bmp = container.imageEngine.decodeSampledBitmap(imagePath, previewCap)
            val detection = if (bmp != null) {
                DocumentEdgeDetector.detectFromBitmap(bmp)
            } else null
            bmp to (detection?.corners ?: DocumentEdgeDetector.fullFrameCorners())
        }
        val old = rawSourceBitmap
        rawSourceBitmap = loaded.first
        if (old != null && old !== loaded.first && !old.isRecycled) old.recycle()
        corners = loaded.second
        cropRotationDegrees = 0
        postWarpRotationDegrees = 0
        isDetecting = false
    }

    // Regenerate live enhanced preview whenever preset, sliders, or 2x HD upscale change
    LaunchedEffect(stage, warpedBitmap, selectedPreset, thresholdBias, brightness, contrast, upscale2x) {
        if (stage != ScannerReviewStage.ENHANCE) return@LaunchedEffect
        val base = warpedBitmap?.takeIf { !it.isRecycled } ?: return@LaunchedEffect
        val params = ScannerFilterParams(
            preset = selectedPreset,
            thresholdBias = thresholdBias,
            brightness = brightness,
            contrast = contrast,
            upscale2x = upscale2x
        )
        val rendered = withContext(Dispatchers.Default) {
            if (base.isRecycled) null else ScannerFilterEngine.applyPreset(base, params)
        }
        if (rendered != null) {
            val prev = filteredPreview
            filteredPreview = rendered
            if (prev != null && prev !== rendered && prev !== base && !prev.isRecycled) {
                prev.recycle()
            }
        }
    }

    fun rotateCropPreview90() {
        val current = rawSourceBitmap?.takeIf { !it.isRecycled } ?: return
        isDetecting = true
        scope.launch {
            val (rotated, newCorners) = withContext(Dispatchers.Default) {
                val matrix = Matrix().apply { postRotate(90f) }
                val r = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
                val rotCorners = DocumentEdgeDetector.orderCornersClockwise(
                    DocumentEdgeDetector.rotateNormalizedQuad(corners, 90)
                )
                r to rotCorners
            }
            rawSourceBitmap = rotated
            if (rotated !== current && !current.isRecycled) current.recycle()
            corners = newCorners
            cropRotationDegrees = (cropRotationDegrees + 90) % 360
            isDetecting = false
        }
    }

    fun rotateWarped90() {
        val current = warpedBitmap?.takeIf { !it.isRecycled } ?: return
        isProcessing = true
        scope.launch {
            val (rotated, thumbs) = withContext(Dispatchers.Default) {
                val matrix = Matrix().apply { postRotate(90f) }
                val r = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
                val t = ScannerFilterEngine.generateStripThumbnails(r, maxThumbEdge = 112)
                r to t
            }
            val oldThumbs = stripThumbs
            stripThumbs = thumbs
            oldThumbs.values.forEach { if (!it.isRecycled) it.recycle() }
            warpedBitmap = rotated
            if (rotated !== current && !current.isRecycled) current.recycle()
            postWarpRotationDegrees = (postWarpRotationDegrees + 90) % 360
            isProcessing = false
        }
    }

    fun advanceToEnhance() {
        val src = rawSourceBitmap?.takeIf { !it.isRecycled } ?: return
        if (isProcessing) return
        isProcessing = true
        val chosenCorners = corners
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                val warped = container.imageEngine.warpPerspective(src, chosenCorners)
                val thumbs = ScannerFilterEngine.generateStripThumbnails(warped, maxThumbEdge = 112)
                warped to thumbs
            }
            val prevWarped = warpedBitmap
            warpedBitmap = result.first
            if (prevWarped != null && prevWarped !== result.first && prevWarped !== src && !prevWarped.isRecycled) {
                prevWarped.recycle()
            }
            val oldThumbs = stripThumbs
            stripThumbs = result.second
            oldThumbs.values.forEach { if (!it.isRecycled) it.recycle() }
            postWarpRotationDegrees = 0
            stage = ScannerReviewStage.ENHANCE
            isProcessing = false
        }
    }

    fun commitFinalScan(addAnother: Boolean) {
        if (isProcessing) return
        isProcessing = true
        val chosenCorners = corners
        val chosenCropRot = cropRotationDegrees
        val chosenPostRot = postWarpRotationDegrees
        val params = ScannerFilterParams(
            preset = selectedPreset,
            thresholdBias = thresholdBias,
            brightness = brightness,
            contrast = contrast,
            upscale2x = upscale2x
        )
        scope.launch {
            val outFile = File(container.storageHelper.tempDir, "scan_final_${UUID.randomUUID()}.jpg")
            val maxEdge = container.performanceProfile.maxExportLongEdgeCapPx.coerceAtMost(
                if (params.upscale2x) 2600 else 2400
            )
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val decoded = container.imageEngine.decodeSampledBitmap(imagePath, maxEdge)
                        ?: return@runCatching false
                    var rotated: Bitmap = decoded
                    var warped: Bitmap? = null
                    var postRotated: Bitmap? = null
                    var enhanced: Bitmap? = null
                    try {
                        if (chosenCropRot != 0) {
                            val m = Matrix().apply { postRotate(chosenCropRot.toFloat()) }
                            rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                        }
                        warped = container.imageEngine.warpPerspective(rotated, chosenCorners)
                        val baseForFilter = if (chosenPostRot != 0) {
                            val m = Matrix().apply { postRotate(chosenPostRot.toFloat()) }
                            postRotated = Bitmap.createBitmap(warped, 0, 0, warped.width, warped.height, m, true)
                            postRotated
                        } else {
                            warped
                        }
                        enhanced = ScannerFilterEngine.applyPreset(baseForFilter, params)
                        FileOutputStream(outFile).use { stream ->
                            enhanced.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                        }
                        outFile.exists() && outFile.length() > 0L
                    } finally {
                        if (enhanced != null && enhanced !== postRotated && enhanced !== warped && !enhanced.isRecycled) enhanced.recycle()
                        if (postRotated != null && postRotated !== warped && !postRotated.isRecycled) postRotated.recycle()
                        if (warped != null && warped !== rotated && !warped.isRecycled) warped.recycle()
                        if (rotated !== decoded && !rotated.isRecycled) rotated.recycle()
                        if (!decoded.isRecycled) decoded.recycle()
                    }
                }.getOrDefault(false)
            }
            val finalPath = if (ok) {
                container.appScope.launch { runCatching { File(imagePath).delete() } }
                outFile.absolutePath
            } else {
                outFile.delete()
                imagePath
            }
            isProcessing = false
            onConfirmed(finalPath, addAnother, selectedPreset)
        }
    }

    BackHandler {
        if (stage == ScannerReviewStage.ENHANCE) {
            stage = ScannerReviewStage.CROP
        } else {
            onRetake()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(stageAbyss)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top studio header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = {
                    if (stage == ScannerReviewStage.ENHANCE) stage = ScannerReviewStage.CROP else onRetake()
                }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (stage == ScannerReviewStage.ENHANCE) "Back to crop" else "Retake photo",
                        tint = Color.White
                    )
                }
                Column {
                    Text(
                        text = buildString {
                            append(if (stage == ScannerReviewStage.CROP) "Adjust Edges" else "Enhance Scan")
                            if (!pageIndicatorLabel.isNullOrBlank()) {
                                append(" · ")
                                append(pageIndicatorLabel)
                            }
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            stage == ScannerReviewStage.CROP && isDetecting -> "Detecting page edges…"
                            stage == ScannerReviewStage.CROP -> "Drag corners or edges to align"
                            isComparingOriginal -> "Showing original unedited page"
                            else -> "Hold preview to compare original"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB1BCD1)
                    )
                }
            }

            if (stage == ScannerReviewStage.CROP) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        enabled = !isDetecting && !isProcessing,
                        onClick = {
                            val bmp = rawSourceBitmap?.takeIf { !it.isRecycled } ?: return@IconButton
                            isDetecting = true
                            scope.launch {
                                try {
                                    corners = withContext(Dispatchers.Default) {
                                        DocumentEdgeDetector.detectFromBitmap(bmp).corners
                                    }
                                } finally {
                                    isDetecting = false
                                }
                            }
                        },
                        modifier = Modifier.testTag("scanner_auto_detect_button")
                    ) {
                        Icon(Icons.Filled.CropFree, contentDescription = "Auto-detect edges", tint = MaterialTheme.colorScheme.tertiary)
                    }
                    IconButton(
                        enabled = !isDetecting && !isProcessing,
                        onClick = {
                            corners = listOf(
                                NormalizedPoint(0f, 0f),
                                NormalizedPoint(1f, 0f),
                                NormalizedPoint(1f, 1f),
                                NormalizedPoint(0f, 1f)
                            )
                        },
                        modifier = Modifier.testTag("scanner_full_page_button")
                    ) {
                        Icon(Icons.Filled.Fullscreen, contentDescription = "Select full image", tint = Color.White)
                    }
                    IconButton(
                        enabled = !isDetecting && !isProcessing,
                        onClick = { rotateCropPreview90() },
                        modifier = Modifier.testTag("scanner_rotate_crop_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90 degrees", tint = Color.White)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        enabled = !isProcessing,
                        onClick = { stage = ScannerReviewStage.CROP },
                        modifier = Modifier.testTag("scanner_recrop_button")
                    ) {
                        Icon(Icons.Filled.Crop, contentDescription = "Re-crop edges", tint = Color.White)
                    }
                    IconButton(
                        enabled = !isProcessing,
                        onClick = { rotateWarped90() },
                        modifier = Modifier.testTag("scanner_rotate_enhance_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90 degrees", tint = Color.White)
                    }
                    IconButton(
                        onClick = { showAdjustSliders = !showAdjustSliders },
                        modifier = Modifier.testTag("scanner_tune_button")
                    ) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = "Adjust filter settings",
                            tint = if (showAdjustSliders) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                }
            }
        }

        // Main preview canvas with animated transition between Crop and Enhance stages
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val motion = LocalDeloMotionProfile.current
            AnimatedContent(
                targetState = stage,
                transitionSpec = {
                    DeloMotion.stageSwitchSpec(
                        forward = targetState == ScannerReviewStage.ENHANCE,
                        profile = motion
                    )
                },
                label = "scanner_review_stage"
            ) { currentStage ->
                when (currentStage) {
                    ScannerReviewStage.CROP -> {
                        val bmp = rawSourceBitmap
                        val img = remember(bmp) { bmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
                        if (bmp != null && img != null && !bmp.isRecycled) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Image(
                                    bitmap = img,
                                    contentDescription = "Captured document for cropping",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                                SixDotPageCropOverlay(
                                    corners = corners,
                                    imageWidth = bmp.width,
                                    imageHeight = bmp.height,
                                    modifier = Modifier.fillMaxSize(),
                                    onCornersChanged = { corners = it }
                                )
                            }
                        } else {
                            DeloFolioLoader(size = 56.dp, label = "Loading scan…")
                        }
                    }

                    ScannerReviewStage.ENHANCE -> {
                        val activeBmp = if (isComparingOriginal) warpedBitmap else (filteredPreview ?: warpedBitmap)
                        val img = remember(activeBmp) {
                            activeBmp?.takeIf { !it.isRecycled }?.asImageBitmap()
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            isComparingOriginal = true
                                            tryAwaitRelease()
                                            isComparingOriginal = false
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (img != null) {
                                Image(
                                    bitmap = img,
                                    contentDescription = "Enhanced document preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                            Surface(
                                color = if (upscale2x) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.62f),
                                shape = RoundedCornerShape(18.dp),
                                onClick = { upscale2x = !upscale2x },
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .testTag("scanner_upscale_2x_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (upscale2x) "2× HD On" else "2× HD",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (upscale2x) MaterialTheme.colorScheme.onPrimary else Color.White
                                    )
                                }
                            }
                            if (selectedPreset != ScannerFilterPreset.ORIGINAL) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.62f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Compare,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (isComparingOriginal) "Original" else selectedPreset.shortLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isProcessing) {
                Surface(
                    color = Color.Black.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    DeloFolioLoader(
                        size = 54.dp,
                        label = if (stage == ScannerReviewStage.CROP) "Straightening page…" else "Saving scan…",
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp)
                    )
                }
            }
        }

        // Bottom controls
        Surface(
            color = Color(0xFF10141C),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (stage == ScannerReviewStage.ENHANCE) {
                    // Collapsible Fine-Tune sliders
                    val motion = LocalDeloMotionProfile.current
                    AnimatedVisibility(
                        visible = showAdjustSliders,
                        enter = DeloMotion.revealExpand(motion),
                        exit = DeloMotion.revealCollapse(motion)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Fine-Tune", style = MaterialTheme.typography.labelLarge, color = Color.White)
                                TextButton(onClick = {
                                    thresholdBias = 0f
                                    brightness = 0f
                                    contrast = 1f
                                }) {
                                    Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Reset")
                                }
                            }
                            if (selectedPreset.supportsThreshold) {
                                CompactScannerSlider(
                                    label = "Ink Density",
                                    valueLabel = "${((thresholdBias + 0.25f) * 200f).roundToInt()}%",
                                    value = thresholdBias,
                                    valueRange = -0.25f..0.25f,
                                    onValueChange = { thresholdBias = it }
                                )
                            }
                            CompactScannerSlider(
                                label = "Brightness",
                                valueLabel = "${(brightness * 100f).roundToInt()}",
                                value = brightness,
                                valueRange = -0.35f..0.35f,
                                onValueChange = { brightness = it }
                            )
                            CompactScannerSlider(
                                label = "Contrast",
                                valueLabel = "${(contrast * 100f).roundToInt()}%",
                                value = contrast,
                                valueRange = 0.6f..1.8f,
                                onValueChange = { contrast = it }
                            )
                        }
                    }

                    // Live Filter Thumbnail Carousel
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ScannerFilterPreset.entries.forEach { preset ->
                            val isSelected = selectedPreset == preset
                            val thumb = stripThumbs[preset]
                            val thumbImg = remember(thumb) {
                                thumb?.takeIf { !it.isRecycled }?.asImageBitmap()
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .width(66.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedPreset = preset
                                        thresholdBias = 0f
                                    }
                                    .padding(vertical = 2.dp)
                                    .testTag("scanner_filter_${preset.name.lowercase()}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 58.dp, height = 70.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            width = if (isSelected) 2.2.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .background(Color.White.copy(alpha = 0.08f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (thumbImg != null) {
                                        Image(
                                            bitmap = thumbImg,
                                            contentDescription = preset.label,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Text(
                                    text = preset.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFFD0D7E5),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Primary Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (showAddMoreAction) {
                            OutlinedButton(
                                enabled = !isProcessing,
                                onClick = { commitFinalScan(addAnother = true) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("scanner_add_page_button")
                            ) {
                                Icon(Icons.Filled.AddAPhoto, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Page", color = Color.White)
                            }
                        } else {
                            OutlinedButton(
                                enabled = !isProcessing,
                                onClick = onRetake,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Retake", color = Color.White)
                            }
                        }
                        Button(
                            enabled = !isProcessing,
                            onClick = { commitFinalScan(addAnother = false) },
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("scanner_save_scan_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Scan")
                        }
                    }
                } else {
                    // CROP stage action row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRetake,
                            enabled = !isProcessing,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("Retake", color = Color.White)
                        }
                        Button(
                            enabled = !isProcessing && rawSourceBitmap != null,
                            onClick = { advanceToEnhance() },
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("scanner_confirm_crop_button")
                        ) {
                            Text("Enhance")
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactScannerSlider(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFD0D7E5))
            Text(valueLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        )
    }
}
