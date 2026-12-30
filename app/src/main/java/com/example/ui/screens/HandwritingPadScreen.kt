package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloMotionProfile
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.AppContainer
import com.example.engine.DigitalInkEngine
import com.example.engine.InkStrokeData
import com.example.engine.InkStrokePoint
import com.example.ui.components.DeloOrbitalSpinner
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.OfflineAiModelsDialog
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloSuccess
import com.example.ui.theme.LocalDeloDarkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Offline On-Device Digital Ink / Handwriting Recognition pad powered by
 * Google ML Kit (`com.google.mlkit:digital-ink-recognition`).
 *
 * Features:
 * - Low-latency smooth touch/stylus drawing canvas with subtle ruled guide lines
 * - Undo, Redo, Clear, and pen thickness options
 * - Auto-Recognize (debounced after lifting finger) + manual Recognize trigger
 * - Alternative candidate chips to swap top guess with one tap
 * - Append recognized lines into an editable note
 * - One-tap Translate Note (handoff to OfflineTranslationEngine), Copy, Share, and Save as PDF
 *   (optionally including your handwritten sketch image!)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandwritingPadScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenReader: (Long) -> Unit,
    onTranslateText: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isDark = LocalDeloDarkTheme.current

    val strokes = remember { mutableStateListOf<InkStrokeData>() }
    val redoStack = remember { mutableStateListOf<InkStrokeData>() }
    var activeStrokePoints by remember { mutableStateOf<List<InkStrokePoint>>(emptyList()) }
    var strokeWidthPx by remember { mutableFloatStateOf(7f) }
    var canvasWidthPx by remember { mutableFloatStateOf(800f) }
    var canvasHeightPx by remember { mutableFloatStateOf(400f) }
    var strokeRevision by remember { mutableStateOf(0) }

    var selectedLangTag by remember { mutableStateOf("en-US") }
    var downloadedTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showLangPicker by remember { mutableStateOf(false) }
    var showModelsDialog by remember { mutableStateOf(false) }
    var autoRecognize by remember { mutableStateOf(true) }
    var includeSketchInPdf by remember { mutableStateOf(true) }

    var isRecognizing by remember { mutableStateOf(false) }
    var isSavingPdf by remember { mutableStateOf(false) }
    var recognizedCandidate by remember { mutableStateOf("") }
    var alternatives by remember { mutableStateOf<List<String>>(emptyList()) }
    var noteBuffer by remember { mutableStateOf("") }
    var noteTitle by remember { mutableStateOf("Handwritten Note") }

    suspend fun refreshDownloaded() {
        downloadedTags = container.digitalInkEngine.getDownloadedModelTags()
    }

    LaunchedEffect(Unit) { refreshDownloaded() }

    fun runRecognize(silentIfEmpty: Boolean = false) {
        if (strokes.isEmpty()) {
            if (!silentIfEmpty) {
                scope.launch { snackbarHostState.showSnackbar("Write something on the pad first.") }
            }
            return
        }
        if (isRecognizing) return
        val snapshot = strokes.toList()
        isRecognizing = true
        scope.launch {
            try {
                container.digitalInkEngine.recognize(
                    strokes = snapshot,
                    languageTag = selectedLangTag,
                    writingWidthPx = canvasWidthPx,
                    writingHeightPx = canvasHeightPx,
                    preContextText = noteBuffer
                ).onSuccess { res ->
                    recognizedCandidate = res.topText
                    alternatives = res.alternatives
                    refreshDownloaded()
                    if (res.topText.isEmpty() && !silentIfEmpty) {
                        snackbarHostState.showSnackbar("Couldn't recognize text—try writing slightly larger.")
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    snackbarHostState.showSnackbar(
                        err.message ?: "Download the ~15 MB handwriting pack online once."
                    )
                }
            } finally {
                isRecognizing = false
            }
        }
    }

    // Debounced auto-recognition 750ms after lifting finger (only when pack is already cached
    // to prevent surprise downloads mid-stroke on budget devices!)
    LaunchedEffect(strokeRevision, autoRecognize, selectedLangTag, downloadedTags) {
        if (!autoRecognize || strokeRevision == 0 || strokes.isEmpty()) return@LaunchedEffect
        if (selectedLangTag !in downloadedTags) return@LaunchedEffect
        delay(750L)
        runRecognize(silentIfEmpty = true)
    }

    LiquidGlassBackdrop {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Handwriting Pad",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Offline ML Kit Digital Ink",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("ink_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showModelsDialog = true },
                            modifier = Modifier.testTag("ink_manage_models_button")
                        ) {
                            Icon(Icons.Filled.Storage, contentDescription = "Manage offline packs")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                val adaptive = rememberDeloAdaptiveLayout(maxWidth, maxHeight)
                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = adaptive.overscanHorizontalPadding, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Language selector + Auto-recognize row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val isPackReady = selectedLangTag in downloadedTags
                        FilterChip(
                            selected = true,
                            onClick = { showLangPicker = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isPackReady) Icons.Filled.CheckCircle else Icons.Filled.CloudDownload,
                                    contentDescription = null,
                                    tint = if (isPackReady) DeloSuccess else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = DigitalInkEngine.languageLabel(selectedLangTag),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("ink_language_chip")
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Auto",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Switch(
                                checked = autoRecognize,
                                onCheckedChange = { autoRecognize = it }
                            )
                        }
                    }

                    // Interactive Writing Pad
                    val padBg = if (isDark) Color(0xFF171B24) else Color(0xFFFFFDF8)
                    val guideColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFD5DCE8)
                    val inkColor = if (isDark) Color(0xFFF3F6FC) else Color(0xFF181D28)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(padBg)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(18.dp)
                            )
                            .onSizeChanged { sz ->
                                canvasWidthPx = sz.width.toFloat().coerceAtLeast(1f)
                                canvasHeightPx = sz.height.toFloat().coerceAtLeast(1f)
                            }
                            .pointerInput(strokeWidthPx) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    val startPt = InkStrokePoint(
                                        x = down.position.x,
                                        y = down.position.y,
                                        timeMs = System.currentTimeMillis()
                                    )
                                    val localPts = mutableListOf(startPt)
                                    activeStrokePoints = localPts.toList()

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        val pt = InkStrokePoint(
                                            x = change.position.x,
                                            y = change.position.y,
                                            timeMs = System.currentTimeMillis()
                                        )
                                        localPts.add(pt)
                                        activeStrokePoints = localPts.toList()
                                        change.consume()
                                    }
                                    if (localPts.isNotEmpty()) {
                                        strokes.add(InkStrokeData(localPts.toList(), strokeWidthPx))
                                        redoStack.clear()
                                        activeStrokePoints = emptyList()
                                        strokeRevision++
                                    }
                                }
                            }
                            .testTag("ink_drawing_canvas")
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            // Subtle ruled notebook lines
                            val lineStep = 44.dp.toPx()
                            var y = lineStep
                            while (y < size.height) {
                                drawLine(
                                    color = guideColor,
                                    start = Offset(16.dp.toPx(), y),
                                    end = Offset(size.width - 16.dp.toPx(), y),
                                    strokeWidth = 1.dp.toPx()
                                )
                                y += lineStep
                            }

                            fun drawStroke(points: List<InkStrokePoint>, width: Float) {
                                if (points.isEmpty()) return
                                if (points.size == 1) {
                                    drawCircle(
                                        color = inkColor,
                                        radius = width * 0.5f,
                                        center = Offset(points.first().x, points.first().y)
                                    )
                                    return
                                }
                                val path = Path()
                                points.forEachIndexed { idx, p ->
                                    if (idx == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                                }
                                drawPath(
                                    path = path,
                                    color = inkColor,
                                    style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }

                            strokes.forEach { s -> drawStroke(s.points, s.strokeWidthPx) }
                            if (activeStrokePoints.isNotEmpty()) {
                                drawStroke(activeStrokePoints, strokeWidthPx)
                            }
                        }

                        if (strokes.isEmpty() && activeStrokePoints.isEmpty()) {
                            Text(
                                text = "Write here with your finger or stylus…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }

                    // Canvas Toolbar: Pen widths | Undo / Redo / Clear | Recognize
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf(5f to "S", 8f to "M", 12f to "L").forEach { (w, label) ->
                                val sel = strokeWidthPx == w
                                Surface(
                                    onClick = { strokeWidthPx = w },
                                    shape = CircleShape,
                                    color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.size(48.dp).padding(6.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = strokes.isNotEmpty(),
                                onClick = {
                                    val last = strokes.removeAt(strokes.lastIndex)
                                    redoStack.add(last)
                                    strokeRevision++
                                },
                                modifier = Modifier.testTag("ink_undo_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo stroke")
                            }
                            IconButton(
                                enabled = redoStack.isNotEmpty(),
                                onClick = {
                                    val restored = redoStack.removeAt(redoStack.lastIndex)
                                    strokes.add(restored)
                                    strokeRevision++
                                },
                                modifier = Modifier.testTag("ink_redo_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo stroke")
                            }
                            IconButton(
                                enabled = strokes.isNotEmpty(),
                                onClick = {
                                    strokes.clear()
                                    redoStack.clear()
                                    recognizedCandidate = ""
                                    alternatives = emptyList()
                                },
                                modifier = Modifier.testTag("ink_clear_button")
                            ) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear pad")
                            }
                        }
                    }

                    Button(
                        onClick = { runRecognize(silentIfEmpty = false) },
                        enabled = strokes.isNotEmpty() && !isRecognizing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("ink_recognize_button")
                    ) {
                        if (isRecognizing) {
                            DeloOrbitalSpinner(size = 18.dp, strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Recognizing…")
                        } else {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (selectedLangTag in downloadedTags) "Convert Handwriting to Text"
                                else "Download Pack (~15 MB) & Recognize"
                            )
                        }
                    }

                    // Top Guess & Alternatives Strip
                    val motion = LocalDeloMotionProfile.current
                    AnimatedVisibility(
                        visible = recognizedCandidate.isNotBlank(),
                        enter = DeloMotion.revealExpand(motion),
                        exit = DeloMotion.revealCollapse(motion)
                    ) {
                        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Recognized",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        AnimatedContent(
                                            targetState = recognizedCandidate,
                                            transitionSpec = { DeloMotion.fadeThroughSpec(motion) },
                                            label = "ink_candidate_text"
                                        ) { candidateText ->
                                            Text(
                                                text = candidateText,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.testTag("ink_recognized_preview")
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            noteBuffer = if (noteBuffer.isBlank()) recognizedCandidate
                                            else "${noteBuffer.trimEnd()} $recognizedCandidate"
                                            strokes.clear()
                                            redoStack.clear()
                                            recognizedCandidate = ""
                                            alternatives = emptyList()
                                        },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("ink_append_button")
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Append")
                                    }
                                }

                                if (alternatives.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        alternatives.forEach { alt ->
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    val prev = recognizedCandidate
                                                    recognizedCandidate = alt
                                                    alternatives = listOf(prev) + alternatives.filter { it != alt }
                                                },
                                                label = { Text(alt) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Editable Typed Note Buffer + Export
                    OutlinedTextField(
                        value = noteTitle,
                        onValueChange = { noteTitle = it },
                        singleLine = true,
                        label = { Text("Note Title") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = noteBuffer,
                        onValueChange = { noteBuffer = it },
                        minLines = 3,
                        maxLines = 8,
                        label = { Text("Typed Note") },
                        placeholder = { Text("Tap Append above or edit your text here…") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ink_note_buffer")
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { includeSketchInPdf = !includeSketchInPdf }
                    ) {
                        Checkbox(
                            checked = includeSketchInPdf,
                            onCheckedChange = { includeSketchInPdf = it }
                        )
                        Text(
                            text = "Include current handwritten sketch in saved PDF",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    val exportText = noteBuffer.ifBlank { recognizedCandidate }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = exportText.isNotBlank(),
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Handwriting note", exportText))
                                scope.launch { snackbarHostState.showSnackbar("Copied note text.") }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            enabled = exportText.isNotBlank(),
                            onClick = { onTranslateText(exportText) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ink_translate_button")
                        ) {
                            Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Translate")
                        }
                        OutlinedButton(
                            enabled = exportText.isNotBlank(),
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, noteTitle)
                                    putExtra(Intent.EXTRA_TEXT, exportText)
                                }
                                runCatching { context.startActivity(Intent.createChooser(intent, "Share note")) }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share")
                        }
                    }

                    Button(
                        enabled = !isSavingPdf && (exportText.isNotBlank() || (includeSketchInPdf && strokes.isNotEmpty())),
                        onClick = {
                            if (isSavingPdf) return@Button
                            isSavingPdf = true
                            val sketchSnapshot = strokes.toList()
                            scope.launch {
                                try {
                                    container.digitalInkEngine.saveHandwritingNoteAsPdf(
                                        title = noteTitle,
                                        recognizedText = exportText,
                                        strokes = sketchSnapshot,
                                        canvasWidthPx = canvasWidthPx,
                                        canvasHeightPx = canvasHeightPx,
                                        includeSketchImage = includeSketchInPdf
                                    ).onSuccess { pdf ->
                                        val reg = container.pdfRepository.registerCreatedPdf(
                                            pdf.filePath, pdf.contentUri, pdf.displayName,
                                            pdf.fileSizeBytes, pdf.pageCount, false
                                        )
                                        snackbarHostState.showSnackbar("Saved ${reg.displayName}")
                                        onOpenReader(reg.id)
                                    }.onFailure { err ->
                                        snackbarHostState.showSnackbar(err.message ?: "Could not save note PDF.")
                                    }
                                } finally {
                                    isSavingPdf = false
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("ink_save_pdf_button")
                    ) {
                        if (isSavingPdf) {
                            DeloOrbitalSpinner(size = 18.dp, strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Saving PDF…")
                        } else {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save Note as PDF")
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (showLangPicker) {
        AlertDialog(
            onDismissRequest = { showLangPicker = false },
            title = { Text("Handwriting Language") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(DigitalInkEngine.SUPPORTED_LANGUAGES, key = { it.tag }) { opt ->
                        val ready = opt.tag in downloadedTags
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (opt.tag == selectedLangTag) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    } else Color.Transparent
                                )
                                .clickable {
                                    selectedLangTag = opt.tag
                                    showLangPicker = false
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(opt.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(opt.nativeHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(
                                imageVector = if (ready) Icons.Filled.CheckCircle else Icons.Filled.CloudDownload,
                                contentDescription = if (ready) "Ready offline" else "Downloads ~15 MB once",
                                tint = if (ready) DeloSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLangPicker = false }) { Text("Close") }
            }
        )
    }

    if (showModelsDialog) {
        OfflineAiModelsDialog(
            container = container,
            onDismiss = { showModelsDialog = false },
            onModelsChanged = { scope.launch { refreshDownloaded() } },
            onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
        )
    }
}
