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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.Translate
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import com.example.engine.GeneratedPdfResult
import com.example.engine.OcrDocumentResult
import com.example.engine.OcrPageResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Full-page OCR tool view shown inside PdfToolsScreen under the "OCR Text" tab.
 * Uses the bundled on-device Google ML Kit Text Recognition model (free, zero API key, 100% offline).
 */
@Composable
fun PdfOcrToolView(
    doc: PdfDocument?,
    container: AppContainer,
    isProcessing: Boolean,
    onPickDoc: () -> Unit,
    onProcessing: (Boolean) -> Unit,
    onSavedTextPdf: (GeneratedPdfResult) -> Unit,
    onMessage: (String) -> Unit,
    onTranslateText: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanAllPages by remember { mutableStateOf(true) }
    var pageRangeInput by remember { mutableStateOf("") }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var ocrResult by remember(doc?.id) { mutableStateOf<OcrDocumentResult?>(null) }
    var showCombinedView by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var cachedPassword by remember(doc?.id) { mutableStateOf<String?>(null) }
    var isSavingPdf by remember { mutableStateOf(false) }

    fun launchOcr(password: String?) {
        val target = doc ?: return
        val requestedIndices = if (!scanAllPages && pageRangeInput.isNotBlank()) {
            val totalHint = target.pageCount.coerceAtLeast(1)
            val parsed = container.ocrEngine.parsePageSelection(pageRangeInput, totalHint)
            if (parsed.isEmpty()) {
                onMessage("Enter valid page numbers (e.g. 1-3, 5).")
                return
            }
            parsed
        } else null

        activeJob?.cancel()
        onProcessing(true)
        progressCurrent = 0
        progressTotal = requestedIndices?.size ?: target.pageCount.coerceAtLeast(1)

        activeJob = scope.launch {
            try {
                container.ocrEngine.recognizePdf(
                    doc = target,
                    password = password,
                    pageIndices = requestedIndices,
                    onProgress = { cur, total ->
                        progressCurrent = cur
                        progressTotal = total
                    }
                ).onSuccess { res ->
                    ocrResult = res
                    cachedPassword = password
                    if (res.totalCharacters == 0) {
                        onMessage("No readable text detected in the selected pages.")
                    } else {
                        onMessage("Extracted ${res.totalWords} word(s) on-device.")
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    val msg = err.message.orEmpty()
                    if (msg.contains("password", ignoreCase = true) || msg.contains("decrypt", ignoreCase = true)) {
                        passwordError = "Incorrect password. Please try again."
                        showPasswordDialog = true
                    } else {
                        onMessage(msg.ifBlank { "OCR scan failed." })
                    }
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
        // Selected PDF card
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isProcessing, onClick = onPickDoc)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.DocumentScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc?.displayName ?: "Select a PDF to Extract Text",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (doc != null) {
                            "${doc.pageCount.coerceAtLeast(1)} page(s) · 100% offline ML Kit OCR"
                        } else {
                            "Tap to pick any scanned or text PDF"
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

        // Scope selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = scanAllPages,
                enabled = !isProcessing,
                onClick = { scanAllPages = true },
                label = { Text("All Pages") },
                modifier = Modifier.testTag("ocr_scope_all")
            )
            FilterChip(
                selected = !scanAllPages,
                enabled = !isProcessing,
                onClick = { scanAllPages = false },
                label = { Text("Page Range") },
                modifier = Modifier.testTag("ocr_scope_range")
            )
        }

        val motion = LocalDeloMotionProfile.current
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
                placeholder = { Text("1-3, 5") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ocr_page_range_input")
            )
        }

        // Action / Progress card
        if (isProcessing) {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DeloFolioLoader(
                        size = 64.dp,
                        label = if (progressTotal > 0) {
                            "Reading page $progressCurrent of $progressTotal…"
                        } else {
                            "Preparing pages…"
                        }
                    )
                    DeloShimmerBar(
                        progress = if (progressTotal > 0) {
                            (progressCurrent.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
                        } else null,
                        height = 6.dp
                    )
                    TextButton(
                        onClick = { activeJob?.cancel() },
                        modifier = Modifier.testTag("ocr_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        } else {
            Button(
                onClick = {
                    val target = doc ?: run {
                        onPickDoc()
                        return@Button
                    }
                    if (target.isPasswordProtected && cachedPassword.isNullOrEmpty()) {
                        passwordError = null
                        showPasswordDialog = true
                    } else {
                        launchOcr(cachedPassword)
                    }
                },
                enabled = !isSavingPdf,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("ocr_extract_button")
            ) {
                Icon(Icons.Filled.TextSnippet, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (doc == null) "Choose PDF to Scan" else "Extract Text with OCR")
            }
        }

        // Results
        AnimatedVisibility(
            visible = ocrResult != null && !isProcessing,
            enter = DeloMotion.revealExpand(motion),
            exit = DeloMotion.revealCollapse(motion)
        ) {
            ocrResult?.let { res ->
                OcrResultSection(
                    result = res,
                    showCombined = showCombinedView,
                    isSavingPdf = isSavingPdf,
                    onToggleCombined = { showCombinedView = it },
                    onCopyText = { text, label ->
                        copyOcrText(context, label, text)
                        onMessage("Copied $label to clipboard.")
                    },
                    onShareText = { text ->
                        shareOcrText(context, res.documentName, text)
                    },
                    onSaveTextPdf = {
                        if (isSavingPdf) return@OcrResultSection
                        scope.launch {
                            isSavingPdf = true
                            try {
                                container.ocrEngine.saveOcrAsSearchablePdf(res.documentName, res)
                                    .onSuccess { pdfRes -> onSavedTextPdf(pdfRes) }
                                    .onFailure { err -> onMessage(err.message ?: "Could not save text PDF.") }
                            } finally {
                                isSavingPdf = false
                            }
                        }
                    },
                    onTranslateText = onTranslateText
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showPasswordDialog && doc != null) {
        PasswordPromptDialog(
            title = "Unlock PDF for OCR",
            subtitle = "Enter the password for ${doc.displayName}",
            errorMessage = passwordError,
            onDismiss = { showPasswordDialog = false },
            onConfirm = { pwd ->
                showPasswordDialog = false
                launchOcr(pwd)
            }
        )
    }
}

/**
 * Safe landscape-friendly modal sheet opened from PdfReaderScreen to run OCR on the current
 * page or entire document right while reading.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderOcrBottomSheet(
    doc: PdfDocument,
    currentPageIndex: Int,
    pageCount: Int,
    unlockedPassword: String?,
    container: AppContainer,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
    onSavedTextPdf: (GeneratedPdfResult) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var scanCurrentOnly by remember { mutableStateOf(true) }
    var isScanning by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<OcrDocumentResult?>(null) }
    var showCombined by remember { mutableStateOf(true) }
    var isSavingPdf by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    fun runScan(singlePage: Boolean) {
        activeJob?.cancel()
        scanCurrentOnly = singlePage
        isScanning = true
        result = null
        val targets = if (singlePage) listOf(currentPageIndex) else null
        progressCurrent = 0
        progressTotal = if (singlePage) 1 else pageCount.coerceAtLeast(1)
        activeJob = scope.launch {
            try {
                container.ocrEngine.recognizePdf(
                    doc = doc,
                    password = unlockedPassword,
                    pageIndices = targets,
                    onProgress = { cur, total ->
                        progressCurrent = cur
                        progressTotal = total
                    }
                ).onSuccess { res ->
                    result = res
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    onMessage(err.message ?: "OCR scan failed.")
                }
            } finally {
                isScanning = false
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
                    Icon(Icons.Filled.DocumentScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Extract Text (OCR)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "On-device ML Kit · Stays offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = {
                    activeJob?.cancel()
                    onDismiss()
                }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close OCR sheet")
                }
            }

            // Scope chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = scanCurrentOnly,
                    enabled = !isScanning,
                    onClick = { runScan(true) },
                    label = { Text("Page ${currentPageIndex + 1}") },
                    modifier = Modifier.testTag("reader_ocr_current_page")
                )
                if (pageCount > 1) {
                    FilterChip(
                        selected = !scanCurrentOnly,
                        enabled = !isScanning,
                        onClick = { runScan(false) },
                        label = { Text("All $pageCount Pages") },
                        modifier = Modifier.testTag("reader_ocr_all_pages")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // Scrollable body
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    isScanning -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DeloFolioLoader(
                                size = 64.dp,
                                label = if (progressTotal > 1) {
                                    "Scanning page $progressCurrent of $progressTotal…"
                                } else {
                                    "Extracting text…"
                                }
                            )
                            DeloShimmerBar(
                                progress = if (progressTotal > 0) {
                                    (progressCurrent.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
                                } else null,
                                height = 6.dp
                            )
                        }
                    }

                    result != null -> {
                        val res = result ?: return@Column
                        OcrResultSection(
                            result = res,
                            showCombined = showCombined,
                            isSavingPdf = isSavingPdf,
                            onToggleCombined = { showCombined = it },
                            onCopyText = { text, label ->
                                copyOcrText(context, label, text)
                                onMessage("Copied $label to clipboard.")
                            },
                            onShareText = { text -> shareOcrText(context, res.documentName, text) },
                            onSaveTextPdf = {
                                if (isSavingPdf) return@OcrResultSection
                                scope.launch {
                                    isSavingPdf = true
                                    try {
                                        container.ocrEngine.saveOcrAsSearchablePdf(res.documentName, res)
                                            .onSuccess { pdfRes -> onSavedTextPdf(pdfRes) }
                                            .onFailure { err -> onMessage(err.message ?: "Could not save text PDF.") }
                                    } finally {
                                        isSavingPdf = false
                                    }
                                }
                            }
                        )
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Extract selectable text from this PDF right on your phone.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { runScan(true) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("reader_ocr_start_button")
                            ) {
                                Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Scan Page ${currentPageIndex + 1}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrResultSection(
    result: OcrDocumentResult,
    showCombined: Boolean,
    isSavingPdf: Boolean,
    onToggleCombined: (Boolean) -> Unit,
    onCopyText: (text: String, label: String) -> Unit,
    onShareText: (text: String) -> Unit,
    onSaveTextPdf: () -> Unit,
    onTranslateText: ((String) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Stats row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OcrStatPill("${result.pages.size} page${if (result.pages.size == 1) "" else "s"}")
            OcrStatPill("${result.totalWords} words")
            OcrStatPill("${result.totalCharacters} chars")
        }

        // Action row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onCopyText(result.fullText, "extracted text") },
                enabled = result.totalCharacters > 0,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ocr_copy_all_button")
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy All")
            }
            OutlinedButton(
                onClick = { onShareText(result.fullText) },
                enabled = result.totalCharacters > 0,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ocr_share_button")
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share")
            }
        }

        OutlinedButton(
            onClick = onSaveTextPdf,
            enabled = result.totalCharacters > 0 && !isSavingPdf,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("ocr_save_pdf_button")
        ) {
            if (isSavingPdf) {
                DeloOrbitalSpinner(size = 18.dp, strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Saving Text PDF…")
            } else {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save as Searchable Text PDF")
            }
        }

        if (onTranslateText != null && result.totalCharacters > 0) {
            OutlinedButton(
                onClick = { onTranslateText(result.fullText) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ocr_translate_button")
            ) {
                Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Translate Extracted Text Offline")
            }
        }

        if (result.pages.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showCombined,
                    onClick = { onToggleCombined(false) },
                    label = { Text("By Page") }
                )
                FilterChip(
                    selected = showCombined,
                    onClick = { onToggleCombined(true) },
                    label = { Text("Combined") }
                )
            }
        }

        if (result.totalCharacters == 0) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No readable text was detected. Try a higher-contrast scan or ensure the page is right-side up.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else if (showCombined || result.pages.size == 1) {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Text(
                        text = result.fullText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .testTag("ocr_result_text")
                    )
                }
            }
        } else {
            result.pages.forEach { page ->
                OcrPageCard(
                    page = page,
                    onCopyPage = { onCopyText(page.text, "page ${page.pageIndex + 1} text") }
                )
            }
        }
    }
}

@Composable
private fun OcrPageCard(
    page: OcrPageResult,
    onCopyPage: () -> Unit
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
                Text(
                    text = "Page ${page.pageIndex + 1} · ${page.wordCount} words",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(
                    onClick = onCopyPage,
                    enabled = page.text.isNotBlank()
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "Copy page ${page.pageIndex + 1} text",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            SelectionContainer {
                Text(
                    text = page.text.ifBlank { "(No text detected on this page)" },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (page.text.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }
        }
    }
}

@Composable
private fun OcrStatPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

private fun copyOcrText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareOcrText(context: Context, docName: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Extracted text — $docName")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share extracted text"))
    }
}
