package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.annotation.OptIn as AndroidxOptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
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
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloMotionProfile
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.AppContainer
import com.example.engine.OfflineTranslationEngine
import com.example.engine.TranslatedBlockItem
import com.example.ui.components.DeloOrbitalSpinner
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.OfflineAiModelsDialog
import com.example.ui.theme.DeloSuccess
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Dedicated offline Camera Translation screen powered by CameraX + bundled ML Kit OCR +
 * on-device ML Kit Translate.
 *
 * Modes:
 * - **Live Translate**: Continuous throttled frame analysis tuned for 4 GB RAM budget phones
 *   (480x360 analysis, ~1.4s cadence, single reusable TextRecognizer & Translator).
 * - **Snap / Gallery**: Freeze any photo or imported image and view translated text overlays
 *   directly over the page or as a clean copy/share/save-to-PDF list.
 */
@AndroidxOptIn(ExperimentalGetImage::class)
@Composable
fun CameraTranslateScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenReader: (Long) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    var sourceCode by remember { mutableStateOf(OfflineTranslationEngine.AUTO_DETECT_CODE) }
    var targetCode by remember { mutableStateOf(TranslateLanguage.HINDI) }
    var downloadedCodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var showTargetPicker by remember { mutableStateOf(false) }
    var showModelsDialog by remember { mutableStateOf(false) }

    var livePaused by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var showListSheet by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    var frozenBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var translatedBlocks by remember { mutableStateOf<List<TranslatedBlockItem>>(emptyList()) }
    var detectedSourceLabel by remember { mutableStateOf<String?>(null) }
    var isProcessingSnapshot by remember { mutableStateOf(false) }
    var isSavingPdf by remember { mutableStateOf(false) }
    var isModelReady by remember { mutableStateOf(false) }

    val currentSource by rememberUpdatedState(sourceCode)
    val currentTarget by rememberUpdatedState(targetCode)
    val currentLivePaused by rememberUpdatedState(livePaused)
    val currentFrozen by rememberUpdatedState(frozenBitmap != null)

    fun clearFrozen() {
        val old = frozenBitmap
        frozenBitmap = null
        translatedBlocks = emptyList()
        showListSheet = false
        if (old != null && !old.isRecycled) old.recycle()
    }

    BackHandler(enabled = frozenBitmap != null || showListSheet) {
        if (showListSheet) showListSheet = false else clearFrozen()
    }

    suspend fun refreshModelStatus() {
        val codes = container.translationEngine.getDownloadedLanguageCodes()
        downloadedCodes = codes
        isModelReady = targetCode in codes &&
            (sourceCode == OfflineTranslationEngine.AUTO_DETECT_CODE || sourceCode in codes)
    }

    LaunchedEffect(sourceCode, targetCode) {
        refreshModelStatus()
    }

    // Release warm translator and recycle snapshot bitmap cleanly on exit
    DisposableEffect(Unit) {
        onDispose {
            val old = frozenBitmap
            frozenBitmap = null
            if (old != null && !old.isRecycled) old.recycle()
            container.appScope.launch {
                container.translationEngine.releaseActiveTranslator()
            }
        }
    }

    fun processStaticBitmap(bmp: Bitmap) {
        if (isProcessingSnapshot) return
        val old = frozenBitmap
        frozenBitmap = bmp
        if (old != null && old !== bmp && !old.isRecycled) old.recycle()
        translatedBlocks = emptyList()
        isProcessingSnapshot = true
        statusNotice = "Reading & translating…"

        scope.launch {
            try {
                val ocrRes = container.ocrEngine.recognizeBitmapBlocks(bmp)
                val data = ocrRes.getOrElse { err ->
                    if (err is CancellationException) throw err
                    statusNotice = err.message ?: "Could not read text."
                    return@launch
                }
                if (data.blocks.isEmpty()) {
                    statusNotice = "No readable text found in image."
                    return@launch
                }
                val trRes = container.translationEngine.translateBlocks(
                    blocks = data.blocks,
                    sourceCode = currentSource,
                    targetCode = currentTarget
                )
                trRes.onSuccess { (resolvedSrc, items) ->
                    detectedSourceLabel = OfflineTranslationEngine.languageLabel(resolvedSrc)
                    translatedBlocks = items
                    refreshModelStatus()
                    statusNotice = "Translated ${items.size} block(s)"
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    statusNotice = err.message ?: "Download this language pack once to translate on device."
                }
            } finally {
                isProcessingSnapshot = false
            }
        }
    }

    // Zero-permission Photo Picker for translating existing screenshots & photos
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                val temp = File(container.storageHelper.tempDir, "cam_tr_in_${UUID.randomUUID()}.jpg")
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(temp).use { out -> input.copyTo(out) }
                    }
                    if (!temp.exists() || temp.length() == 0L) return@withContext null
                    val maxEdge = if (container.performanceProfile.isBudgetTier) 1200 else 1600
                    container.imageEngine.decodeSampledBitmap(temp.absolutePath, maxEdge)
                } finally {
                    runCatching { temp.delete() }
                }
            }
            if (bmp != null) {
                processStaticBitmap(bmp)
            } else {
                statusNotice = "Could not load selected image."
            }
        }
    }

    fun copyAllTranslated() {
        val text = translatedBlocks.joinToString("\n\n") { it.translated }.trim()
        if (text.isEmpty()) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Camera translation", text))
        statusNotice = "Copied translated text."
    }

    fun shareAllTranslated() {
        val text = translatedBlocks.joinToString("\n\n") { it.translated }.trim()
        if (text.isEmpty()) return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Camera Translation")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share translation")) }
    }

    fun saveTranslatedPdf() {
        val text = translatedBlocks.joinToString("\n\n") { it.translated }.trim()
        if (text.isEmpty() || isSavingPdf) return
        isSavingPdf = true
        scope.launch {
            try {
                container.translationEngine.saveTranslatedTextAsPdf(
                    baseName = "Camera_Translation",
                    sourceCode = if (sourceCode == OfflineTranslationEngine.AUTO_DETECT_CODE) {
                        TranslateLanguage.ENGLISH
                    } else sourceCode,
                    targetCode = targetCode,
                    translatedText = text
                ).onSuccess { pdf ->
                    val reg = container.pdfRepository.registerCreatedPdf(
                        pdf.filePath, pdf.contentUri, pdf.displayName,
                        pdf.fileSizeBytes, pdf.pageCount, false
                    )
                    statusNotice = "Saved ${reg.displayName}"
                    onOpenReader(reg.id)
                }.onFailure { err ->
                    statusNotice = err.message ?: "Could not save PDF."
                }
            } finally {
                isSavingPdf = false
            }
        }
    }

    val isDarkBg = Color(0xFF0A0D12)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(isDarkBg)
    ) {
        if (!hasCameraPermission && frozenBitmap == null) {
            // Permission gate with zero-permission gallery fallback
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Camera Translate",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Point your camera at signs, printed pages, or forms to translate right on your phone—or pick any photo from your gallery.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("cam_translate_grant_permission")
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Allow Camera")
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("cam_translate_gallery_fallback")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Translate a Photo", color = Color.White)
                }
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.material3.TextButton(onClick = onBack) {
                    Text("Go Back", color = Color.White.copy(alpha = 0.75f))
                }
            }
        } else {
            val previewView = remember {
                PreviewView(context).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
            }
            var camera by remember { mutableStateOf<Camera?>(null) }
            var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
            val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
            val isDisposed = remember { AtomicBoolean(false) }
            val isBusyFrame = remember { AtomicBoolean(false) }
            val lastProcessedMs = remember { AtomicLong(0L) }
            val mainHandler = remember { Handler(Looper.getMainLooper()) }

            if (hasCameraPermission) {
                DisposableEffect(lifecycleOwner, hasCameraPermission) {
                    isDisposed.set(false)
                    val providerFuture = ProcessCameraProvider.getInstance(context)
                    val mainExecutor = ContextCompat.getMainExecutor(context)
                    val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

                    val listener = Runnable {
                        if (isDisposed.get()) return@Runnable
                        runCatching {
                            val provider = providerFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val capture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()

                            val isBudget = container.performanceProfile.isBudgetTier
                            val targetSize = if (isBudget) AndroidSize(480, 360) else AndroidSize(640, 480)
                            val intervalMs = if (isBudget) 1400L else 950L

                            val selector = ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        targetSize,
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                    )
                                )
                                .build()

                            val analysis = ImageAnalysis.Builder()
                                .setResolutionSelector(selector)
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()

                            analysis.setAnalyzer(analysisExecutor) { imageProxy: ImageProxy ->
                                val now = android.os.SystemClock.elapsedRealtime()
                                val mediaImage = imageProxy.image
                                if (isDisposed.get() ||
                                    currentLivePaused ||
                                    currentFrozen ||
                                    mediaImage == null ||
                                    now - lastProcessedMs.get() < intervalMs ||
                                    !isBusyFrame.compareAndSet(false, true)
                                ) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                lastProcessedMs.set(now)

                                val rot = imageProxy.imageInfo.rotationDegrees
                                val uprightW = if (rot == 90 || rot == 270) imageProxy.height else imageProxy.width
                                val uprightH = if (rot == 90 || rot == 270) imageProxy.width else imageProxy.height
                                val input = InputImage.fromMediaImage(mediaImage, rot)

                                scope.launch(Dispatchers.IO) {
                                    try {
                                        val ocrData = container.ocrEngine.recognizeInputImageBlocks(
                                            recognizer = textRecognizer,
                                            input = input,
                                            uprightWidth = uprightW,
                                            uprightHeight = uprightH
                                        )
                                        if (ocrData.blocks.isEmpty()) {
                                            mainHandler.post {
                                                if (!isDisposed.get() && !currentFrozen) {
                                                    translatedBlocks = emptyList()
                                                }
                                            }
                                        } else {
                                            val tr = container.translationEngine.translateBlocks(
                                                blocks = ocrData.blocks,
                                                sourceCode = currentSource,
                                                targetCode = currentTarget,
                                                requireWifiForDownload = false
                                            )
                                            tr.onSuccess { (src, items) ->
                                                mainHandler.post {
                                                    if (!isDisposed.get() && !currentFrozen) {
                                                        detectedSourceLabel = OfflineTranslationEngine.languageLabel(src)
                                                        translatedBlocks = items
                                                        if (!isModelReady) {
                                                            isModelReady = true
                                                            statusNotice = null
                                                        }
                                                    }
                                                }
                                            }.onFailure { err ->
                                                mainHandler.post {
                                                    if (!isDisposed.get() && !currentFrozen) {
                                                        statusNotice = err.message
                                                            ?: "Tap a language pack to download it to your device."
                                                    }
                                                }
                                            }
                                        }
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (_: Throwable) {
                                        // Ignore transient frame failures
                                    } finally {
                                        imageProxy.close()
                                        isBusyFrame.set(false)
                                    }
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
                                camera = cam
                                imageCapture = capture
                            }
                        }.onFailure { err ->
                            mainHandler.post { statusNotice = err.message ?: "Unable to start camera." }
                        }
                    }

                    providerFuture.addListener(listener, mainExecutor)
                    onDispose {
                        isDisposed.set(true)
                        camera = null
                        imageCapture = null
                        if (providerFuture.isDone && !providerFuture.isCancelled) {
                            runCatching { providerFuture.get().unbindAll() }
                        }
                        runCatching { textRecognizer.close() }
                        analysisExecutor.shutdown()
                        runCatching { analysisExecutor.awaitTermination(150, TimeUnit.MILLISECONDS) }
                    }
                }
            }

            LaunchedEffect(torchOn, camera) {
                runCatching { camera?.cameraControl?.enableTorch(torchOn) }
            }

            // Camera Preview OR Frozen Snapshot
            val activeSnap = frozenBitmap
            if (activeSnap != null && !activeSnap.isRecycled) {
                val imgBmp = remember(activeSnap) { activeSnap.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Captured photo for translation",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (hasCameraPermission) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Live / Snap Translated Text Overlay Boxes
            if (!showListSheet && translatedBlocks.isNotEmpty()) {
                TranslatedBlocksOverlay(
                    blocks = translatedBlocks,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 112.dp, bottom = 156.dp, start = 12.dp, end = 12.dp)
                )
            }

            // Top vignette scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
            )

            // Top controls + language pair bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = {
                            if (frozenBitmap != null) clearFrozen() else onBack()
                        },
                        modifier = Modifier.testTag("cam_translate_back")
                    ) {
                        Icon(
                            imageVector = if (frozenBitmap != null) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (frozenBitmap != null) "Retake" else "Back",
                            tint = Color.White
                        )
                    }

                    Text(
                        text = if (frozenBitmap != null) "Translated Photo" else "Live Translate",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (frozenBitmap == null && hasCameraPermission) {
                            IconButton(
                                onClick = { torchOn = !torchOn },
                                modifier = Modifier.testTag("cam_translate_torch")
                            ) {
                                Icon(
                                    imageVector = if (torchOn) Icons.Filled.Highlight else Icons.Filled.FlashOff,
                                    contentDescription = if (torchOn) "Turn off torch" else "Turn on torch",
                                    tint = if (torchOn) Color(0xFFF6B73C) else Color.White
                                )
                            }
                        }
                        IconButton(
                            onClick = { showModelsDialog = true },
                            modifier = Modifier.testTag("cam_translate_models")
                        ) {
                            Icon(Icons.Filled.Storage, contentDescription = "Manage language packs", tint = Color.White)
                        }
                    }
                }

                // Compact glass language pair bar
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { showSourcePicker = true }
                                .testTag("cam_translate_source_lang"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (sourceCode == OfflineTranslationEngine.AUTO_DETECT_CODE && detectedSourceLabel != null) {
                                    "Auto ($detectedSourceLabel)"
                                } else {
                                    OfflineTranslationEngine.languageLabel(sourceCode)
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            if (sourceCode != OfflineTranslationEngine.AUTO_DETECT_CODE) {
                                val prev = sourceCode
                                sourceCode = targetCode
                                targetCode = prev
                            }
                        }) {
                            Icon(Icons.Filled.SwapHoriz, contentDescription = "Swap languages", tint = Color.White)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { showTargetPicker = true }
                                .testTag("cam_translate_target_lang"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isModelReady) DeloSuccess else Color(0xFFF6B73C))
                                )
                                Text(
                                    text = OfflineTranslationEngine.languageLabel(targetCode),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Status / download pill
            val activeNotice = statusNotice
            val motion = LocalDeloMotionProfile.current
            AnimatedVisibility(
                visible = activeNotice != null || isProcessingSnapshot,
                enter = DeloMotion.pillEnter(motion),
                exit = DeloMotion.pillExit(motion),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 114.dp, start = 16.dp, end = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Black.copy(alpha = 0.72f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isProcessingSnapshot) {
                            DeloOrbitalSpinner(size = 16.dp, strokeWidth = 2.dp, color = Color.White)
                        }
                        Text(
                            text = activeNotice ?: "Translating…",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Readable Translation List Drawer Overlay
            if (showListSheet && translatedBlocks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .navigationBarsPadding()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Translated Text (${translatedBlocks.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { showListSheet = false }) {
                                Icon(Icons.Filled.Close, contentDescription = "Hide text list")
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(
                                items = translatedBlocks,
                                key = { idx, item -> "${idx}_${item.bounds.hashCode()}_${item.original.hashCode()}" }
                            ) { _, item ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    SelectionContainer {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                text = item.translated,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (item.original != item.translated) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = item.original,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { copyAllTranslated() },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy")
                            }
                            OutlinedButton(
                                onClick = { shareAllTranslated() },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share")
                            }
                            OutlinedButton(
                                onClick = { saveTranslatedPdf() },
                                enabled = !isSavingPdf,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isSavingPdf) "…" else "PDF")
                            }
                        }
                    }
                }
            } else {
                // Bottom camera controls dock
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f), Color.Black.copy(alpha = 0.94f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Quick actions chip row once any text is translated
                    if (translatedBlocks.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = { showListSheet = true },
                                leadingIcon = { Icon(Icons.Filled.ViewList, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Read All (${translatedBlocks.size})") },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                                    labelColor = MaterialTheme.colorScheme.onPrimary,
                                    iconColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                border = null,
                                modifier = Modifier.testTag("cam_translate_show_list")
                            )
                            FilterChip(
                                selected = false,
                                onClick = { copyAllTranslated() },
                                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Copy") },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color.White.copy(alpha = 0.18f),
                                    labelColor = Color.White,
                                    iconColor = Color.White
                                ),
                                border = null
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Gallery import
                        Surface(
                            onClick = {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("cam_translate_gallery")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = "Pick photo to translate", tint = Color.White)
                            }
                        }

                        // Snap & Freeze button (or Resume Live)
                        if (frozenBitmap != null) {
                            Button(
                                onClick = { clearFrozen() },
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("cam_translate_resume_live")
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Live Camera")
                            }
                        } else {
                            Surface(
                                onClick = {
                                    val cap = imageCapture ?: return@Surface
                                    if (isProcessingSnapshot) return@Surface
                                    val temp = File(container.storageHelper.tempDir, "cam_tr_snap_${UUID.randomUUID()}.jpg")
                                    cap.takePicture(
                                        ImageCapture.OutputFileOptions.Builder(temp).build(),
                                        ContextCompat.getMainExecutor(context),
                                        object : ImageCapture.OnImageSavedCallback {
                                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                                scope.launch {
                                                    val bmp = withContext(Dispatchers.IO) {
                                                        try {
                                                            val maxEdge = if (container.performanceProfile.isBudgetTier) 1200 else 1600
                                                            container.imageEngine.decodeSampledBitmap(temp.absolutePath, maxEdge)
                                                        } finally {
                                                            runCatching { temp.delete() }
                                                        }
                                                    }
                                                    if (bmp != null) processStaticBitmap(bmp)
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                runCatching { temp.delete() }
                                                statusNotice = exception.message ?: "Capture failed."
                                            }
                                        }
                                    )
                                },
                                shape = CircleShape,
                                color = Color.White,
                                modifier = Modifier
                                    .size(66.dp)
                                    .border(3.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                    .padding(4.dp)
                                    .testTag("cam_translate_snap")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Translate,
                                        contentDescription = "Snap and translate",
                                        tint = Color(0xFF10141E),
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }

                        // Pause / Resume live analysis
                        Surface(
                            onClick = { livePaused = !livePaused },
                            enabled = frozenBitmap == null,
                            shape = CircleShape,
                            color = if (livePaused) Color(0xFFF6B73C).copy(alpha = 0.9f) else Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("cam_translate_pause")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (livePaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = if (livePaused) "Resume live translation" else "Pause live translation",
                                    tint = if (livePaused) Color(0xFF10141E) else Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSourcePicker) {
        LanguagePickerDialog(
            title = "Translate From",
            selectedCode = sourceCode,
            includeAutoDetect = true,
            downloadedCodes = downloadedCodes,
            onDismiss = { showSourcePicker = false },
            onSelect = { sourceCode = it; showSourcePicker = false }
        )
    }
    if (showTargetPicker) {
        LanguagePickerDialog(
            title = "Translate To",
            selectedCode = targetCode,
            includeAutoDetect = false,
            downloadedCodes = downloadedCodes,
            onDismiss = { showTargetPicker = false },
            onSelect = { targetCode = it; showTargetPicker = false }
        )
    }
    if (showModelsDialog) {
        OfflineAiModelsDialog(
            container = container,
            onDismiss = { showModelsDialog = false },
            onModelsChanged = { scope.launch { refreshModelStatus() } },
            onMessage = { statusNotice = it }
        )
    }
}

@Composable
private fun TranslatedBlocksOverlay(
    blocks: List<TranslatedBlockItem>,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        blocks.forEach { item ->
            val xPx = (item.bounds.left * boxW).roundToInt().coerceIn(0, (boxW * 0.72f).roundToInt())
            val yPx = (item.bounds.top * boxH).roundToInt().coerceIn(0, (boxH * 0.88f).roundToInt())
            val estWidthDp = ((item.bounds.right - item.bounds.left) * maxWidth.value).coerceIn(72f, maxWidth.value - 12f).dp

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xD9101622),
                modifier = Modifier
                    .offset { IntOffset(xPx, yPx) }
                    .widthIn(min = 60.dp, max = estWidthDp.coerceAtLeast(110.dp))
                    .border(0.75.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
            ) {
                Text(
                    text = item.translated,
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
