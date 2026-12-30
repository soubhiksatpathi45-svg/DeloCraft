package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Size as AndroidSize
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.AppContainer
import com.example.R
import com.example.domain.model.NormalizedPoint
import com.example.engine.DocumentEdgeDetector
import com.example.engine.QuadStabilityTracker
import com.example.engine.ScannerFilterEngine
import com.example.engine.ScannerFilterParams
import com.example.engine.ScannerFilterPreset
import com.example.ui.components.LiveDocumentEdgeOverlay
import com.example.ui.components.ScannerCropEnhanceView
import com.example.ui.components.ScannerRuleOfThirdsGrid
import com.example.ui.components.ScannerShutterButton
import com.example.ui.components.TapFocusRing
import com.example.ui.theme.DeloSuccess
import com.example.ui.viewmodel.SharedWorkspaceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class ScanCaptureMode(val label: String) {
    SINGLE("Single"),
    BATCH("Batch"),
    ID_CARD("ID Card")
}

enum class FlashOption(val label: String) {
    AUTO("Auto"),
    ON("On"),
    OFF("Off"),
    TORCH("Torch")
}

/**
 * Dedicated full-screen Camera Document Scanner featuring:
 * - Real-time CameraX Y-plane edge detection with animated quadrilateral overlay
 * - Auto-capture triggered automatically when document edges lock steady
 * - Tap-to-focus & metering reticle
 * - Interactive 6-dot perspective correction + adaptive B&W / Magic Color enhancement studio
 * - Zero-permission Gallery import (`PickVisualMedia`), Batch multi-page scanning, and ID Card mode
 */
@Composable
fun CameraScannerScreen(
    container: AppContainer,
    appendMode: Boolean,
    workspaceViewModel: SharedWorkspaceViewModel,
    onBack: () -> Unit,
    onFinishedScanning: () -> Unit,
    startInIdCardMode: Boolean = false,
    onOpenCameraTranslate: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var captureMode by remember(startInIdCardMode) {
        mutableStateOf(if (startInIdCardMode) ScanCaptureMode.ID_CARD else ScanCaptureMode.SINGLE)
    }
    var flashOption by remember { mutableStateOf(FlashOption.AUTO) }
    var showGrid by remember { mutableStateOf(true) }
    var autoCapture by remember { mutableStateOf(true) }
    var defaultFilterPreset by remember { mutableStateOf(ScannerFilterPreset.ADAPTIVE_BW) }

    val batchPaths = remember { mutableStateListOf<String>() }
    var batchReviewIndex by remember { mutableIntStateOf(-1) }
    var latestBatchThumb by remember { mutableStateOf<Bitmap?>(null) }

    var idCardFrontPath by remember { mutableStateOf<String?>(null) }
    var pendingCropPath by remember { mutableStateOf<String?>(null) }
    var captureErrorMessage by remember { mutableStateOf<String?>(null) }
    var showDiscardBatchDialog by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var isExportingBatch by remember { mutableStateOf(false) }

    // Live edge-detection tracking state
    var liveCorners by remember { mutableStateOf<List<NormalizedPoint>?>(null) }
    var liveImageAspect by remember { mutableFloatStateOf(0.75f) }
    var stabilityProgress by remember { mutableFloatStateOf(0f) }
    var isDocumentLocked by remember { mutableStateOf(false) }
    var autoCaptureCooldown by remember { mutableStateOf(false) }

    // Tap-to-focus state
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusEventId by remember { mutableIntStateOf(0) }

    // Shutter flash feedback
    val shutterFlashAlpha = remember { Animatable(0f) }

    // Zero-permission Photo Picker for importing & scanning existing photos
    val galleryImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val temp = File(container.storageHelper.tempDir, "import_scan_${UUID.randomUUID()}.jpg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(temp).use { output -> input.copyTo(output) }
                    }
                    if (temp.exists() && temp.length() > 0L) temp.absolutePath else null
                }.getOrNull()
            }
            if (copied != null) {
                val old = pendingCropPath
                pendingCropPath = copied
                if (old != null) container.appScope.launch { runCatching { File(old).delete() } }
            } else {
                captureErrorMessage = "Could not load selected image."
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Update latest batch preview thumbnail whenever a page is added or removed
    LaunchedEffect(batchPaths.size) {
        val lastPath = batchPaths.lastOrNull()
        val thumb = if (lastPath != null) {
            withContext(Dispatchers.IO) {
                container.imageEngine.decodeSampledBitmap(lastPath, 160, preferRgb565 = true)
            }
        } else null
        val prev = latestBatchThumb
        latestBatchThumb = thumb
        if (prev != null && prev !== thumb && !prev.isRecycled) prev.recycle()
    }

    DisposableEffect(Unit) {
        onDispose {
            latestBatchThumb?.takeIf { !it.isRecycled }?.recycle()
            latestBatchThumb = null
        }
    }

    // If user is reviewing a captured single scan or imported photo, show the 2-stage Studio
    val activeCropPath = pendingCropPath
    if (activeCropPath != null) {
        ScannerCropEnhanceView(
            imagePath = activeCropPath,
            initialFilterPreset = defaultFilterPreset,
            container = container,
            pageIndicatorLabel = if (batchPaths.isNotEmpty()) "Page ${batchPaths.size + 1}" else null,
            showAddMoreAction = true,
            onRetake = {
                container.appScope.launch { runCatching { File(activeCropPath).delete() } }
                pendingCropPath = null
                autoCaptureCooldown = false
            },
            onConfirmed = { finalPath, addAnotherPage, chosenPreset ->
                defaultFilterPreset = chosenPreset
                pendingCropPath = null
                if (addAnotherPage) {
                    batchPaths.add(finalPath)
                    captureMode = ScanCaptureMode.BATCH
                    autoCaptureCooldown = true
                } else {
                    val allPages = batchPaths.toList() + finalPath
                    batchPaths.clear()
                    workspaceViewModel.addFilePaths(
                        allPages,
                        replaceExisting = !appendMode && workspaceViewModel.images.value.isEmpty()
                    )
                    onFinishedScanning()
                }
            }
        )
        return
    }

    // If user tapped the batch thumbnail to review/enhance an existing batch page
    if (batchReviewIndex in batchPaths.indices) {
        val idx = batchReviewIndex
        val path = batchPaths[idx]
        ScannerCropEnhanceView(
            imagePath = path,
            initialFilterPreset = defaultFilterPreset,
            container = container,
            pageIndicatorLabel = "Page ${idx + 1}/${batchPaths.size}",
            showAddMoreAction = false,
            onRetake = {
                batchReviewIndex = -1
            },
            onConfirmed = { finalPath, _, chosenPreset ->
                defaultFilterPreset = chosenPreset
                if (idx in batchPaths.indices) {
                    batchPaths[idx] = finalPath
                }
                batchReviewIndex = -1
            }
        )
        return
    }

    // Camera permission denied state (still offers Gallery import!)
    if (!hasCameraPermission) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(84.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.DocumentScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(42.dp)
                        )
                    }
                }
                Text(
                    text = "Document Scanner",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(id = R.string.camera_permission_rationale),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("scanner_allow_camera_button")
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Allow Camera")
                }
                OutlinedButton(
                    onClick = {
                        galleryImportLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("scanner_import_gallery_fallback")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan Photo from Gallery")
                }
                TextButton(onClick = onBack) { Text("Back") }
            }
        }
        return
    }

    fun handleScannerBack() {
        when {
            batchPaths.isNotEmpty() -> showDiscardBatchDialog = true
            else -> {
                val path = idCardFrontPath
                idCardFrontPath = null
                if (path != null) container.appScope.launch { runCatching { File(path).delete() } }
                onBack()
            }
        }
    }

    BackHandler { handleScannerBack() }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val tracker = remember { QuadStabilityTracker(framesToLock = 8) }
    val isDisposed = remember { AtomicBoolean(false) }

    // Bind CameraX Preview + ImageCapture + real-time ImageAnalysis
    DisposableEffect(lifecycleOwner, hasCameraPermission) {
        isDisposed.set(false)
        tracker.reset()
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val listener = Runnable {
            if (isDisposed.get()) return@Runnable
            runCatching {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()

                val isBudget = container.performanceProfile.isBudgetTier
                val analysisTarget = if (isBudget) AndroidSize(480, 360) else AndroidSize(640, 480)
                val analysisResSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            analysisTarget,
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(analysisResSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()

                val frameStrideDivisor = if (isBudget) 3 else 2
                var frameSkip = 0
                var reusableYBytes = ByteArray(0)
                analysis.setAnalyzer(analysisExecutor) { imageProxy: ImageProxy ->
                    try {
                        // Throttle analysis cadence so 4GB budget phones stay cool and silky smooth
                        frameSkip = (frameSkip + 1) % frameStrideDivisor
                        if (frameSkip != 0 || isDisposed.get()) return@setAnalyzer

                        val yPlane = imageProxy.planes.getOrNull(0) ?: return@setAnalyzer
                        val buffer = yPlane.buffer
                        val needed = buffer.remaining()
                        if (reusableYBytes.size < needed) {
                            reusableYBytes = ByteArray(needed)
                        }
                        buffer.get(reusableYBytes, 0, needed)

                        val rot = imageProxy.imageInfo.rotationDegrees
                        val rawW = imageProxy.width
                        val rawH = imageProxy.height
                        val detection = DocumentEdgeDetector.detectFromLumaPlane(
                            yBytes = reusableYBytes,
                            width = rawW,
                            height = rawH,
                            rowStride = yPlane.rowStride,
                            pixelStride = yPlane.pixelStride,
                            rotationDegrees = rot,
                            yLength = needed
                        )
                        val tracking = tracker.update(detection)
                        val uprightAspect = if (rot == 90 || rot == 270) {
                            rawH.toFloat() / rawW.toFloat().coerceAtLeast(1f)
                        } else {
                            rawW.toFloat() / rawH.toFloat().coerceAtLeast(1f)
                        }

                        mainHandler.post {
                            if (!isDisposed.get()) {
                                liveImageAspect = uprightAspect
                                liveCorners = tracking.corners
                                stabilityProgress = tracking.stabilityProgress
                                isDocumentLocked = tracking.isLocked
                            }
                        }
                    } finally {
                        imageProxy.close()
                    }
                }

                provider.unbindAll()
                val cam = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture,
                    analysis
                )
                if (!isDisposed.get()) {
                    imageCapture = capture
                    camera = cam
                }
            }.onFailure { err ->
                mainHandler.post {
                    if (!isDisposed.get()) {
                        captureErrorMessage = err.message ?: "Unable to open camera."
                    }
                }
            }
        }
        providerFuture.addListener(listener, mainExecutor)
        onDispose {
            isDisposed.set(true)
            imageCapture = null
            camera = null
            if (providerFuture.isDone && !providerFuture.isCancelled) {
                runCatching { providerFuture.get().unbindAll() }
            }
            analysisExecutor.shutdown()
            runCatching { analysisExecutor.awaitTermination(150, TimeUnit.MILLISECONDS) }
        }
    }

    // Apply Flash / Torch mode
    LaunchedEffect(flashOption, imageCapture, camera) {
        val capture = imageCapture ?: return@LaunchedEffect
        capture.flashMode = when (flashOption) {
            FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashOption.ON -> ImageCapture.FLASH_MODE_ON
            FlashOption.OFF, FlashOption.TORCH -> ImageCapture.FLASH_MODE_OFF
        }
        runCatching {
            camera?.cameraControl?.enableTorch(flashOption == FlashOption.TORCH)
        }
    }

    LaunchedEffect(captureErrorMessage) {
        if (captureErrorMessage != null) {
            delay(2800)
            captureErrorMessage = null
        }
    }

    // Brief cooldown after a batch/auto capture so it doesn't double-shoot the exact same page
    LaunchedEffect(autoCaptureCooldown) {
        if (autoCaptureCooldown) {
            delay(1600)
            tracker.reset()
            autoCaptureCooldown = false
        }
    }

    fun takePhoto() {
        val capture = imageCapture ?: return
        if (isCapturing || isExportingBatch) return
        isCapturing = true
        captureErrorMessage = null
        autoCaptureCooldown = true
        val file = File(container.storageHelper.tempDir, "scan_${UUID.randomUUID()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            shutterFlashAlpha.snapTo(0.85f)
            shutterFlashAlpha.animateTo(0f, tween(240, easing = DeloMotion.SilkEase))
        }
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    when (captureMode) {
                        ScanCaptureMode.SINGLE -> {
                            isCapturing = false
                            val old = pendingCropPath
                            pendingCropPath = file.absolutePath
                            if (old != null) container.appScope.launch { runCatching { File(old).delete() } }
                        }
                        ScanCaptureMode.BATCH -> {
                            isCapturing = false
                            batchPaths.add(file.absolutePath)
                        }
                        ScanCaptureMode.ID_CARD -> {
                            if (idCardFrontPath == null) {
                                isCapturing = false
                                idCardFrontPath = file.absolutePath
                            } else {
                                val front = idCardFrontPath ?: run {
                                    isCapturing = false
                                    return
                                }
                                val mergedFile = File(container.storageHelper.tempDir, "id_${UUID.randomUUID()}.jpg")
                                scope.launch {
                                    try {
                                        val composed = withContext(Dispatchers.IO) {
                                            runCatching {
                                                container.imageEngine.composeIdCardSheet(front, file.absolutePath, mergedFile)
                                                mergedFile.exists() && mergedFile.length() > 0L
                                            }.getOrDefault(false)
                                        }
                                        idCardFrontPath = null
                                        if (composed) {
                                            pendingCropPath = mergedFile.absolutePath
                                        } else {
                                            withContext(NonCancellable + Dispatchers.IO) { mergedFile.delete() }
                                            captureErrorMessage = "Failed to combine ID card sides. Please try again."
                                        }
                                    } finally {
                                        withContext(NonCancellable + Dispatchers.IO) {
                                            File(front).delete()
                                            file.delete()
                                        }
                                        isCapturing = false
                                    }
                                }
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    autoCaptureCooldown = false
                    container.appScope.launch { runCatching { file.delete() } }
                    captureErrorMessage = exception.message ?: "Camera capture failed. Try again."
                }
            }
        )
    }

    // Trigger Auto-Capture automatically when live edge detection locks steady
    LaunchedEffect(autoCapture, isDocumentLocked, isCapturing, autoCaptureCooldown, captureMode) {
        if (autoCapture &&
            isDocumentLocked &&
            !isCapturing &&
            !autoCaptureCooldown &&
            captureMode != ScanCaptureMode.ID_CARD
        ) {
            delay(180)
            if (autoCapture && isDocumentLocked && !isCapturing && !autoCaptureCooldown) {
                takePhoto()
            }
        }
    }

    fun finishBatchScan() {
        if (batchPaths.isEmpty() || isExportingBatch) return
        val rawPages = batchPaths.toList()
        val preset = defaultFilterPreset
        isExportingBatch = true
        scope.launch {
            val processed = withContext(Dispatchers.IO) {
                val cap = container.performanceProfile.maxExportLongEdgeCapPx.coerceAtMost(
                    if (container.performanceProfile.isBudgetTier) 1800 else 2200
                )
                rawPages.map { path ->
                    if (preset == ScannerFilterPreset.ORIGINAL) {
                        path
                    } else {
                        runCatching {
                            val bmp = container.imageEngine.decodeSampledBitmap(path, cap)
                                ?: return@runCatching path
                            val detected = DocumentEdgeDetector.detectFromBitmap(bmp)
                            var warped: Bitmap? = null
                            var filtered: Bitmap? = null
                            val outFile = File(container.storageHelper.tempDir, "scan_batch_${UUID.randomUUID()}.jpg")
                            try {
                                val base = if (detected.isDetected) {
                                    warped = container.imageEngine.warpPerspective(bmp, detected.corners)
                                    warped
                                } else {
                                    bmp
                                }
                                filtered = ScannerFilterEngine.applyPreset(
                                    base,
                                    ScannerFilterParams(preset = preset)
                                )
                                FileOutputStream(outFile).use { stream ->
                                    filtered.compress(Bitmap.CompressFormat.JPEG, 90, stream)
                                }
                                if (outFile.exists() && outFile.length() > 0L) {
                                    outFile.absolutePath
                                } else {
                                    outFile.delete()
                                    path
                                }
                            } finally {
                                if (filtered != null && filtered !== warped && filtered !== bmp && !filtered.isRecycled) filtered.recycle()
                                if (warped != null && warped !== bmp && !warped.isRecycled) warped.recycle()
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }.getOrDefault(path)
                    }
                }
            }
            batchPaths.clear()
            workspaceViewModel.addFilePaths(
                processed,
                replaceExisting = !appendMode && workspaceViewModel.images.value.isEmpty()
            )
            isExportingBatch = false
            onFinishedScanning()
        }
    }

    val accentColor = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Live CameraX Viewfinder with Tap-to-Focus
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(camera) {
                    detectTapGestures { tapOffset ->
                        val cam = camera ?: return@detectTapGestures
                        focusPoint = tapOffset
                        focusEventId++
                        runCatching {
                            val point = previewView.meteringPointFactory.createPoint(tapOffset.x, tapOffset.y)
                            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                .build()
                            cam.cameraControl.startFocusAndMetering(action)
                        }
                    }
                }
        )

        // Subtle rule-of-thirds grid & idle framing brackets
        if (showGrid) {
            ScannerRuleOfThirdsGrid(
                showIdleFrame = liveCorners == null && captureMode != ScanCaptureMode.ID_CARD,
                accentColor = accentColor
            )
        }

        // Live Real-Time Document Edge Detection Quad Overlay
        if (captureMode != ScanCaptureMode.ID_CARD) {
            LiveDocumentEdgeOverlay(
                corners = liveCorners,
                imageAspectRatio = liveImageAspect,
                stabilityProgress = stabilityProgress,
                isLocked = isDocumentLocked,
                accentColor = accentColor
            )
        }

        // Tap-to-focus optical reticle
        TapFocusRing(
            focusPoint = focusPoint,
            focusEventId = focusEventId,
            accentColor = accentColor
        )

        // Brief optical shutter flash
        if (shutterFlashAlpha.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = shutterFlashAlpha.value))
            )
        }

        // Subtle top vignette scrim for high-contrast controls
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent))
                )
        )

        // Top Controls Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { handleScannerBack() },
                modifier = Modifier.testTag("camera_close_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close scanner", tint = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = {
                        flashOption = FlashOption.entries[(flashOption.ordinal + 1) % FlashOption.entries.size]
                    },
                    modifier = Modifier.testTag("camera_flash_button")
                ) {
                    Icon(
                        imageVector = when (flashOption) {
                            FlashOption.AUTO -> Icons.Filled.FlashAuto
                            FlashOption.ON -> Icons.Filled.FlashOn
                            FlashOption.OFF -> Icons.Filled.FlashOff
                            FlashOption.TORCH -> Icons.Filled.Highlight
                        },
                        contentDescription = "Flash: ${flashOption.label}",
                        tint = if (flashOption == FlashOption.TORCH || flashOption == FlashOption.ON) Color(0xFFF6B73C) else Color.White
                    )
                }
                IconButton(
                    onClick = { showGrid = !showGrid },
                    modifier = Modifier.testTag("camera_grid_button")
                ) {
                    Icon(
                        Icons.Filled.GridOn,
                        contentDescription = "Toggle alignment grid",
                        tint = if (showGrid) accentColor else Color.White
                    )
                }
                IconButton(
                    onClick = {
                        autoCapture = !autoCapture
                        tracker.reset()
                    },
                    modifier = Modifier.testTag("camera_auto_capture_button")
                ) {
                    Icon(
                        Icons.Filled.Timer,
                        contentDescription = if (autoCapture) "Disable auto-capture" else "Enable auto-capture",
                        tint = if (autoCapture) DeloSuccess else Color.White
                    )
                }
                if (onOpenCameraTranslate != null) {
                    IconButton(
                        onClick = onOpenCameraTranslate,
                        modifier = Modifier.testTag("camera_open_translate_button")
                    ) {
                        Icon(
                            Icons.Filled.Translate,
                            contentDescription = "Switch to Camera Translate",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        // Live Status Pill (Edge Lock / ID Card Prompt / Error)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val statusText = when {
                captureMode == ScanCaptureMode.ID_CARD ->
                    if (idCardFrontPath == null) "Step 1/2 · Align FRONT of ID Card" else "Step 2/2 · Align BACK of ID Card"
                isDocumentLocked && autoCapture -> "Document locked · Capturing…"
                isDocumentLocked -> "Edges locked · Ready to capture"
                liveCorners != null && autoCapture -> "Hold steady to auto-capture…"
                liveCorners != null -> "Edges detected"
                else -> "Align document within frame"
            }
            Surface(
                color = when {
                    isDocumentLocked -> DeloSuccess.copy(alpha = 0.88f)
                    else -> Color.Black.copy(alpha = 0.62f)
                },
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = statusText,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
            val motion = LocalDeloMotionProfile.current
            AnimatedVisibility(
                visible = captureErrorMessage != null,
                enter = DeloMotion.pillEnter(motion),
                exit = DeloMotion.pillExit(motion)
            ) {
                captureErrorMessage?.let { msg ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(16.dp)) {
                        Text(
                            text = msg,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Bottom Controls Dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.92f))
                    )
                )
                .navigationBarsPadding()
                .padding(top = 18.dp, bottom = 14.dp, start = 14.dp, end = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Default Filter Quick-Selector Strip (lets users scan straight into B&W!)
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ScannerFilterPreset.entries.forEach { preset ->
                    val selected = defaultFilterPreset == preset
                    FilterChip(
                        selected = selected,
                        onClick = { defaultFilterPreset = preset },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        label = {
                            Text(
                                text = preset.shortLabel,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.12f),
                            labelColor = Color.White.copy(alpha = 0.85f),
                            selectedContainerColor = accentColor.copy(alpha = 0.92f),
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        border = null,
                        modifier = Modifier.testTag("camera_preset_${preset.name.lowercase()}")
                    )
                }
            }

            // Capture Mode Switcher
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanCaptureMode.entries.forEach { mode ->
                    val selected = captureMode == mode
                    Surface(
                        onClick = {
                            if (captureMode != mode) {
                                val oldFront = idCardFrontPath
                                idCardFrontPath = null
                                if (oldFront != null) container.appScope.launch { runCatching { File(oldFront).delete() } }
                                captureMode = mode
                            }
                        },
                        color = if (selected) Color.White else Color.Transparent,
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color(0xFF12161E) else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Shutter Row: Gallery Import | Auto-Lock Shutter | Batch Thumbnail / Done
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            ) {
                // Gallery Import button (left)
                Surface(
                    onClick = {
                        galleryImportLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(50.dp)
                        .testTag("camera_gallery_import_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = "Import photo from gallery",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Precision Shutter with live auto-capture lock progress arc
                ScannerShutterButton(
                    onClick = { takePhoto() },
                    autoProgress = stabilityProgress,
                    isAutoMode = autoCapture && captureMode != ScanCaptureMode.ID_CARD,
                    isCapturing = isCapturing || isExportingBatch,
                    accentColor = accentColor,
                    modifier = Modifier.align(Alignment.Center)
                )

                // Batch Thumbnail Review / Done (right)
                if (batchPaths.isNotEmpty()) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val thumb = latestBatchThumb
                        val thumbImg = remember(thumb) { thumb?.takeIf { !it.isRecycled }?.asImageBitmap() }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.5.dp, Color.White, RoundedCornerShape(10.dp))
                                .background(Color.DarkGray)
                                .clickable { batchReviewIndex = batchPaths.lastIndex }
                                .testTag("camera_batch_thumbnail"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbImg != null) {
                                Image(
                                    bitmap = thumbImg,
                                    contentDescription = "Review last scanned page",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Surface(
                                color = accentColor,
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                            ) {
                                Text(
                                    text = "${batchPaths.size}",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }

                        Button(
                            enabled = !isExportingBatch,
                            onClick = { finishBatchScan() },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("camera_batch_done")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isExportingBatch) "…" else "Done")
                        }
                    }
                }
            }
        }

        if (showDiscardBatchDialog) {
            AlertDialog(
                onDismissRequest = { showDiscardBatchDialog = false },
                title = { Text("Discard ${batchPaths.size} scanned page${if (batchPaths.size == 1) "" else "s"}?") },
                text = { Text("You'll lose the pages you just scanned if you leave now.") },
                confirmButton = {
                    Button(
                        onClick = {
                            showDiscardBatchDialog = false
                            val toDelete = batchPaths.toList() + listOfNotNull(idCardFrontPath)
                            batchPaths.clear()
                            idCardFrontPath = null
                            if (toDelete.isNotEmpty()) {
                                container.appScope.launch {
                                    toDelete.forEach { runCatching { File(it).delete() } }
                                }
                            }
                            onBack()
                        }
                    ) {
                        Text("Discard")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDiscardBatchDialog = false }) {
                        Text("Keep Scanning")
                    }
                }
            )
        }
    }
}
