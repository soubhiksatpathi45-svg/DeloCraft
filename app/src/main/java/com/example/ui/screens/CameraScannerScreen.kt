package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.AppContainer
import com.example.R
import com.example.domain.model.NormalizedPoint
import com.example.ui.components.SixDotPageCropOverlay
import com.example.ui.viewmodel.SharedWorkspaceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.hypot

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

@Composable
fun CameraScannerScreen(
    container: AppContainer,
    appendMode: Boolean,
    workspaceViewModel: SharedWorkspaceViewModel,
    onBack: () -> Unit,
    onFinishedScanning: () -> Unit,
    startInIdCardMode: Boolean = false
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

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp)
                )
                Text("Camera Access Needed", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = stringResource(id = R.string.camera_permission_rationale),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onBack) { Text("Back") }
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Allow Camera")
                    }
                }
            }
        }
        return
    }

    var captureMode by remember(startInIdCardMode) {
        mutableStateOf(if (startInIdCardMode) ScanCaptureMode.ID_CARD else ScanCaptureMode.SINGLE)
    }
    var flashOption by remember { mutableStateOf(FlashOption.AUTO) }
    var showGrid by remember { mutableStateOf(true) }
    var autoCapture by remember { mutableStateOf(false) }
    var autoCountdown by remember { mutableIntStateOf(0) }

    val batchPaths = remember { mutableStateListOf<String>() }
    var idCardFrontPath by remember { mutableStateOf<String?>(null) }
    var pendingCropPath by remember { mutableStateOf<String?>(null) }
    var captureErrorMessage by remember { mutableStateOf<String?>(null) }
    var showDiscardBatchDialog by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }

    fun handleScannerBack() {
        when {
            pendingCropPath != null -> {
                val path = pendingCropPath
                pendingCropPath = null
                if (path != null) container.appScope.launch { runCatching { File(path).delete() } }
            }
            batchPaths.isNotEmpty() -> {
                showDiscardBatchDialog = true
            }
            else -> {
                val path = idCardFrontPath
                idCardFrontPath = null
                if (path != null) container.appScope.launch { runCatching { File(path).delete() } }
                onBack()
            }
        }
    }

    BackHandler(enabled = pendingCropPath == null && (batchPaths.isNotEmpty() || idCardFrontPath != null)) {
        handleScannerBack()
    }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember { PreviewView(context) }

    // Bind CameraX
    DisposableEffect(lifecycleOwner, hasCameraPermission) {
        var disposed = false
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        val listener = Runnable {
            if (disposed) return@Runnable
            runCatching {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                provider.unbindAll()
                val cam = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture
                )
                if (!disposed) {
                    imageCapture = capture
                    camera = cam
                }
            }
        }
        providerFuture.addListener(listener, executor)
        onDispose {
            disposed = true
            imageCapture = null
            camera = null
            if (providerFuture.isDone && !providerFuture.isCancelled) {
                runCatching { providerFuture.get().unbindAll() }
            }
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

    fun takePhoto() {
        val capture = imageCapture ?: return
        if (isCapturing) return
        isCapturing = true
        captureErrorMessage = null
        val file = File(container.storageHelper.tempDir, "scan_${UUID.randomUUID()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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
                                            workspaceViewModel.addFilePaths(
                                                listOf(mergedFile.absolutePath),
                                                replaceExisting = !appendMode && workspaceViewModel.images.value.isEmpty()
                                            )
                                            onFinishedScanning()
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
                    container.appScope.launch { runCatching { file.delete() } }
                    captureErrorMessage = exception.message ?: "Camera capture failed. Try again."
                }
            }
        )
    }

    // Optional Auto-Capture steady timer
    LaunchedEffect(autoCapture, pendingCropPath, isCapturing) {
        if (autoCapture && pendingCropPath == null && !isCapturing) {
            for (sec in 3 downTo 1) {
                autoCountdown = sec
                delay(1000)
            }
            autoCountdown = 0
            if (captureMode == ScanCaptureMode.SINGLE) {
                autoCapture = false
            }
            takePhoto()
        } else {
            autoCountdown = 0
        }
    }

    // If Single mode captured a photo, show 4-corner perspective crop with loupe
    val cropTarget = pendingCropPath
    if (cropTarget != null) {
        PerspectiveCropScreen(
            imagePath = cropTarget,
            container = container,
            onRetake = {
                container.appScope.launch { runCatching { File(cropTarget).delete() } }
                pendingCropPath = null
            },
            onConfirmed = { finalPath ->
                workspaceViewModel.addFilePaths(
                    listOf(finalPath),
                    replaceExisting = !appendMode && workspaceViewModel.images.value.isEmpty()
                )
                pendingCropPath = null
                onFinishedScanning()
            }
        )
        return
    }

    val accentColor = MaterialTheme.colorScheme.primary
    val onAccentColor = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // 3x3 Alignment Grid & Document Framing Guide
        if (showGrid) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val thirdW = size.width / 3f
                val thirdH = size.height / 3f
                val gridColor = Color.White.copy(alpha = 0.28f)
                for (i in 1..2) {
                    drawLine(gridColor, Offset(thirdW * i, 0f), Offset(thirdW * i, size.height), strokeWidth = 1.5f)
                    drawLine(gridColor, Offset(0f, thirdH * i), Offset(size.width, thirdH * i), strokeWidth = 1.5f)
                }
                // Subtle document target frame
                val padX = size.width * 0.1f
                val padY = size.height * 0.18f
                drawRect(
                    color = accentColor.copy(alpha = 0.78f),
                    topLeft = Offset(padX, padY),
                    size = androidx.compose.ui.geometry.Size(size.width - padX * 2, size.height - padY * 2),
                    style = Stroke(width = 3f)
                )
            }
        }

        // Top Controls Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { handleScannerBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close scanner", tint = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = {
                    flashOption = FlashOption.entries[(flashOption.ordinal + 1) % FlashOption.entries.size]
                }) {
                    Icon(
                        imageVector = when (flashOption) {
                            FlashOption.AUTO -> Icons.Filled.FlashAuto
                            FlashOption.ON -> Icons.Filled.FlashOn
                            FlashOption.OFF -> Icons.Filled.FlashOff
                            FlashOption.TORCH -> Icons.Filled.Highlight
                        },
                        contentDescription = "Flash: ${flashOption.label}",
                        tint = if (flashOption == FlashOption.TORCH || flashOption == FlashOption.ON) Color(0xFFF29900) else Color.White
                    )
                }
                IconButton(onClick = { showGrid = !showGrid }) {
                    Icon(
                        Icons.Filled.GridOn,
                        contentDescription = "Toggle grid",
                        tint = if (showGrid) accentColor else Color.White
                    )
                }
                IconButton(onClick = { autoCapture = !autoCapture }) {
                    Icon(
                        Icons.Filled.Timer,
                        contentDescription = "Auto-capture",
                        tint = if (autoCapture) accentColor else Color.White
                    )
                }
            }
        }

        // Guidance Banner (ID Card Front/Back or Auto-Capture Countdown)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (captureMode == ScanCaptureMode.ID_CARD) {
                Surface(color = Color.Black.copy(alpha = 0.7f), shape = RoundedCornerShape(20.dp)) {
                    Text(
                        text = if (idCardFrontPath == null) "Step 1/2: Align FRONT of ID Card" else "Step 2/2: Align BACK of ID Card",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            } else if (autoCountdown > 0) {
                Surface(color = accentColor, shape = RoundedCornerShape(20.dp)) {
                    Text(
                        text = "Auto-capturing in $autoCountdown…",
                        color = onAccentColor,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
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

        // Bottom Controls: Mode Switcher + Shutter + Batch Tray
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.65f))
                .navigationBarsPadding()
                .padding(vertical = 14.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanCaptureMode.entries.forEach { mode ->
                    FilterChip(
                        selected = captureMode == mode,
                        onClick = {
                            if (captureMode != mode) {
                                val oldFront = idCardFrontPath
                                idCardFrontPath = null
                                if (oldFront != null) container.appScope.launch { runCatching { File(oldFront).delete() } }
                                captureMode = mode
                            }
                        },
                        label = { Text(mode.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(modifier = Modifier.fillMaxWidth()) {
                // Shutter Button
                Surface(
                    onClick = { takePhoto() },
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(72.dp)
                        .border(4.dp, accentColor, CircleShape)
                        .testTag("camera_shutter_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.CameraAlt,
                            contentDescription = "Capture document",
                            tint = Color(0xFF1E242B),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Batch Mode Live Counter Tray
                if (captureMode == ScanCaptureMode.BATCH && batchPaths.isNotEmpty()) {
                    Button(
                        onClick = {
                            workspaceViewModel.addFilePaths(
                                batchPaths.toList(),
                                replaceExisting = !appendMode && workspaceViewModel.images.value.isEmpty()
                            )
                            onFinishedScanning()
                        },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .testTag("camera_batch_done")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Done (${batchPaths.size})")
                    }
                }
            }
        }

        if (showDiscardBatchDialog) {
            androidx.compose.material3.AlertDialog(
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
                    androidx.compose.material3.TextButton(onClick = { showDiscardBatchDialog = false }) {
                        Text("Keep Scanning")
                    }
                }
            )
        }
    }
}

@Composable
private fun PerspectiveCropScreen(
    imagePath: String,
    container: AppContainer,
    onRetake: () -> Unit,
    onConfirmed: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var previewBitmap by remember(imagePath) { mutableStateOf<Bitmap?>(null) }
    var isDetecting by remember(imagePath) { mutableStateOf(true) }
    var isWarping by remember(imagePath) { mutableStateOf(false) }
    var corners by remember(imagePath) {
        mutableStateOf(
            listOf(
                NormalizedPoint(0.06f, 0.06f),
                NormalizedPoint(0.94f, 0.06f),
                NormalizedPoint(0.94f, 0.94f),
                NormalizedPoint(0.06f, 0.94f)
            )
        )
    }

    BackHandler {
        onRetake()
    }

    LaunchedEffect(imagePath) {
        val loaded = withContext(Dispatchers.IO) {
            val bmp = container.imageEngine.decodeSampledBitmap(imagePath, 1280)
            val detected = if (bmp != null) {
                container.imageEngine.autoDetectPageBounds(bmp)
            } else {
                container.imageEngine.defaultInsetCorners()
            }
            bmp to detected
        }
        val previous = previewBitmap
        previewBitmap = loaded.first
        if (previous != null && previous !== loaded.first && !previous.isRecycled) {
            previous.recycle()
        }
        corners = loaded.second
        isDetecting = false
    }

    DisposableEffect(imagePath) {
        onDispose {
            val old = previewBitmap
            previewBitmap = null
            old?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF03060E))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "6-Dot Page Crop",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = if (isDetecting) "Detecting page edges…" else "Drag corners or side dots",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9FAAC2)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = {
                        val bmp = previewBitmap?.takeIf { !it.isRecycled } ?: return@OutlinedButton
                        val snapshot = runCatching {
                            bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, false)
                        }.getOrNull() ?: return@OutlinedButton
                        isDetecting = true
                        scope.launch {
                            try {
                                corners = withContext(Dispatchers.Default) {
                                    container.imageEngine.autoDetectPageBounds(snapshot)
                                }
                            } finally {
                                if (!snapshot.isRecycled) snapshot.recycle()
                                isDetecting = false
                            }
                        }
                    },
                    enabled = !isDetecting
                ) {
                    Icon(
                        Icons.Filled.CropFree,
                        contentDescription = null,
                        tint = Color(0xFFC9A45C),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Auto", color = Color.White)
                }
                OutlinedButton(
                    onClick = {
                        corners = listOf(
                            NormalizedPoint(0f, 0f),
                            NormalizedPoint(1f, 0f),
                            NormalizedPoint(1f, 1f),
                            NormalizedPoint(0f, 1f)
                        )
                    }
                ) {
                    Icon(
                        Icons.Filled.Fullscreen,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Full", color = Color.White)
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBitmap
            val previewImage = remember(bmp) {
                bmp?.takeIf { !it.isRecycled }?.asImageBitmap()
            }
            if (bmp != null && previewImage != null && !bmp.isRecycled) {
                Image(
                    bitmap = previewImage,
                    contentDescription = "Captured scan",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
                SixDotPageCropOverlay(
                    corners = corners,
                    imageWidth = bmp.width,
                    imageHeight = bmp.height,
                    modifier = Modifier.fillMaxSize(),
                    onCornersChanged = { corners = it }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onRetake,
                enabled = !isWarping,
                modifier = Modifier.weight(1f)
            ) {
                Text("Retake", color = Color.White)
            }
            Button(
                enabled = !isWarping,
                onClick = {
                    if (isWarping) return@Button
                    isWarping = true
                    scope.launch {
                        val warpedFile = File(container.storageHelper.tempDir, "warped_${UUID.randomUUID()}.jpg")
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                val full = container.imageEngine.decodeSampledBitmap(
                                    imagePath,
                                    container.performanceProfile.maxExportLongEdgeCapPx.coerceAtMost(2400)
                                )
                                if (full != null) {
                                    var warped: Bitmap? = null
                                    try {
                                        warped = container.imageEngine.warpPerspective(full, corners)
                                        FileOutputStream(warpedFile).use { out ->
                                            warped.compress(Bitmap.CompressFormat.JPEG, 92, out)
                                        }
                                    } finally {
                                        if (warped != null && warped !== full && !warped.isRecycled) warped.recycle()
                                        if (!full.isRecycled) full.recycle()
                                    }
                                }
                                warpedFile.exists() && warpedFile.length() > 0L
                            }.getOrDefault(false)
                        }
                        val finalPath = if (ok) {
                            File(imagePath).delete()
                            warpedFile.absolutePath
                        } else {
                            warpedFile.delete()
                            imagePath
                        }
                        isWarping = false
                        onConfirmed(finalPath)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("scanner_confirm_crop_button")
            ) {
                Text(if (isWarping) "Cropping…" else "Confirm Crop")
            }
        }
    }
}
