package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.ui.components.DeloFolioLoader
import com.example.ui.components.DeloOrbitalSpinner
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.domain.model.DoodlePath
import com.example.domain.model.NormalizedPoint
import com.example.domain.model.PdfDocument
import com.example.domain.model.PdfPageStroke
import com.example.domain.model.PdfSignaturePlacement
import com.example.domain.model.PdfTextAnnotation
import com.example.domain.model.SavedSignature
import com.example.ui.components.PasswordPromptDialog
import com.example.engine.SecurityCryptoEngine
import com.example.ui.theme.LocalDeloPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class AnnotatorTool(val label: String, val icon: ImageVector) {
    PEN("Pen", Icons.Filled.Brush),
    HIGHLIGHTER("Highlight", Icons.Filled.BorderColor),
    TEXT("Text", Icons.Filled.TextFields),
    SIGNATURE("Sign", Icons.Filled.Draw),
    ERASER("Eraser", Icons.Filled.AutoFixNormal)
}

private val AnnotatorSwatches = listOf(
    0xFF1A1C1EL, 0xFFE53935L, 0xFF1A73E8L, 0xFF1E8E3EL,
    0xFFF29900L, 0xFF8E24AAL, 0xFF00897BL, 0xFFD81B60L,
    0xFF5E35B1L, 0xFF3949ABL, 0xFF6D4C41L, 0xFFFFFFFFL
)

private val HighlighterSwatches = listOf(
    0xFFFFEB3BL, 0xFF80DEAAL, 0xFFA5D6A7L, 0xFFFFAB91L, 0xFFCE93D8L
)

private sealed interface AnnotatorUndoOp {
    data class AddStroke(val item: PdfPageStroke) : AnnotatorUndoOp
    data class RemoveStroke(val item: PdfPageStroke) : AnnotatorUndoOp
    data class AddText(val item: PdfTextAnnotation) : AnnotatorUndoOp
    data class RemoveText(val item: PdfTextAnnotation) : AnnotatorUndoOp
    data class AddSig(val item: PdfSignaturePlacement) : AnnotatorUndoOp
    data class RemoveSig(val item: PdfSignaturePlacement) : AnnotatorUndoOp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfAnnotatorScreen(
    documentId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    initialToolName: String? = null
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val savedSignatures by container.pdfRepository.savedSignatures.collectAsStateWithLifecycle(emptyList())

    var doc by remember { mutableStateOf<PdfDocument?>(null) }
    var renderPath by remember { mutableStateOf<String?>(null) }
    var unlockedPassword by remember { mutableStateOf<String?>(null) }
    var needsPassword by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var tempUnlocked by remember { mutableStateOf<File?>(null) }

    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var activeTool by remember(initialToolName) {
        val parsed = initialToolName?.let { name ->
            AnnotatorTool.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }
        mutableStateOf(parsed ?: AnnotatorTool.PEN)
    }
    var penColor by remember { mutableLongStateOf(0xFFE53935L) }
    var highlightColor by remember { mutableLongStateOf(0xFFFFEB3BL) }
    var strokeWidthNorm by remember { mutableFloatStateOf(0.008f) }
    var penOpacity by remember { mutableFloatStateOf(1f) }

    val strokes = remember { mutableStateListOf<PdfPageStroke>() }
    val texts = remember { mutableStateListOf<PdfTextAnnotation>() }
    val sigPlacements = remember { mutableStateListOf<PdfSignaturePlacement>() }
    val undoStack = remember { mutableStateListOf<AnnotatorUndoOp>() }
    val redoStack = remember { mutableStateListOf<AnnotatorUndoOp>() }

    val activePoints = remember { ArrayList<NormalizedPoint>(64) }
    var activePointCount by remember { mutableIntStateOf(0) }
    val scratchPath = remember { androidx.compose.ui.graphics.Path() }
    val pageStrokes by remember(currentPage) {
        derivedStateOf { strokes.filter { it.pageIndex == currentPage } }
    }
    val pageTexts by remember(currentPage) {
        derivedStateOf { texts.filter { it.pageIndex == currentPage } }
    }
    val pageSigs by remember(currentPage) {
        derivedStateOf { sigPlacements.filter { it.pageIndex == currentPage } }
    }
    var editingTextDialog by remember { mutableStateOf<PdfTextAnnotation?>(null) }
    var showSignatureVaultSheet by remember { mutableStateOf(false) }
    var hasOpenedInitialSigSheet by remember { mutableStateOf(false) }
    var showSignaturePadDialog by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    val hasUnsavedChanges = strokes.isNotEmpty() || texts.isNotEmpty() || sigPlacements.isNotEmpty()

    fun requestBack() {
        when {
            isSaving -> Unit
            hasUnsavedChanges -> showDiscardDialog = true
            else -> onBack()
        }
    }

    BackHandler(enabled = hasUnsavedChanges || isSaving) {
        requestBack()
    }

    LaunchedEffect(documentId) {
        val loaded = container.pdfRepository.getById(documentId)
        if (loaded == null) {
            onBack()
            return@LaunchedEffect
        }
        doc = loaded
        currentPage = loaded.lastReadPage.coerceIn(0, (loaded.pageCount - 1).coerceAtLeast(0))
        if (loaded.isPasswordProtected) {
            needsPassword = true
        } else {
            val (pages, locked) = container.devicePdfScanner.inspectPdf(
                loaded.contentUri?.let { android.net.Uri.parse(it) },
                loaded.filePath
            )
            if (locked) needsPassword = true
            else {
                pageCount = pages
                renderPath = loaded.contentUri ?: loaded.filePath
            }
        }
    }

    LaunchedEffect(renderPath, initialToolName) {
        if (renderPath != null &&
            initialToolName.equals("SIGNATURE", ignoreCase = true) &&
            !hasOpenedInitialSigSheet
        ) {
            hasOpenedInitialSigSheet = true
            showSignatureVaultSheet = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val temp = tempUnlocked
            tempUnlocked = null
            if (temp != null) {
                container.pdfRenderCache.invalidateForDocument(temp.absolutePath)
                container.appScope.launch { SecurityCryptoEngine.secureDelete(temp) }
            }
        }
    }

    LaunchedEffect(renderPath, currentPage) {
        val path = renderPath ?: return@LaunchedEffect
        pageBitmap = container.pdfRenderCache.renderPage(path, currentPage, 1400, nightMode = false)
    }

    if (needsPassword && doc != null) {
        PasswordPromptDialog(
            title = "Unlock PDF to Edit",
            subtitle = "Enter the password for ${doc?.displayName}",
            errorMessage = passwordError,
            onDismiss = onBack,
            onConfirm = { pwd ->
                val d = doc ?: return@PasswordPromptDialog
                scope.launch {
                    container.pdfEditorEngine.verifyPasswordAndMaterializeUnlocked(d, pwd)
                        .onSuccess { file ->
                            val previous = tempUnlocked
                            tempUnlocked = file
                            if (previous != null) {
                                container.pdfRenderCache.invalidateForDocument(previous.absolutePath)
                                container.appScope.launch { SecurityCryptoEngine.secureDelete(previous) }
                            }
                            unlockedPassword = pwd
                            val (pages, _) = container.devicePdfScanner.inspectPdf(null, file.absolutePath)
                            if (pages > 0) {
                                pageCount = pages
                                renderPath = file.absolutePath
                                needsPassword = false
                                passwordError = null
                            } else {
                                passwordError = "Unable to read decrypted PDF."
                            }
                        }
                        .onFailure {
                            passwordError = "Incorrect password. Please try again."
                        }
                }
            }
        )
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        val op = undoStack.removeAt(undoStack.lastIndex)
        redoStack.add(op)
        when (op) {
            is AnnotatorUndoOp.AddStroke -> strokes.remove(op.item)
            is AnnotatorUndoOp.RemoveStroke -> strokes.add(op.item)
            is AnnotatorUndoOp.AddText -> texts.remove(op.item)
            is AnnotatorUndoOp.RemoveText -> texts.add(op.item)
            is AnnotatorUndoOp.AddSig -> sigPlacements.remove(op.item)
            is AnnotatorUndoOp.RemoveSig -> sigPlacements.add(op.item)
        }
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        val op = redoStack.removeAt(redoStack.lastIndex)
        undoStack.add(op)
        when (op) {
            is AnnotatorUndoOp.AddStroke -> strokes.add(op.item)
            is AnnotatorUndoOp.RemoveStroke -> strokes.remove(op.item)
            is AnnotatorUndoOp.AddText -> texts.add(op.item)
            is AnnotatorUndoOp.RemoveText -> texts.remove(op.item)
            is AnnotatorUndoOp.AddSig -> sigPlacements.add(op.item)
            is AnnotatorUndoOp.RemoveSig -> sigPlacements.remove(op.item)
        }
    }

    fun saveAnnotations(saveAsCopy: Boolean) {
        if (isSaving) return
        val targetDoc = doc ?: return
        isSaving = true
        scope.launch {
            container.pdfEditorEngine.burnAnnotations(
                doc = targetDoc,
                password = unlockedPassword,
                strokes = strokes.toList(),
                textAnnotations = texts.toList(),
                signatures = sigPlacements.toList(),
                saveAsCopy = saveAsCopy
            ).onSuccess { res ->
                container.pdfRenderCache.invalidateForDocument(targetDoc.filePath)
                targetDoc.contentUri?.let { container.pdfRenderCache.invalidateForDocument(it) }
                val savedDoc = if (saveAsCopy || res.filePath != targetDoc.filePath) {
                    container.pdfRepository.registerCreatedPdf(
                        filePath = res.filePath,
                        contentUri = res.contentUri,
                        displayName = res.displayName,
                        fileSizeBytes = res.fileSizeBytes,
                        pageCount = res.pageCount,
                        isPasswordProtected = res.isPasswordProtected
                    )
                } else {
                    container.pdfRepository.updateAfterEdit(
                        targetDoc.id,
                        res.isPasswordProtected,
                        res.fileSizeBytes,
                        res.pageCount
                    )
                    targetDoc
                }
                isSaving = false
                showSaveDialog = false
                onSaved(savedDoc.id)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                isSaving = false
                showSaveDialog = false
                snackbarHostState.showSnackbar(err.message ?: "Save failed.")
            }
        }
    }

    val palette = LocalDeloPalette.current
    val scheme = MaterialTheme.colorScheme
    val canvasDesk = palette.darkBgMid
    val chromeBg = palette.darkCardFill
    val chromeFg = scheme.onSurface
    val chromeMuted = scheme.onSurfaceVariant
    val activeSwatchRing = scheme.tertiary

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = canvasDesk,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Annotate  ${if (pageCount > 0) "${currentPage + 1}/$pageCount" else ""}",
                        color = chromeFg,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { requestBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = chromeFg)
                    }
                },
                actions = {
                    IconButton(onClick = { performUndo() }, enabled = undoStack.isNotEmpty()) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo",
                            tint = if (undoStack.isNotEmpty()) chromeFg else chromeMuted.copy(alpha = 0.45f)
                        )
                    }
                    IconButton(onClick = { performRedo() }, enabled = redoStack.isNotEmpty()) {
                        Icon(
                            Icons.AutoMirrored.Filled.Redo,
                            contentDescription = "Redo",
                            tint = if (redoStack.isNotEmpty()) chromeFg else chromeMuted.copy(alpha = 0.45f)
                        )
                    }
                    IconButton(
                        onClick = { showSaveDialog = true },
                        modifier = Modifier.testTag("annotator_save_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save PDF", tint = MaterialTheme.colorScheme.primary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = chromeBg)
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isLandscape = maxWidth > maxHeight

            val canvasWorkspace: @Composable (Modifier) -> Unit = { mod ->
                Box(
                    modifier = mod.padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = pageBitmap
                    if (bmp == null || bmp.isRecycled) {
                        DeloFolioLoader(size = 64.dp, label = "Loading page…")
                    } else {
                        var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
                        val aspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)

                        Box(
                            modifier = Modifier
                                .aspectRatio(aspect)
                                .fillMaxSize()
                                .onSizeChanged { canvasSize = it }
                                .background(Color.White)
                        ) {
                            val pageImage = remember(bmp) {
                                bmp.takeIf { !it.isRecycled }?.asImageBitmap()
                            }
                            if (pageImage != null) {
                                Image(
                                    bitmap = pageImage,
                                    contentDescription = "PDF page ${currentPage + 1}",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.FillBounds
                                )
                            }

                            // Vector Strokes & Highlighter Layer + Touch Handler
                            androidx.compose.foundation.Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(activeTool, currentPage, penColor, highlightColor, strokeWidthNorm, penOpacity) {
                                        if (activeTool == AnnotatorTool.TEXT) {
                                            detectTapGestures { offset ->
                                                val nx = (offset.x / size.width).coerceIn(0.05f, 0.7f)
                                                val ny = (offset.y / size.height).coerceIn(0.05f, 0.85f)
                                                editingTextDialog = PdfTextAnnotation(
                                                    id = UUID.randomUUID().toString(),
                                                    pageIndex = currentPage,
                                                    text = "",
                                                    xNorm = nx,
                                                    yNorm = ny,
                                                    colorArgb = penColor
                                                )
                                            }
                                        } else if (activeTool == AnnotatorTool.PEN ||
                                            activeTool == AnnotatorTool.HIGHLIGHTER ||
                                            activeTool == AnnotatorTool.ERASER
                                        ) {
                                            detectDragGestures(
                                                onDragStart = { start ->
                                                    val pt = NormalizedPoint(
                                                        (start.x / size.width).coerceIn(0f, 1f),
                                                        (start.y / size.height).coerceIn(0f, 1f)
                                                    )
                                                    if (activeTool == AnnotatorTool.ERASER) {
                                                        eraseNear(pt, currentPage, strokes, undoStack, redoStack)
                                                    } else {
                                                        activePoints.clear()
                                                        activePoints.add(pt)
                                                        activePointCount = 1
                                                    }
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    val p = change.position
                                                    val pt = NormalizedPoint(
                                                        (p.x / size.width).coerceIn(0f, 1f),
                                                        (p.y / size.height).coerceIn(0f, 1f)
                                                    )
                                                    if (activeTool == AnnotatorTool.ERASER) {
                                                        eraseNear(pt, currentPage, strokes, undoStack, redoStack)
                                                    } else {
                                                        activePoints.add(pt)
                                                        activePointCount = activePoints.size
                                                    }
                                                },
                                                onDragEnd = {
                                                    if (activePoints.isNotEmpty() && activeTool != AnnotatorTool.ERASER) {
                                                        val isHighlight = activeTool == AnnotatorTool.HIGHLIGHTER
                                                        val d = DoodlePath(
                                                            points = activePoints.toList(),
                                                            colorArgb = if (isHighlight) highlightColor else penColor,
                                                            strokeWidthNorm = if (isHighlight) strokeWidthNorm * 3.2f else strokeWidthNorm,
                                                            alpha = if (isHighlight) 0.38f else penOpacity,
                                                            isHighlighter = isHighlight
                                                        )
                                                        val entry = PdfPageStroke(
                                                            id = UUID.randomUUID().toString(),
                                                            pageIndex = currentPage,
                                                            stroke = d
                                                        )
                                                        strokes.add(entry)
                                                        undoStack.add(AnnotatorUndoOp.AddStroke(entry))
                                                        redoStack.clear()
                                                    }
                                                    activePoints.clear()
                                                    activePointCount = 0
                                                },
                                                onDragCancel = {
                                                    activePoints.clear()
                                                    activePointCount = 0
                                                }
                                            )
                                        }
                                    }
                            ) {
                                for (entry in pageStrokes) {
                                    drawDoodleInCanvas(entry.stroke, scratchPath)
                                }
                                if (activePointCount > 0 && activePoints.isNotEmpty()) {
                                    val isHighlight = activeTool == AnnotatorTool.HIGHLIGHTER
                                    drawDoodlePointsInCanvas(
                                        points = activePoints,
                                        colorArgb = if (isHighlight) highlightColor else penColor,
                                        strokeWidthNorm = if (isHighlight) strokeWidthNorm * 3.2f else strokeWidthNorm,
                                        alpha = if (isHighlight) 0.38f else penOpacity,
                                        scratchPath = scratchPath
                                    )
                                }
                            }

                            // Draggable Text Annotations
                            pageTexts.forEach { txt ->
                                val xPx = (txt.xNorm * canvasSize.width).roundToInt()
                                val yPx = (txt.yNorm * canvasSize.height).roundToInt()
                                val borderAccent = MaterialTheme.colorScheme.primary
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(xPx, yPx) }
                                        .background(
                                            color = txt.backgroundArgb?.let { Color(it) } ?: Color.Transparent,
                                            shape = RoundedCornerShape(4.dp)
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = borderAccent.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(4.dp)
                                        )
                                        .pointerInput(txt.id) {
                                            detectDragGestures { change, drag ->
                                                change.consume()
                                                if (canvasSize.width <= 0 || canvasSize.height <= 0) return@detectDragGestures
                                                val idx = texts.indexOfFirst { it.id == txt.id }
                                                if (idx >= 0) {
                                                    val cur = texts[idx]
                                                    texts[idx] = cur.copy(
                                                        xNorm = (cur.xNorm + drag.x / canvasSize.width).coerceIn(0f, 0.85f),
                                                        yNorm = (cur.yNorm + drag.y / canvasSize.height).coerceIn(0f, 0.9f)
                                                    )
                                                }
                                            }
                                        }
                                        .clickable {
                                            if (activeTool == AnnotatorTool.ERASER) {
                                                texts.remove(txt)
                                                undoStack.add(AnnotatorUndoOp.RemoveText(txt))
                                                redoStack.clear()
                                            } else {
                                                editingTextDialog = txt
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = txt.text,
                                        color = Color(txt.colorArgb),
                                        fontSize = txt.fontSizeSp.sp,
                                        fontWeight = if (txt.isBold) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (txt.isItalic) FontStyle.Italic else FontStyle.Normal
                                    )
                                }
                            }

                            // Draggable Signature Placements
                            val densityPx = androidx.compose.ui.platform.LocalDensity.current.density
                            val sigBorderColor = MaterialTheme.colorScheme.primary
                            pageSigs.forEach { sig ->
                                androidx.compose.runtime.key(sig.id) {
                                    val sigBmp by androidx.compose.runtime.produceState<Bitmap?>(initialValue = null, sig.imagePath) {
                                        value = withContext(Dispatchers.IO) {
                                            SecurityCryptoEngine.decodeProtectedBitmap(sig.imagePath)
                                        }
                                    }
                                    val loadedSigBmp = sigBmp
                                    if (loadedSigBmp != null && !loadedSigBmp.isRecycled) {
                                        val xPx = (sig.xNorm * canvasSize.width).roundToInt()
                                        val yPx = (sig.yNorm * canvasSize.height).roundToInt()
                                        val wDp = ((sig.widthNorm * canvasSize.width) / densityPx).dp
                                        val hDp = ((sig.heightNorm * canvasSize.height) / densityPx).dp

                                        Box(
                                            modifier = Modifier
                                                .offset { IntOffset(xPx, yPx) }
                                                .size(width = wDp.coerceAtLeast(60.dp), height = hDp.coerceAtLeast(32.dp))
                                                .border(1.dp, sigBorderColor.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                                .pointerInput(sig.id) {
                                                    detectDragGestures { change, drag ->
                                                        change.consume()
                                                        if (canvasSize.width <= 0 || canvasSize.height <= 0) return@detectDragGestures
                                                        val idx = sigPlacements.indexOfFirst { it.id == sig.id }
                                                        if (idx >= 0) {
                                                            val cur = sigPlacements[idx]
                                                            sigPlacements[idx] = cur.copy(
                                                                xNorm = (cur.xNorm + drag.x / canvasSize.width).coerceIn(0f, 1f - cur.widthNorm),
                                                                yNorm = (cur.yNorm + drag.y / canvasSize.height).coerceIn(0f, 1f - cur.heightNorm)
                                                            )
                                                        }
                                                    }
                                                }
                                                .clickable {
                                                    if (activeTool == AnnotatorTool.ERASER) {
                                                        sigPlacements.remove(sig)
                                                        undoStack.add(AnnotatorUndoOp.RemoveSig(sig))
                                                        redoStack.clear()
                                                    }
                                                }
                                        ) {
                                            val sigImage = remember(loadedSigBmp) {
                                                loadedSigBmp.takeIf { !it.isRecycled }?.asImageBitmap()
                                            }
                                            if (sigImage != null) {
                                                Image(
                                                    bitmap = sigImage,
                                                    contentDescription = "Placed signature",
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Fit
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Floating Page Nav Buttons
                    if (pageCount > 1) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = chromeBg.copy(alpha = 0.94f),
                                shadowElevation = 0.dp,
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { if (currentPage > 0) currentPage-- },
                                        enabled = currentPage > 0
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.NavigateBefore,
                                            contentDescription = "Prev page",
                                            tint = if (currentPage > 0) chromeFg else chromeMuted.copy(alpha = 0.45f)
                                        )
                                    }
                                    Text(
                                        text = "${currentPage + 1} / $pageCount",
                                        color = chromeFg,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    IconButton(
                                        onClick = { if (currentPage < pageCount - 1) currentPage++ },
                                        enabled = currentPage < pageCount - 1
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.NavigateNext,
                                            contentDescription = "Next page",
                                            tint = if (currentPage < pageCount - 1) chromeFg else chromeMuted.copy(alpha = 0.45f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val toolsDeck: @Composable (Modifier) -> Unit = { mod ->
                Surface(
                    color = chromeBg,
                    contentColor = chromeFg,
                    shadowElevation = 0.dp,
                    modifier = mod
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AnnotatorTool.entries.forEach { tool ->
                                FilterChip(
                                    selected = activeTool == tool,
                                    onClick = {
                                        activeTool = tool
                                        if (tool == AnnotatorTool.SIGNATURE) {
                                            showSignatureVaultSheet = true
                                        }
                                    },
                                    leadingIcon = { Icon(tool.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(tool.label) }
                                )
                            }
                        }

                        when (activeTool) {
                            AnnotatorTool.PEN -> {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AnnotatorSwatches.forEach { argb ->
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb))
                                                .border(
                                                    width = if (penColor == argb) 3.dp else 1.dp,
                                                    color = if (penColor == argb) activeSwatchRing else MaterialTheme.colorScheme.outline,
                                                    shape = CircleShape
                                                )
                                                .clickable { penColor = argb }
                                        )
                                    }
                                }
                                Text("Stroke Width & Opacity", color = chromeFg, style = MaterialTheme.typography.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Slider(
                                        value = strokeWidthNorm,
                                        onValueChange = { strokeWidthNorm = it },
                                        valueRange = 0.003f..0.025f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Slider(
                                        value = penOpacity,
                                        onValueChange = { penOpacity = it },
                                        valueRange = 0.2f..1f,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            AnnotatorTool.HIGHLIGHTER -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    HighlighterSwatches.forEach { argb ->
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb))
                                                .border(
                                                    width = if (highlightColor == argb) 3.dp else 1.dp,
                                                    color = if (highlightColor == argb) activeSwatchRing else MaterialTheme.colorScheme.outline,
                                                    shape = CircleShape
                                                )
                                                .clickable { highlightColor = argb }
                                        )
                                    }
                                }
                            }
                            AnnotatorTool.TEXT -> {
                                Text(
                                    text = "Tap anywhere on the PDF page to add a text box. Drag existing boxes to reposition.",
                                    color = chromeMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            AnnotatorTool.SIGNATURE -> {
                                Button(
                                    onClick = { showSignatureVaultSheet = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Open Signature Vault / Draw New")
                                }
                            }
                            AnnotatorTool.ERASER -> {
                                Text(
                                    text = "Drag across strokes or tap text/signatures to erase them.",
                                    color = chromeMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(modifier = Modifier.fillMaxSize()) {
                    canvasWorkspace(Modifier.weight(1.4f).fillMaxHeight())
                    toolsDeck(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    canvasWorkspace(Modifier.weight(1f).fillMaxWidth())
                    toolsDeck(Modifier.fillMaxWidth())
                }
            }
        }
    }

    // Text Annotation Edit Dialog
    editingTextDialog?.let { target ->
        var textValue by remember(target.id) { mutableStateOf(target.text) }
        var bold by remember(target.id) { mutableStateOf(target.isBold) }
        var italic by remember(target.id) { mutableStateOf(target.isItalic) }
        var fontSize by remember(target.id) { mutableFloatStateOf(target.fontSizeSp) }
        var whiteBg by remember(target.id) { mutableStateOf(target.backgroundArgb != null) }

        AlertDialog(
            onDismissRequest = { editingTextDialog = null },
            title = { Text("Text Annotation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = textValue,
                        onValueChange = { textValue = it },
                        label = { Text("Enter text") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = bold,
                            onClick = { bold = !bold },
                            leadingIcon = { Icon(Icons.Filled.FormatBold, contentDescription = null) },
                            label = { Text("Bold") }
                        )
                        FilterChip(
                            selected = italic,
                            onClick = { italic = !italic },
                            leadingIcon = { Icon(Icons.Filled.FormatItalic, contentDescription = null) },
                            label = { Text("Italic") }
                        )
                    }
                    Text("Size: ${fontSize.toInt()}sp", style = MaterialTheme.typography.labelSmall)
                    Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 10f..32f)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Opaque White Fill")
                        Switch(checked = whiteBg, onCheckedChange = { whiteBg = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val updated = target.copy(
                            text = textValue,
                            isBold = bold,
                            isItalic = italic,
                            fontSizeSp = fontSize,
                            backgroundArgb = if (whiteBg) 0xFFFFFFFFL else null
                        )
                        val existingIdx = texts.indexOfFirst { it.id == target.id }
                        if (existingIdx >= 0) {
                            texts[existingIdx] = updated
                        } else if (updated.text.isNotBlank()) {
                            texts.add(updated)
                            undoStack.add(AnnotatorUndoOp.AddText(updated))
                            redoStack.clear()
                        }
                        editingTextDialog = null
                    },
                    enabled = textValue.isNotBlank()
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (texts.any { it.id == target.id }) {
                        TextButton(
                            onClick = {
                                texts.remove(target)
                                undoStack.add(AnnotatorUndoOp.RemoveText(target))
                                redoStack.clear()
                                editingTextDialog = null
                            }
                        ) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = { editingTextDialog = null }) { Text("Cancel") }
                }
            }
        )
    }

    // Saved Signatures Vault Bottom Sheet
    if (showSignatureVaultSheet) {
        val vaultSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSignatureVaultSheet = false },
            sheetState = vaultSheetState,
            containerColor = palette.darkCardFill,
            contentColor = scheme.onSurface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = scheme.onSurfaceVariant.copy(alpha = 0.42f)) },
            modifier = Modifier.statusBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Signature Vault", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = {
                        showSignatureVaultSheet = false
                        showSignaturePadDialog = true
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Draw New")
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                if (savedSignatures.isEmpty()) {
                    Text(
                        text = "No saved signatures yet. Draw your signature once and reuse it across any PDF.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    savedSignatures.forEach { sig ->
                        val sigBmp by androidx.compose.runtime.produceState<Bitmap?>(initialValue = null, sig.filePath) {
                            value = withContext(Dispatchers.IO) {
                                SecurityCryptoEngine.decodeProtectedBitmap(sig.filePath)
                            }
                        }
                        val loadedVaultBmp = sigBmp
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val placement = PdfSignaturePlacement(
                                        id = UUID.randomUUID().toString(),
                                        pageIndex = currentPage,
                                        imagePath = sig.filePath,
                                        xNorm = 0.35f,
                                        yNorm = 0.65f
                                    )
                                    sigPlacements.add(placement)
                                    undoStack.add(AnnotatorUndoOp.AddSig(placement))
                                    redoStack.clear()
                                    showSignatureVaultSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val vaultImage = remember(loadedVaultBmp) {
                                    loadedVaultBmp?.takeIf { !it.isRecycled }?.asImageBitmap()
                                }
                                if (vaultImage != null) {
                                    Image(
                                        bitmap = vaultImage,
                                        contentDescription = sig.name,
                                        modifier = Modifier
                                            .size(width = 110.dp, height = 48.dp)
                                            .background(Color.White, RoundedCornerShape(6.dp))
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(sig.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    scope.launch { container.pdfRepository.deleteSignature(sig) }
                                }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete signature")
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    // Digital Signature Drawing Pad Dialog
    if (showSignaturePadDialog) {
        SignaturePadDialog(
            container = container,
            onDismiss = { showSignaturePadDialog = false },
            onSignatureCreated = { savedSig ->
                val placement = PdfSignaturePlacement(
                    id = UUID.randomUUID().toString(),
                    pageIndex = currentPage,
                    imagePath = savedSig.filePath,
                    xNorm = 0.35f,
                    yNorm = 0.65f
                )
                sigPlacements.add(placement)
                undoStack.add(AnnotatorUndoOp.AddSig(placement))
                redoStack.clear()
                showSignaturePadDialog = false
            }
        )
    }

    // Save vs Save as Copy Dialog
    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSaving) showSaveDialog = false },
            title = { Text("Save Annotated PDF") },
            text = {
                if (isSaving) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DeloOrbitalSpinner(size = 24.dp)
                        Text("Saving your changes…")
                    }
                } else {
                    Text("Update this file directly, or save a new copy in Documents/DeloCraft/?")
                }
            },
            confirmButton = {
                Button(onClick = { saveAnnotations(saveAsCopy = true) }, enabled = !isSaving) {
                    Text("Save as Copy")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { showSaveDialog = false }, enabled = !isSaving) {
                        Text("Cancel")
                    }
                    OutlinedButton(onClick = { saveAnnotations(saveAsCopy = false) }, enabled = !isSaving) {
                        Text("Overwrite")
                    }
                }
            }
        )
    }

    // Discard Unsaved Annotations Confirmation
    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard changes?") },
            text = { Text("Your edits haven't been saved yet.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    }
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Keep Editing")
                }
            }
        )
    }
}

@Composable
private fun SignaturePadDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onSignatureCreated: (SavedSignature) -> Unit
) {
    val scope = rememberCoroutineScope()
    val inkColors = listOf(0xFF1A1C1EL, 0xFF1565C0L, 0xFFE53935L)
    var inkColor by remember { mutableLongStateOf(inkColors.first()) }
    var sigName by remember { mutableStateOf("Signature_${System.currentTimeMillis() % 10000}") }
    val strokes = remember { mutableStateListOf<List<NormalizedPoint>>() }
    var currentStroke by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var isSavingSig by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = sigName,
                    onValueChange = { sigName = it },
                    label = { Text("Signature label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    inkColors.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { inkColor = argb },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (inkColor == argb) 3.dp else 1.dp,
                                        color = if (inkColor == argb) MaterialTheme.colorScheme.primary else Color.Gray,
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = { strokes.clear() }) { Text("Clear") }
                }
                androidx.compose.foundation.Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, Color.LightGray, RoundedCornerShape(10.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    currentStroke = listOf(
                                        NormalizedPoint(
                                            (pos.x / size.width).coerceIn(0f, 1f),
                                            (pos.y / size.height).coerceIn(0f, 1f)
                                        )
                                    )
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val p = change.position
                                    currentStroke = currentStroke + NormalizedPoint(
                                        (p.x / size.width).coerceIn(0f, 1f),
                                        (p.y / size.height).coerceIn(0f, 1f)
                                    )
                                },
                                onDragEnd = {
                                    if (currentStroke.isNotEmpty()) strokes.add(currentStroke)
                                    currentStroke = emptyList()
                                },
                                onDragCancel = { currentStroke = emptyList() }
                            )
                        }
                ) {
                    val all = strokes + listOfNotNull(currentStroke.takeIf { it.isNotEmpty() })
                    for (pts in all) {
                        if (pts.size < 2) continue
                        val p = androidx.compose.ui.graphics.Path().apply {
                            moveTo(pts[0].x * size.width, pts[0].y * size.height)
                            for (i in 1 until pts.size) {
                                lineTo(pts[i].x * size.width, pts[i].y * size.height)
                            }
                        }
                        drawPath(
                            path = p,
                            color = Color(inkColor),
                            style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isSavingSig || strokes.isEmpty()) return@Button
                    isSavingSig = true
                    scope.launch {
                        val savedFile = File(container.storageHelper.signaturesDir, "sig_${UUID.randomUUID()}.sigenc")
                        val savedOk = withContext(Dispatchers.IO) {
                            val w = 720
                            val h = 280
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            var pngBytes: ByteArray? = null
                            try {
                                val canvas = Canvas(bmp)
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = inkColor.toInt()
                                    style = Paint.Style.STROKE
                                    strokeWidth = 9f
                                    strokeCap = Paint.Cap.ROUND
                                    strokeJoin = Paint.Join.ROUND
                                }
                                for (pts in strokes) {
                                    if (pts.size < 2) continue
                                    val path = Path()
                                    path.moveTo(pts[0].x * w, pts[0].y * h)
                                    for (i in 1 until pts.size) {
                                        path.lineTo(pts[i].x * w, pts[i].y * h)
                                    }
                                    canvas.drawPath(path, paint)
                                }
                                runCatching {
                                    val baos = ByteArrayOutputStream()
                                    bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                                    pngBytes = baos.toByteArray()
                                    val payload = pngBytes ?: return@runCatching false
                                    SecurityCryptoEngine.writeEncryptedFile(savedFile, payload) &&
                                        savedFile.exists() && savedFile.length() > 0L
                                }.getOrDefault(false)
                            } finally {
                                pngBytes?.fill(0)
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                        if (savedOk) {
                            val sig = container.pdfRepository.saveSignatureBitmapFile(
                                name = sigName.ifBlank { "My Signature" },
                                file = savedFile
                            )
                            onSignatureCreated(sig)
                        } else {
                            withContext(Dispatchers.IO) { SecurityCryptoEngine.secureDelete(savedFile) }
                            isSavingSig = false
                        }
                    }
                },
                enabled = strokes.isNotEmpty() && !isSavingSig
            ) {
                Text(if (isSavingSig) "Saving…" else "Save & Use")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDoodleInCanvas(
    d: DoodlePath,
    scratchPath: androidx.compose.ui.graphics.Path
) {
    drawDoodlePointsInCanvas(
        points = d.points,
        colorArgb = d.colorArgb,
        strokeWidthNorm = d.strokeWidthNorm,
        alpha = d.alpha,
        scratchPath = scratchPath
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDoodlePointsInCanvas(
    points: List<NormalizedPoint>,
    colorArgb: Long,
    strokeWidthNorm: Float,
    alpha: Float,
    scratchPath: androidx.compose.ui.graphics.Path
) {
    val count = points.size
    if (count == 0) return
    val strokeW = (strokeWidthNorm * min(size.width, size.height)).coerceAtLeast(2f)
    val color = Color(colorArgb).copy(alpha = alpha)
    if (count == 1) {
        drawCircle(color, strokeW / 2f, Offset(points[0].x * size.width, points[0].y * size.height))
        return
    }
    scratchPath.rewind()
    val w = size.width
    val h = size.height
    scratchPath.moveTo(points[0].x * w, points[0].y * h)
    for (i in 1 until count) {
        val prev = points[i - 1]
        val curr = points[i]
        val mx = ((prev.x + curr.x) * 0.5f) * w
        val my = ((prev.y + curr.y) * 0.5f) * h
        scratchPath.quadraticTo(prev.x * w, prev.y * h, mx, my)
    }
    val last = points[count - 1]
    scratchPath.lineTo(last.x * w, last.y * h)
    drawPath(
        path = scratchPath,
        color = color,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun eraseNear(
    pt: NormalizedPoint,
    pageIndex: Int,
    strokes: MutableList<PdfPageStroke>,
    undoStack: MutableList<AnnotatorUndoOp>,
    redoStack: MutableList<AnnotatorUndoOp>
) {
    val thresholdSq = 0.045f * 0.045f
    val hit = strokes.firstOrNull { entry ->
        if (entry.pageIndex != pageIndex) return@firstOrNull false
        val pts = entry.stroke.points
        var found = false
        for (i in 0 until pts.size) {
            val dx = pts[i].x - pt.x
            val dy = pts[i].y - pt.y
            if (dx * dx + dy * dy < thresholdSq) {
                found = true
                break
            }
        }
        found
    }
    if (hit != null) {
        strokes.remove(hit)
        undoStack.add(AnnotatorUndoOp.RemoveStroke(hit))
        redoStack.clear()
    }
}
