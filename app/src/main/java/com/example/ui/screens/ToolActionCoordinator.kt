package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.fillMaxSize
import com.example.ui.components.DeloCraftBlueprintLogo
import com.example.ui.components.PlayStoreProgressRing
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.PdfDocument
import com.example.engine.OfficeExportResult
import com.example.ui.components.DeloToolId
import com.example.ui.components.PasswordPromptDialog
import com.example.ui.components.PdfThumbnailBox
import com.example.ui.theme.DeloSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ToolActionController(
    val launchTool: (DeloToolId) -> Unit
)

private enum class PendingPdfPickAction(val dialogTitle: String) {
    PDF_TO_WORD("Choose PDF for Word (.docx)"),
    PDF_TO_PPT("Choose PDF for PowerPoint (.pptx)"),
    PRINT_PDF("Choose PDF to Print"),
    DOODLE("Choose PDF to Doodle"),
    ADD_TEXT("Choose PDF to Add Text"),
    SIGNATURE("Choose PDF to Sign"),
    PDF_TO_JPG("Choose PDF to Export as JPG")
}

@Composable
fun rememberToolActionController(
    container: AppContainer,
    homeViewModel: HomeViewModel,
    snackbarHostState: SnackbarHostState,
    onNavigateToGallery: () -> Unit,
    onNavigateToCamera: (startInIdCardMode: Boolean) -> Unit,
    onNavigateToReader: (Long) -> Unit,
    onNavigateToAnnotator: (docId: Long, initialToolName: String?) -> Unit,
    onNavigateToTools: (toolIndex: Int, preselectedDocId: Long, preferUnlock: Boolean) -> Unit,
    onNavigateToToolsHub: () -> Unit,
    onNavigateToCameraTranslate: () -> Unit = {},
    onNavigateToHandwriting: () -> Unit = {}
): ToolActionController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allDocs by container.pdfRepository.allPdfs.collectAsStateWithLifecycle(emptyList())

    var pendingPickAction by remember { mutableStateOf<PendingPdfPickAction?>(null) }
    var workingLabel by remember { mutableStateOf<String?>(null) }
    var passwordPromptDoc by remember { mutableStateOf<Pair<PdfDocument, PendingPdfPickAction>?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var officeExportResult by remember { mutableStateOf<OfficeExportResult?>(null) }

    val importPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            homeViewModel.importExternalPdfs(uris) { first ->
                onNavigateToReader(first.id)
            }
        }
    }

    val docxPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null || workingLabel != null) return@rememberLauncherForActivityResult
        scope.launch {
            workingLabel = "Converting document to PDF…"
            try {
                val baseName = withContext(Dispatchers.IO) { resolveBaseFileName(context, uri, "Document") }
                val wm = container.preferencesRepository.preferences.first().paperWatermark
                container.officeConversionEngine.docxToPdf(uri.toString(), baseName, wm)
                    .onSuccess { res ->
                        val created = container.pdfRepository.registerCreatedPdf(
                            res.filePath, res.contentUri, res.displayName,
                            res.fileSizeBytes, res.pageCount, false
                        )
                        workingLabel = null
                        onNavigateToReader(created.id)
                    }
                    .onFailure { err ->
                        workingLabel = null
                        snackbarHostState.showSnackbar(err.message ?: "Could not convert document to PDF.")
                    }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                workingLabel = null
            }
        }
    }

    val pptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null || workingLabel != null) return@rememberLauncherForActivityResult
        scope.launch {
            workingLabel = "Converting slides to PDF…"
            try {
                val baseName = withContext(Dispatchers.IO) { resolveBaseFileName(context, uri, "Presentation") }
                val wm = container.preferencesRepository.preferences.first().paperWatermark
                container.officeConversionEngine.pptToPdf(uri.toString(), baseName, wm)
                    .onSuccess { res ->
                        val created = container.pdfRepository.registerCreatedPdf(
                            res.filePath, res.contentUri, res.displayName,
                            res.fileSizeBytes, res.pageCount, false
                        )
                        workingLabel = null
                        onNavigateToReader(created.id)
                    }
                    .onFailure { err ->
                        workingLabel = null
                        snackbarHostState.showSnackbar(err.message ?: "Could not convert PowerPoint to PDF.")
                    }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                workingLabel = null
            }
        }
    }

    fun executeOfficeExport(doc: PdfDocument, action: PendingPdfPickAction, password: String?) {
        if (workingLabel != null) return
        scope.launch {
            workingLabel = if (action == PendingPdfPickAction.PDF_TO_WORD) {
                "Extracting pages to Word (.docx)…"
            } else {
                "Rendering slides to PowerPoint (.pptx)…"
            }
            try {
                val result = if (action == PendingPdfPickAction.PDF_TO_WORD) {
                    container.officeConversionEngine.pdfToWord(doc, password)
                } else {
                    container.officeConversionEngine.pdfToPpt(doc, password)
                }
                result.onSuccess { exported ->
                    passwordPromptDoc = null
                    passwordError = null
                    officeExportResult = exported
                }.onFailure { err ->
                    if (doc.isPasswordProtected && password != null) {
                        passwordError = "Incorrect password or unable to decrypt."
                    } else {
                        snackbarHostState.showSnackbar(err.message ?: "Export failed.")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                workingLabel = null
            }
        }
    }

    fun handlePickedPdf(doc: PdfDocument, action: PendingPdfPickAction) {
        when (action) {
            PendingPdfPickAction.PRINT_PDF -> container.shareAndPrintHelper.printPdf(context, doc)
            PendingPdfPickAction.DOODLE -> onNavigateToAnnotator(doc.id, "PEN")
            PendingPdfPickAction.ADD_TEXT -> onNavigateToAnnotator(doc.id, "TEXT")
            PendingPdfPickAction.SIGNATURE -> onNavigateToAnnotator(doc.id, "SIGNATURE")
            PendingPdfPickAction.PDF_TO_JPG -> onNavigateToTools(PdfToolCategory.TO_IMAGES.ordinal, doc.id, false)
            PendingPdfPickAction.PDF_TO_WORD,
            PendingPdfPickAction.PDF_TO_PPT -> {
                if (doc.isPasswordProtected) {
                    passwordError = null
                    passwordPromptDoc = doc to action
                } else {
                    executeOfficeExport(doc, action, null)
                }
            }
        }
    }

    // PDF Picker Dialog
    pendingPickAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingPickAction = null },
            title = { Text(action.dialogTitle) },
            text = {
                if (allDocs.isEmpty()) {
                    Text("No PDFs found yet. Import or create a PDF first.")
                } else {
                    LazyColumn(modifier = Modifier.height(340.dp)) {
                        items(allDocs, key = { it.id }) { item ->
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                headlineContent = { Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    val pages = if (item.isPasswordProtected) "Locked" else "${item.pageCount} pages"
                                    Text("${StorageHelper.formatFileSize(item.fileSizeBytes)} • $pages")
                                },
                                leadingContent = {
                                    PdfThumbnailBox(
                                        doc = item,
                                        renderCache = container.pdfRenderCache,
                                        modifier = Modifier.size(40.dp, 52.dp)
                                    )
                                },
                                modifier = Modifier.clickable {
                                    pendingPickAction = null
                                    handlePickedPdf(item, action)
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingPickAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Password prompt for encrypted PDF -> Word/PPT
    passwordPromptDoc?.let { (doc, action) ->
        PasswordPromptDialog(
            title = "Unlock PDF",
            subtitle = "Enter the password for ${doc.displayName}",
            errorMessage = passwordError,
            onDismiss = {
                passwordPromptDoc = null
                passwordError = null
            },
            onConfirm = { pwd ->
                executeOfficeExport(doc, action, pwd)
            }
        )
    }

    // Progress Dialog
    workingLabel?.let { label ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Working on it…") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    PlayStoreProgressRing(
                        progress = null,
                        isActive = true,
                        size = 52.dp,
                        strokeWidth = 3.5.dp
                    ) {
                        DeloCraftBlueprintLogo(
                            modifier = Modifier.fillMaxSize(),
                            contentDescription = "Working"
                        )
                    }
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {}
        )
    }

    // Office Export Result Dialog
    officeExportResult?.let { res ->
        AlertDialog(
            onDismissRequest = { officeExportResult = null },
            icon = {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = DeloSuccess,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = { Text("Export Complete") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = res.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${StorageHelper.formatFileSize(res.fileSizeBytes)} • ${res.pageOrSlideCount} page(s)/slide(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Saved to Documents/DeloCraft/${res.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    container.shareAndPrintHelper.shareDocument(
                        filePath = res.filePath,
                        contentUri = res.contentUri,
                        displayName = res.displayName,
                        mimeType = res.mimeType
                    )
                }) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { officeExportResult = null }) {
                    Text("Done")
                }
            }
        )
    }

    val currentOnNavigateToGallery by rememberUpdatedState(onNavigateToGallery)
    val currentOnNavigateToCamera by rememberUpdatedState(onNavigateToCamera)
    val currentOnNavigateToTools by rememberUpdatedState(onNavigateToTools)
    val currentOnNavigateToToolsHub by rememberUpdatedState(onNavigateToToolsHub)
    val currentOnNavigateToCameraTranslate by rememberUpdatedState(onNavigateToCameraTranslate)
    val currentOnNavigateToHandwriting by rememberUpdatedState(onNavigateToHandwriting)
    val currentDocxPicker by rememberUpdatedState(docxPickerLauncher)
    val currentPptPicker by rememberUpdatedState(pptPickerLauncher)
    val currentImportPdfPicker by rememberUpdatedState(importPdfLauncher)

    return remember {
        ToolActionController { toolId ->
            when (toolId) {
                DeloToolId.IMAGE_TO_PDF -> currentOnNavigateToGallery()
                DeloToolId.DOCX_TO_PDF -> currentDocxPicker.launch(
                    arrayOf(
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/msword",
                        "text/plain",
                        "application/octet-stream"
                    )
                )
                DeloToolId.PPT_TO_PDF -> currentPptPicker.launch(
                    arrayOf(
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        "application/vnd.ms-powerpoint",
                        "application/octet-stream"
                    )
                )
                DeloToolId.PDF_TO_JPG -> pendingPickAction = PendingPdfPickAction.PDF_TO_JPG
                DeloToolId.PDF_TO_WORD -> pendingPickAction = PendingPdfPickAction.PDF_TO_WORD
                DeloToolId.PDF_TO_PPT -> pendingPickAction = PendingPdfPickAction.PDF_TO_PPT

                DeloToolId.SMART_SCAN -> currentOnNavigateToCamera(false)
                DeloToolId.SCAN_ID_CARD -> currentOnNavigateToCamera(true)
                DeloToolId.IMPORT_PDF -> currentImportPdfPicker.launch(arrayOf("application/pdf"))
                DeloToolId.PRINT_PDF -> pendingPickAction = PendingPdfPickAction.PRINT_PDF

                DeloToolId.MERGE_PDF -> currentOnNavigateToTools(PdfToolCategory.MERGE.ordinal, -1L, false)
                DeloToolId.COMPRESS -> currentOnNavigateToTools(PdfToolCategory.COMPRESS.ordinal, -1L, false)
                DeloToolId.DOODLE -> pendingPickAction = PendingPdfPickAction.DOODLE
                DeloToolId.ADD_TEXT -> pendingPickAction = PendingPdfPickAction.ADD_TEXT
                DeloToolId.SIGNATURE -> pendingPickAction = PendingPdfPickAction.SIGNATURE
                DeloToolId.LOCK_PDF -> currentOnNavigateToTools(PdfToolCategory.LOCK_UNLOCK.ordinal, -1L, false)
                DeloToolId.UNLOCK_PDF -> currentOnNavigateToTools(PdfToolCategory.LOCK_UNLOCK.ordinal, -1L, true)
                DeloToolId.MANAGE_PAGES -> currentOnNavigateToTools(PdfToolCategory.MANAGE_APPEND.ordinal, -1L, false)
                DeloToolId.SPLIT_PDF -> currentOnNavigateToTools(PdfToolCategory.SPLIT.ordinal, -1L, false)
                DeloToolId.PAGES_PER_SHEET -> currentOnNavigateToTools(PdfToolCategory.PAGES_PER_SHEET.ordinal, -1L, false)
                DeloToolId.OCR_TEXT -> currentOnNavigateToTools(PdfToolCategory.OCR_TEXT.ordinal, -1L, false)
                DeloToolId.TRANSLATE_DOC -> currentOnNavigateToTools(PdfToolCategory.TRANSLATE.ordinal, -1L, false)
                DeloToolId.CAMERA_TRANSLATE -> currentOnNavigateToCameraTranslate()
                DeloToolId.HANDWRITING -> currentOnNavigateToHandwriting()

                DeloToolId.MORE -> currentOnNavigateToToolsHub()
            }
        }
    }
}

private fun resolveBaseFileName(context: Context, uri: Uri, fallback: String): String {
    val display = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
    }.getOrNull() ?: uri.lastPathSegment ?: fallback
    val withoutExt = display.substringBeforeLast('.')
    return withoutExt.ifBlank { fallback }
}
