package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloMotionProfile
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.AppContainer
import com.example.domain.model.PdfDocument
import com.example.engine.DigitalInkEngine
import com.example.engine.GeneratedPdfResult
import com.example.engine.OfflineTranslationEngine
import com.example.engine.TranslatedDocumentResult
import com.example.ui.theme.DeloSuccess
import com.google.mlkit.nl.translate.TranslateLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Full-page Offline Document Translation tool inside PdfToolsScreen.
 * Supports:
 * - Translating any PDF (all pages or range) via on-device ML Kit OCR + Translate
 * - Translating pasted / typed text directly
 * - Quick launch to Camera Translate
 * - Managing & deleting cached ~30 MB language packs for budget phones
 */
@Composable
fun DocumentTranslateToolView(
    doc: PdfDocument?,
    container: AppContainer,
    isProcessing: Boolean,
    initialText: String = "",
    onPickDoc: () -> Unit,
    onOpenCameraTranslate: () -> Unit,
    onProcessing: (Boolean) -> Unit,
    onSavedPdf: (GeneratedPdfResult) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val motion = LocalDeloMotionProfile.current

    var sourceModeIsText by remember(initialText) { mutableStateOf(initialText.isNotBlank()) }
    var textInput by remember(initialText) { mutableStateOf(initialText) }
    var scanAllPages by remember { mutableStateOf(true) }
    var pageRangeInput by remember { mutableStateOf("") }

    var sourceCode by remember { mutableStateOf(OfflineTranslationEngine.AUTO_DETECT_CODE) }
    var targetCode by remember { mutableStateOf(TranslateLanguage.HINDI) }
    var wifiOnlyDownload by remember { mutableStateOf(false) }

    var downloadedCodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var showTargetPicker by remember { mutableStateOf(false) }
    var showModelsDialog by remember { mutableStateOf(false) }

    var statusLabel by remember { mutableStateOf("") }
    var progressDone by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var result by remember(doc?.id) { mutableStateOf<TranslatedDocumentResult?>(null) }
    var showOriginal by remember { mutableStateOf(false) }
    var isSavingPdf by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var cachedPassword by remember(doc?.id) { mutableStateOf<String?>(null) }

    suspend fun refreshDownloaded() {
        downloadedCodes = container.translationEngine.getDownloadedLanguageCodes()
    }

    LaunchedEffect(Unit) { refreshDownloaded() }

    fun launchTranslation(password: String?) {
        activeJob?.cancel()
        statusLabel = "Preparing…"
        progressDone = 0
        progressTotal = 0
        result = null
        onProcessing(true)

        activeJob = scope.launch {
            try {
                val rawText = if (sourceModeIsText) {
                    val typed = textInput.trim()
                    if (typed.isEmpty()) {
                        onMessage("Enter or paste text to translate.")
                        return@launch
                    }
                    typed
                } else {
                    val targetDoc = doc ?: run {
                        onPickDoc()
                        return@launch
                    }
                    val requestedIndices = if (!scanAllPages && pageRangeInput.isNotBlank()) {
                        val parsed = container.ocrEngine.parsePageSelection(pageRangeInput, targetDoc.pageCount.coerceAtLeast(1))
                        if (parsed.isEmpty()) {
                            onMessage("Enter valid page numbers (e.g. 1-3, 5).")
                            return@launch
                        }
                        parsed
                    } else null

                    statusLabel = "Reading PDF text…"
                    val ocrRes = container.ocrEngine.recognizePdf(
                        doc = targetDoc,
                        password = password,
                        pageIndices = requestedIndices,
                        onProgress = { cur, total ->
                            statusLabel = "Reading page $cur of $total…"
                            progressDone = cur
                            progressTotal = total
                        }
                    )
                    val ocrData = ocrRes.getOrElse { err ->
                        if (err is CancellationException) throw err
                        val msg = err.message.orEmpty()
                        if (msg.contains("password", ignoreCase = true) || msg.contains("decrypt", ignoreCase = true)) {
                            passwordError = "Incorrect password. Please try again."
                            showPasswordDialog = true
                        } else {
                            onMessage(msg.ifBlank { "Could not extract text from PDF." })
                        }
                        return@launch
                    }
                    cachedPassword = password
                    if (ocrData.fullText.isBlank()) {
                        onMessage("No readable text detected in this PDF.")
                        return@launch
                    }
                    ocrData.fullText
                }

                container.translationEngine.translateDocumentText(
                    text = rawText,
                    sourceCode = sourceCode,
                    targetCode = targetCode,
                    requireWifiForDownload = wifiOnlyDownload,
                    releaseAfter = true,
                    onStatus = { statusLabel = it },
                    onProgress = { done, total ->
                        progressDone = done
                        progressTotal = total
                    }
                ).onSuccess { translated ->
                    result = translated
                    refreshDownloaded()
                    onMessage("Translated offline to ${OfflineTranslationEngine.languageLabel(translated.targetLanguageCode)}.")
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    onMessage(err.message ?: "Translation failed. Download the language pack while online once.")
                }
            } finally {
                onProcessing(false)
                activeJob = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Quick action row: Camera Translate & Manage Offline Packs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenCameraTranslate,
                enabled = !isProcessing,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("translate_open_camera_button")
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Camera Translate", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = { showModelsDialog = true },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("translate_manage_models_button")
            ) {
                Icon(Icons.Filled.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Packs (${downloadedCodes.size})")
            }
        }

        // Source mode toggle: PDF Document | Paste Text
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !sourceModeIsText,
                enabled = !isProcessing,
                onClick = { sourceModeIsText = false },
                label = { Text("PDF Document") },
                modifier = Modifier.testTag("translate_mode_pdf")
            )
            FilterChip(
                selected = sourceModeIsText,
                enabled = !isProcessing,
                onClick = { sourceModeIsText = true },
                label = { Text("Paste Text") },
                modifier = Modifier.testTag("translate_mode_text")
            )
        }

        // Language Pair Selector Bar
        LanguagePairBar(
            sourceCode = sourceCode,
            targetCode = targetCode,
            downloadedCodes = downloadedCodes,
            enabled = !isProcessing,
            onPickSource = { showSourcePicker = true },
            onPickTarget = { showTargetPicker = true },
            onSwap = {
                if (sourceCode != OfflineTranslationEngine.AUTO_DETECT_CODE) {
                    val prev = sourceCode
                    sourceCode = targetCode
                    targetCode = prev
                } else {
                    sourceCode = targetCode
                    targetCode = TranslateLanguage.ENGLISH
                }
            }
        )

        // Input Card
        if (sourceModeIsText) {
            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                enabled = !isProcessing,
                minLines = 4,
                maxLines = 8,
                label = { Text("Text to translate") },
                placeholder = { Text("Paste or type text here…") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("translate_text_input")
            )
        } else {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isProcessing, onClick = onPickDoc)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DocumentScanner,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = doc?.displayName ?: "Select a PDF to Translate",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (doc != null) {
                                "${doc.pageCount.coerceAtLeast(1)} page(s) · 100% offline after pack download"
                            } else {
                                "Reads scanned & digital PDFs on-device"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onPickDoc, enabled = !isProcessing) {
                        Text(if (doc == null) "Pick" else "Change")
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = scanAllPages,
                    enabled = !isProcessing,
                    onClick = { scanAllPages = true },
                    label = { Text("All Pages") }
                )
                FilterChip(
                    selected = !scanAllPages,
                    enabled = !isProcessing,
                    onClick = { scanAllPages = false },
                    label = { Text("Page Range") }
                )
            }
            AnimatedVisibility(
                visible = !scanAllPages,
                enter = DeloMotion.revealExpand(motion),
                exit = DeloMotion.revealCollapse(motion)
            ) {
                OutlinedTextField(
                    value = pageRangeInput,
                    onValueChange = { pageRangeInput = it },
                    enabled = !isProcessing,
                    singleLine = true,
                    label = { Text("Pages (e.g. 1-3, 5)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Compact Wi-Fi only download toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Download packs on Wi-Fi only",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Each offline language pack is ~${OfflineTranslationEngine.APPROX_PACK_SIZE_MB} MB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = wifiOnlyDownload,
                onCheckedChange = { wifiOnlyDownload = it },
                enabled = !isProcessing
            )
        }

        // Action / Progress
        if (isProcessing) {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DeloFolioLoader(size = 64.dp, label = statusLabel.ifBlank { "Translating…" })
                    DeloShimmerBar(
                        progress = if (progressTotal > 0) {
                            (progressDone.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
                        } else null,
                        height = 6.dp
                    )
                    TextButton(
                        onClick = { activeJob?.cancel() },
                        modifier = Modifier.testTag("translate_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        } else {
            Button(
                onClick = {
                    if (!sourceModeIsText && doc == null) {
                        onPickDoc()
                    } else if (!sourceModeIsText && doc?.isPasswordProtected == true && cachedPassword.isNullOrEmpty()) {
                        passwordError = null
                        showPasswordDialog = true
                    } else {
                        launchTranslation(cachedPassword)
                    }
                },
                enabled = !isSavingPdf,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("translate_run_button")
            ) {
                Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (!sourceModeIsText && doc == null) "Choose PDF to Translate"
                    else "Translate to ${OfflineTranslationEngine.languageLabel(targetCode)}"
                )
            }
        }

        // Result Card
        AnimatedVisibility(
            visible = result != null && !isProcessing,
            enter = DeloMotion.revealExpand(motion),
            exit = DeloMotion.revealCollapse(motion)
        ) {
            result?.let { res ->
                TranslationResultCard(
                    result = res,
                    showOriginal = showOriginal,
                    isSavingPdf = isSavingPdf,
                    onToggleOriginal = { showOriginal = it },
                    onCopy = { text ->
                        copyPlainText(context, "Translated text", text)
                        onMessage("Copied to clipboard.")
                    },
                    onShare = { text ->
                        sharePlainText(
                            context,
                            "Translated (${OfflineTranslationEngine.languageLabel(res.targetLanguageCode)})",
                            text
                        )
                    },
                    onSavePdf = {
                        if (isSavingPdf) return@TranslationResultCard
                        scope.launch {
                            isSavingPdf = true
                            try {
                                val base = if (sourceModeIsText) "Translated_Note" else (doc?.displayName ?: "Document")
                                container.translationEngine.saveTranslatedTextAsPdf(
                                    baseName = base,
                                    sourceCode = res.sourceLanguageCode,
                                    targetCode = res.targetLanguageCode,
                                    translatedText = res.translatedText
                                ).onSuccess { pdf -> onSavedPdf(pdf) }
                                    .onFailure { err -> onMessage(err.message ?: "Could not save translated PDF.") }
                            } finally {
                                isSavingPdf = false
                            }
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showSourcePicker) {
        LanguagePickerDialog(
            title = "Source Language",
            selectedCode = sourceCode,
            includeAutoDetect = true,
            downloadedCodes = downloadedCodes,
            onDismiss = { showSourcePicker = false },
            onSelect = { code ->
                sourceCode = code
                showSourcePicker = false
            }
        )
    }

    if (showTargetPicker) {
        LanguagePickerDialog(
            title = "Target Language",
            selectedCode = targetCode,
            includeAutoDetect = false,
            downloadedCodes = downloadedCodes,
            onDismiss = { showTargetPicker = false },
            onSelect = { code ->
                targetCode = code
                showTargetPicker = false
            }
        )
    }

    if (showModelsDialog) {
        OfflineAiModelsDialog(
            container = container,
            onDismiss = { showModelsDialog = false },
            onModelsChanged = { scope.launch { refreshDownloaded() } },
            onMessage = onMessage
        )
    }

    if (showPasswordDialog && doc != null) {
        PasswordPromptDialog(
            title = "Unlock PDF to Translate",
            subtitle = "Enter the password for ${doc.displayName}",
            errorMessage = passwordError,
            onDismiss = { showPasswordDialog = false },
            onConfirm = { pwd ->
                showPasswordDialog = false
                launchTranslation(pwd)
            }
        )
    }
}

/**
 * Safe landscape-friendly modal sheet opened from PdfReaderScreen to translate the current
 * page or entire document without leaving the reader.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderTranslateBottomSheet(
    doc: PdfDocument,
    currentPageIndex: Int,
    pageCount: Int,
    unlockedPassword: String?,
    container: AppContainer,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
    onSavedPdf: (GeneratedPdfResult) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var sourceCode by remember { mutableStateOf(OfflineTranslationEngine.AUTO_DETECT_CODE) }
    var targetCode by remember { mutableStateOf(TranslateLanguage.HINDI) }
    var downloadedCodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var showTargetPicker by remember { mutableStateOf(false) }

    var isWorking by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var progressDone by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<TranslatedDocumentResult?>(null) }
    var showOriginal by remember { mutableStateOf(false) }
    var isSavingPdf by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) {
        downloadedCodes = container.translationEngine.getDownloadedLanguageCodes()
    }

    fun runTranslate(singlePage: Boolean) {
        activeJob?.cancel()
        isWorking = true
        result = null
        statusText = "Reading text…"
        progressDone = 0
        progressTotal = if (singlePage) 1 else pageCount.coerceAtLeast(1)
        val targets = if (singlePage) listOf(currentPageIndex) else null

        activeJob = scope.launch {
            try {
                val ocrRes = container.ocrEngine.recognizePdf(
                    doc = doc,
                    password = unlockedPassword,
                    pageIndices = targets,
                    onProgress = { cur, total ->
                        statusText = "Reading page $cur of $total…"
                        progressDone = cur
                        progressTotal = total
                    }
                )
                val ocrData = ocrRes.getOrElse { err ->
                    if (err is CancellationException) throw err
                    onMessage(err.message ?: "Could not read text from this page.")
                    return@launch
                }
                if (ocrData.fullText.isBlank()) {
                    onMessage("No readable text detected.")
                    return@launch
                }
                container.translationEngine.translateDocumentText(
                    text = ocrData.fullText,
                    sourceCode = sourceCode,
                    targetCode = targetCode,
                    releaseAfter = true,
                    onStatus = { statusText = it },
                    onProgress = { done, total ->
                        progressDone = done
                        progressTotal = total
                    }
                ).onSuccess { translated ->
                    result = translated
                    downloadedCodes = container.translationEngine.getDownloadedLanguageCodes()
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    onMessage(err.message ?: "Translation failed.")
                }
            } finally {
                isWorking = false
                activeJob = null
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            activeJob?.cancel()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outlineVariant) },
        modifier = Modifier.statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Pinned Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Translate Offline",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Free ML Kit on-device translation",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = {
                    activeJob?.cancel()
                    onDismiss()
                }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close translate sheet")
                }
            }

            LanguagePairBar(
                sourceCode = sourceCode,
                targetCode = targetCode,
                downloadedCodes = downloadedCodes,
                enabled = !isWorking,
                onPickSource = { showSourcePicker = true },
                onPickTarget = { showTargetPicker = true },
                onSwap = {
                    if (sourceCode != OfflineTranslationEngine.AUTO_DETECT_CODE) {
                        val prev = sourceCode
                        sourceCode = targetCode
                        targetCode = prev
                    }
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    isWorking -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DeloFolioLoader(size = 60.dp, label = statusText.ifBlank { "Translating…" })
                            DeloShimmerBar(
                                progress = if (progressTotal > 0) {
                                    (progressDone.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
                                } else null,
                                height = 6.dp
                            )
                        }
                    }

                    result != null -> {
                        val res = result ?: return@Column
                        TranslationResultCard(
                            result = res,
                            showOriginal = showOriginal,
                            isSavingPdf = isSavingPdf,
                            onToggleOriginal = { showOriginal = it },
                            onCopy = { txt ->
                                copyPlainText(context, "Translated text", txt)
                                onMessage("Copied to clipboard.")
                            },
                            onShare = { txt ->
                                sharePlainText(context, "Translated - ${doc.displayName}", txt)
                            },
                            onSavePdf = {
                                if (isSavingPdf) return@TranslationResultCard
                                scope.launch {
                                    isSavingPdf = true
                                    try {
                                        container.translationEngine.saveTranslatedTextAsPdf(
                                            baseName = doc.displayName,
                                            sourceCode = res.sourceLanguageCode,
                                            targetCode = res.targetLanguageCode,
                                            translatedText = res.translatedText
                                        ).onSuccess { onSavedPdf(it) }
                                            .onFailure { err -> onMessage(err.message ?: "Could not save PDF.") }
                                    } finally {
                                        isSavingPdf = false
                                    }
                                }
                            }
                        )
                    }

                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { runTranslate(true) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("reader_translate_current_button")
                            ) {
                                Text("Page ${currentPageIndex + 1}")
                            }
                            if (pageCount > 1) {
                                OutlinedButton(
                                    onClick = { runTranslate(false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("reader_translate_all_button")
                                ) {
                                    Text("All $pageCount Pages")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSourcePicker) {
        LanguagePickerDialog(
            title = "Source Language",
            selectedCode = sourceCode,
            includeAutoDetect = true,
            downloadedCodes = downloadedCodes,
            onDismiss = { showSourcePicker = false },
            onSelect = { sourceCode = it; showSourcePicker = false }
        )
    }
    if (showTargetPicker) {
        LanguagePickerDialog(
            title = "Target Language",
            selectedCode = targetCode,
            includeAutoDetect = false,
            downloadedCodes = downloadedCodes,
            onDismiss = { showTargetPicker = false },
            onSelect = { targetCode = it; showTargetPicker = false }
        )
    }
}

@Composable
fun LanguagePairBar(
    sourceCode: String,
    targetCode: String,
    downloadedCodes: Set<String>,
    enabled: Boolean,
    onPickSource: () -> Unit,
    onPickTarget: () -> Unit,
    onSwap: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LanguageChipSlot(
                label = OfflineTranslationEngine.languageLabel(sourceCode),
                isReady = sourceCode == OfflineTranslationEngine.AUTO_DETECT_CODE || sourceCode in downloadedCodes,
                enabled = enabled,
                onClick = onPickSource,
                tag = "translate_source_lang",
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onSwap,
                enabled = enabled,
                modifier = Modifier.testTag("translate_swap_langs")
            ) {
                Icon(
                    imageVector = Icons.Filled.SwapHoriz,
                    contentDescription = "Swap languages",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            LanguageChipSlot(
                label = OfflineTranslationEngine.languageLabel(targetCode),
                isReady = targetCode in downloadedCodes,
                enabled = enabled,
                onClick = onPickTarget,
                tag = "translate_target_lang",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun LanguageChipSlot(
    label: String,
    isReady: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isReady) DeloSuccess else MaterialTheme.colorScheme.outline)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TranslationResultCard(
    result: TranslatedDocumentResult,
    showOriginal: Boolean,
    isSavingPdf: Boolean,
    onToggleOriginal: (Boolean) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onSavePdf: () -> Unit
) {
    val activeText = if (showOriginal) result.originalText else result.translatedText
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !showOriginal,
                onClick = { onToggleOriginal(false) },
                label = { Text(OfflineTranslationEngine.languageLabel(result.targetLanguageCode)) }
            )
            FilterChip(
                selected = showOriginal,
                onClick = { onToggleOriginal(true) },
                label = {
                    val src = OfflineTranslationEngine.languageLabel(result.sourceLanguageCode)
                    Text(if (result.autoDetectedSource) "Original ($src)" else src)
                }
            )
        }

        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            SelectionContainer {
                Text(
                    text = activeText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testTag("translate_result_text")
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onCopy(activeText) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("translate_copy_button")
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy")
            }
            OutlinedButton(
                onClick = { onShare(activeText) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("translate_share_button")
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share")
            }
        }

        OutlinedButton(
            onClick = onSavePdf,
            enabled = !isSavingPdf,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("translate_save_pdf_button")
        ) {
            if (isSavingPdf) {
                DeloOrbitalSpinner(size = 18.dp, strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Saving PDF…")
            } else {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Translated PDF")
            }
        }
    }
}

@Composable
fun LanguagePickerDialog(
    title: String,
    selectedCode: String,
    includeAutoDetect: Boolean,
    downloadedCodes: Set<String>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val allItems = remember(includeAutoDetect) {
        buildList {
            if (includeAutoDetect) {
                add(
                    com.example.engine.TranslationLanguageOption(
                        OfflineTranslationEngine.AUTO_DETECT_CODE,
                        "Auto-Detect",
                        "Offline Language ID"
                    )
                )
            }
            addAll(OfflineTranslationEngine.SUPPORTED_LANGUAGES)
        }
    }
    val filtered = remember(query, allItems) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) allItems
        else allItems.filter {
            it.displayName.lowercase().contains(q) ||
                it.nativeHint.lowercase().contains(q) ||
                it.code.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search language…") },
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(filtered, key = { it.code }) { item ->
                        val isAuto = item.code == OfflineTranslationEngine.AUTO_DETECT_CODE
                        val isDownloaded = isAuto || item.code in downloadedCodes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (item.code == selectedCode) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                )
                                .clickable { onSelect(item.code) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (item.code == selectedCode) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = item.nativeHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isDownloaded) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Ready offline",
                                    tint = DeloSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.CloudDownload,
                                    contentDescription = "Downloads ~30 MB once",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

/**
 * Shared manager dialog letting users inspect and delete cached ML Kit Translation (~30 MB)
 * and Digital Ink Handwriting (~15 MB) packs to free space on 4 GB budget phones.
 */
@Composable
fun OfflineAiModelsDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onModelsChanged: () -> Unit = {},
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var translateCodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var inkTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var busyKey by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        isLoading = true
        translateCodes = container.translationEngine.getDownloadedLanguageCodes().sorted()
        inkTags = container.digitalInkEngine.getDownloadedModelTags().sorted()
        isLoading = false
    }

    LaunchedEffect(Unit) { reload() }

    val estMb = translateCodes.size * OfflineTranslationEngine.APPROX_PACK_SIZE_MB +
        inkTags.size * DigitalInkEngine.APPROX_PACK_SIZE_MB

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Offline AI Models")
                Text(
                    text = if (isLoading) "Checking cached packs…"
                    else "Estimated storage: ~$estMb MB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    DeloOrbitalSpinner(size = 28.dp, color = MaterialTheme.colorScheme.primary)
                }
            } else if (translateCodes.isEmpty() && inkTags.isEmpty()) {
                Text(
                    text = "No extra packs downloaded yet. Translation and Handwriting packs download automatically once when you first use a language, then work 100% offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (translateCodes.isNotEmpty()) {
                        item(key = "hdr_tr") {
                            Text(
                                text = "Translation Packs (~${OfflineTranslationEngine.APPROX_PACK_SIZE_MB} MB each)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(translateCodes, key = { "tr_$it" }) { code ->
                            ModelPackRow(
                                icon = Icons.Filled.Translate,
                                label = OfflineTranslationEngine.languageLabel(code),
                                subtitle = "Translation · $code",
                                isBusy = busyKey == "tr_$code",
                                onDelete = {
                                    busyKey = "tr_$code"
                                    scope.launch {
                                        container.translationEngine.deleteModel(code)
                                            .onSuccess {
                                                reload()
                                                onModelsChanged()
                                                onMessage("Deleted ${OfflineTranslationEngine.languageLabel(code)} translation pack.")
                                            }
                                            .onFailure { onMessage(it.message ?: "Delete failed.") }
                                        busyKey = null
                                    }
                                }
                            )
                        }
                    }

                    if (inkTags.isNotEmpty()) {
                        item(key = "hdr_ink") {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Handwriting Packs (~${DigitalInkEngine.APPROX_PACK_SIZE_MB} MB each)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(inkTags, key = { "ink_$it" }) { tag ->
                            ModelPackRow(
                                icon = Icons.Filled.EditNote,
                                label = DigitalInkEngine.languageLabel(tag),
                                subtitle = "Handwriting · $tag",
                                isBusy = busyKey == "ink_$tag",
                                onDelete = {
                                    busyKey = "ink_$tag"
                                    scope.launch {
                                        container.digitalInkEngine.deleteModel(tag)
                                            .onSuccess {
                                                reload()
                                                onModelsChanged()
                                                onMessage("Deleted ${DigitalInkEngine.languageLabel(tag)} handwriting pack.")
                                            }
                                            .onFailure { onMessage(it.message ?: "Delete failed.") }
                                        busyKey = null
                                    }
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun ModelPackRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subtitle: String,
    isBusy: Boolean,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isBusy) {
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    DeloOrbitalSpinner(size = 18.dp, strokeWidth = 2.dp, color = MaterialTheme.colorScheme.error)
                }
            } else {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete $label pack",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

private fun copyPlainText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun sharePlainText(context: Context, subject: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share translation"))
    }
}
