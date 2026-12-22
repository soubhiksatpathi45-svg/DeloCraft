package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.PdfDocument
import com.example.engine.PageManageSpec
import com.example.engine.PdfEditorEngine
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.PdfThumbnailBox
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class PdfToolCategory(val label: String, val icon: ImageVector) {
    MANAGE_APPEND("Pages", Icons.Filled.NoteAdd),
    COMPRESS("Compress", Icons.Filled.Compress),
    LOCK_UNLOCK("Lock/Unlock", Icons.Filled.Lock),
    MERGE("Merge", Icons.Filled.MergeType),
    SPLIT("Split", Icons.Filled.CallSplit),
    TO_IMAGES("To Images", Icons.Filled.Image)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsScreen(
    initialToolIndex: Int,
    preselectedDocId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onOpenReader: (Long) -> Unit,
    preferUnlock: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val allDocs by container.pdfRepository.allPdfs.collectAsStateWithLifecycle(emptyList())

    var activeTool by remember {
        mutableStateOf(
            PdfToolCategory.entries.getOrElse(initialToolIndex) { PdfToolCategory.MANAGE_APPEND }
        )
    }
    var selectedDoc by remember { mutableStateOf<PdfDocument?>(null) }
    var showDocPicker by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }

    LaunchedEffect(preselectedDocId, allDocs) {
        if (preselectedDocId > 0 && selectedDoc == null) {
            selectedDoc = allDocs.firstOrNull { it.id == preselectedDocId }
        }
    }

    val orderedDocsForPicker = remember(allDocs, activeTool, preferUnlock) {
        if (activeTool == PdfToolCategory.LOCK_UNLOCK && preferUnlock) {
            allDocs.sortedByDescending { it.isPasswordProtected }
        } else {
            allDocs
        }
    }

    LiquidGlassBackdrop {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "PDF Utility Tools",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
                        .widthIn(max = 900.dp)
                        .fillMaxSize()
                ) {
                    // Tool Hub Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = adaptive.overscanHorizontalPadding, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PdfToolCategory.entries.forEach { tool ->
                            FilterChip(
                                selected = activeTool == tool,
                                onClick = { activeTool = tool },
                                leadingIcon = { Icon(tool.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(tool.label) },
                                modifier = Modifier.testTag("tool_tab_${tool.name.lowercase()}")
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = adaptive.overscanHorizontalPadding)
                    ) {
                when (activeTool) {
                    PdfToolCategory.MANAGE_APPEND -> ManagePagesToolView(
                        doc = selectedDoc,
                        container = container,
                        isProcessing = isProcessing,
                        onPickDoc = { showDocPicker = true },
                        onProcessing = { isProcessing = it },
                        onResult = { res ->
                            scope.launch {
                                val registered = container.pdfRepository.registerCreatedPdf(
                                    res.filePath, res.contentUri, res.displayName,
                                    res.fileSizeBytes, res.pageCount, res.isPasswordProtected
                                )
                                snackbarHostState.showSnackbar("Saved ${registered.displayName}")
                                onOpenReader(registered.id)
                            }
                        },
                        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )

                    PdfToolCategory.COMPRESS -> CompressToolView(
                        doc = selectedDoc,
                        container = container,
                        isProcessing = isProcessing,
                        onPickDoc = { showDocPicker = true },
                        onProcessing = { isProcessing = it },
                        onResult = { res ->
                            scope.launch {
                                val registered = container.pdfRepository.registerCreatedPdf(
                                    res.filePath, res.contentUri, res.displayName,
                                    res.fileSizeBytes, res.pageCount, res.isPasswordProtected
                                )
                                snackbarHostState.showSnackbar("Compressed PDF saved!")
                                selectedDoc = registered
                            }
                        },
                        onOpenResult = onOpenReader,
                        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )

                    PdfToolCategory.LOCK_UNLOCK -> LockUnlockToolView(
                        doc = selectedDoc,
                        container = container,
                        isProcessing = isProcessing,
                        onPickDoc = { showDocPicker = true },
                        onProcessing = { isProcessing = it },
                        onResult = { targetId, res ->
                            scope.launch {
                                if (selectedDoc?.filePath == res.filePath) {
                                    container.pdfRepository.updateAfterEdit(
                                        targetId, res.isPasswordProtected, res.fileSizeBytes, res.pageCount
                                    )
                                    selectedDoc = container.pdfRepository.getById(targetId)
                                } else {
                                    val reg = container.pdfRepository.registerCreatedPdf(
                                        res.filePath, res.contentUri, res.displayName,
                                        res.fileSizeBytes, res.pageCount, res.isPasswordProtected
                                    )
                                    selectedDoc = reg
                                }
                                snackbarHostState.showSnackbar(
                                    if (res.isPasswordProtected) "PDF locked with AES password" else "PDF unlocked"
                                )
                            }
                        },
                        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )

                    PdfToolCategory.MERGE -> MergeToolView(
                        allDocs = allDocs,
                        container = container,
                        isProcessing = isProcessing,
                        onProcessing = { isProcessing = it },
                        onMerged = { res ->
                            scope.launch {
                                val reg = container.pdfRepository.registerCreatedPdf(
                                    res.filePath, res.contentUri, res.displayName,
                                    res.fileSizeBytes, res.pageCount, false
                                )
                                snackbarHostState.showSnackbar("Merged ${reg.pageCount} pages")
                                onOpenReader(reg.id)
                            }
                        },
                        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )

                    PdfToolCategory.SPLIT -> SplitToolView(
                        doc = selectedDoc,
                        container = container,
                        isProcessing = isProcessing,
                        onPickDoc = { showDocPicker = true },
                        onProcessing = { isProcessing = it },
                        onSplitDone = { results ->
                            scope.launch {
                                var firstId: Long? = null
                                for (r in results) {
                                    val reg = container.pdfRepository.registerCreatedPdf(
                                        r.filePath, r.contentUri, r.displayName,
                                        r.fileSizeBytes, r.pageCount, false
                                    )
                                    if (firstId == null) firstId = reg.id
                                }
                                snackbarHostState.showSnackbar("Created ${results.size} split PDF(s)")
                                if (firstId != null && results.size == 1) {
                                    onOpenReader(firstId)
                                }
                            }
                        },
                        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )

                    PdfToolCategory.TO_IMAGES -> PdfToImagesToolView(
                        doc = selectedDoc,
                        container = container,
                        isProcessing = isProcessing,
                        onPickDoc = { showDocPicker = true },
                        onProcessing = { isProcessing = it },
                        onExported = { count, ext ->
                            scope.launch {
                                snackbarHostState.showSnackbar("Exported $count $ext image(s) to Gallery/Pictures/DeloCraft")
                            }
                        },
                        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }
            }
                }
            }
        }

        if (showDocPicker) {
            AlertDialog(
                onDismissRequest = { showDocPicker = false },
                title = {
                    Text(
                        if (activeTool == PdfToolCategory.LOCK_UNLOCK && preferUnlock) {
                            "Choose Locked PDF"
                        } else {
                            "Choose a PDF"
                        }
                    )
                },
                text = {
                    if (orderedDocsForPicker.isEmpty()) {
                        Text("No PDFs found on device yet. Create or open a PDF first.")
                    } else {
                        LazyColumn(modifier = Modifier.height(340.dp)) {
                            itemsIndexed(orderedDocsForPicker) { _, item ->
                                ListItem(
                                    headlineContent = { Text(item.displayName, maxLines = 1) },
                                    supportingContent = {
                                        val status = if (item.isPasswordProtected) "Locked" else "${item.pageCount} pages"
                                        Text("${StorageHelper.formatFileSize(item.fileSizeBytes)} • $status")
                                    },
                                    leadingContent = {
                                        PdfThumbnailBox(
                                            doc = item,
                                            renderCache = container.pdfRenderCache,
                                            modifier = Modifier.size(40.dp, 52.dp)
                                        )
                                    },
                                    modifier = Modifier.clickable {
                                        selectedDoc = item
                                        showDocPicker = false
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showDocPicker = false }) { Text("Close") }
                }
            )
        }
    }
}

@Composable
private fun SelectedPdfSelectorCard(
    doc: PdfDocument?,
    container: AppContainer,
    onPick: () -> Unit
) {
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onPick
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (doc != null) {
                PdfThumbnailBox(
                    doc = doc,
                    renderCache = container.pdfRenderCache,
                    modifier = Modifier.size(48.dp, 62.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "${StorageHelper.formatFileSize(doc.fileSizeBytes)} • ${if (doc.isPasswordProtected) "Locked" else "${doc.pageCount} pages"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onPick) { Text("Change") }
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "No PDF Selected",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Tap to choose a PDF from your library",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = onPick) { Text("Select PDF") }
            }
        }
    }
}

@Composable
private fun ManagePagesToolView(
    doc: PdfDocument?,
    container: AppContainer,
    isProcessing: Boolean,
    onPickDoc: () -> Unit,
    onProcessing: (Boolean) -> Unit,
    onResult: (com.example.engine.GeneratedPdfResult) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pageSpecs = remember { mutableStateListOf<PageManageSpec>() }

    LaunchedEffect(doc?.id) {
        pageSpecs.clear()
        if (doc != null && doc.pageCount > 0) {
            for (i in 0 until doc.pageCount) {
                pageSpecs.add(PageManageSpec(id = "p_$i", originalPageIndex = i, newImagePath = null))
            }
        }
    }

    val appendImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(30)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val paths = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val dest = File(container.storageHelper.tempDir, "app_${UUID.randomUUID()}.img")
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            dest.outputStream().use { out -> input.copyTo(out) }
                        }
                        if (dest.exists() && dest.length() > 0) dest.absolutePath else null
                    }.getOrNull()
                }
            }
            paths.forEach { p ->
                pageSpecs.add(PageManageSpec(id = UUID.randomUUID().toString(), originalPageIndex = null, newImagePath = p))
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectedPdfSelectorCard(doc = doc, container = container, onPick = onPickDoc)

        if (doc != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        appendImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Append Images")
                }
                Button(
                    onClick = {
                        onProcessing(true)
                        scope.launch {
                            container.pdfEditorEngine.managePagesAndAppend(doc, null, pageSpecs.toList())
                                .onSuccess {
                                    onProcessing(false)
                                    onResult(it)
                                }
                                .onFailure {
                                    onProcessing(false)
                                    onError(it.message ?: "Failed to update pages.")
                                }
                        }
                    },
                    enabled = !isProcessing && pageSpecs.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isProcessing) "Saving…" else "Save (${pageSpecs.size}p)")
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(pageSpecs, key = { _, item -> item.id }) { idx, spec ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (spec.originalPageIndex != null) {
                                PdfThumbnailBox(
                                    doc = doc,
                                    renderCache = container.pdfRenderCache,
                                    pageIndex = spec.originalPageIndex,
                                    modifier = Modifier.size(44.dp, 58.dp)
                                )
                            } else if (spec.newImagePath != null) {
                                Image(
                                    painter = rememberAsyncImagePainter(model = File(spec.newImagePath)),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(44.dp, 58.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Page ${idx + 1}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (spec.originalPageIndex != null) {
                                        "Original page ${spec.originalPageIndex + 1} • Rot ${spec.extraRotationDeg}°"
                                    } else "Appended Image • Rot ${spec.extraRotationDeg}°",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val item = pageSpecs.removeAt(idx)
                                        pageSpecs.add(idx - 1, item)
                                    }
                                },
                                enabled = idx > 0
                            ) {
                                Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                onClick = {
                                    if (idx < pageSpecs.lastIndex) {
                                        val item = pageSpecs.removeAt(idx)
                                        pageSpecs.add(idx + 1, item)
                                    }
                                },
                                enabled = idx < pageSpecs.lastIndex
                            ) {
                                Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down")
                            }
                            IconButton(onClick = {
                                pageSpecs[idx] = spec.copy(extraRotationDeg = (spec.extraRotationDeg + 90) % 360)
                            }) {
                                Icon(Icons.Filled.RotateRight, contentDescription = "Rotate 90°")
                            }
                            IconButton(
                                onClick = { if (pageSpecs.size > 1) pageSpecs.removeAt(idx) },
                                enabled = pageSpecs.size > 1
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete page", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompressToolView(
    doc: PdfDocument?,
    container: AppContainer,
    isProcessing: Boolean,
    onPickDoc: () -> Unit,
    onProcessing: (Boolean) -> Unit,
    onResult: (com.example.engine.GeneratedPdfResult) -> Unit,
    onOpenResult: (Long) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var tier by remember { mutableStateOf(CompressionTier.MEDIUM) }
    var lastBeforeBytes by remember { mutableStateOf<Long?>(null) }
    var lastAfterBytes by remember { mutableStateOf<Long?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SelectedPdfSelectorCard(doc = doc, container = container, onPick = onPickDoc)

        if (doc != null) {
            Text("Target Quality", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(CompressionTier.HIGH, CompressionTier.MEDIUM, CompressionTier.LOW).forEach { t ->
                    FilterChip(
                        selected = tier == t,
                        onClick = { tier = t },
                        label = { Text(t.label) }
                    )
                }
            }
            Text(tier.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Button(
                onClick = {
                    val before = doc.fileSizeBytes
                    onProcessing(true)
                    scope.launch {
                        container.pdfEditorEngine.compressExistingPdf(doc, tier)
                            .onSuccess { res ->
                                lastBeforeBytes = before
                                lastAfterBytes = res.fileSizeBytes
                                onProcessing(false)
                                onResult(res)
                            }
                            .onFailure {
                                onProcessing(false)
                                onError(it.message ?: "Compression failed.")
                            }
                    }
                },
                enabled = !isProcessing,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Compressing…")
                } else {
                    Text("Compress PDF")
                }
            }

            if (lastBeforeBytes != null && lastAfterBytes != null) {
                val b = lastBeforeBytes!!.coerceAtLeast(1)
                val a = lastAfterBytes!!
                val pct = (((b - a).toFloat() / b.toFloat()) * 100f).toInt().coerceAtLeast(0)
                Card(colors = CardDefaults.cardColors(containerColor = DeloSuccess.copy(alpha = 0.12f))) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = DeloSuccess)
                            Text("Saved $pct% space!", style = MaterialTheme.typography.titleSmall, color = DeloSuccess)
                        }
                        Text(
                            text = "${StorageHelper.formatFileSize(b)}  →  ${StorageHelper.formatFileSize(a)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        TextButton(onClick = { onOpenResult(doc.id) }) { Text("Open Compressed PDF") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockUnlockToolView(
    doc: PdfDocument?,
    container: AppContainer,
    isProcessing: Boolean,
    onPickDoc: () -> Unit,
    onProcessing: (Boolean) -> Unit,
    onResult: (Long, com.example.engine.GeneratedPdfResult) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var currentPwd by remember { mutableStateOf("") }
    var newPwd by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SelectedPdfSelectorCard(doc = doc, container = container, onPick = onPickDoc)

        if (doc != null) {
            val isLocked = doc.isPasswordProtected
            Text(
                text = if (isLocked) "Unlock Password-Protected PDF" else "Add AES Password Encryption",
                style = MaterialTheme.typography.titleMedium
            )
            if (isLocked) {
                OutlinedTextField(
                    value = currentPwd,
                    onValueChange = { currentPwd = it },
                    label = { Text("Current Password") },
                    singleLine = true,
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPwd = !showPwd }) {
                            Icon(if (showPwd) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                OutlinedTextField(
                    value = newPwd,
                    onValueChange = { newPwd = it },
                    label = { Text("New Password") },
                    singleLine = true,
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPwd = !showPwd }) {
                            Icon(if (showPwd) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    onProcessing(true)
                    scope.launch {
                        container.pdfEditorEngine.lockOrUnlockPdf(
                            doc = doc,
                            currentPassword = if (isLocked) currentPwd else null,
                            newPassword = if (isLocked) null else newPwd
                        ).onSuccess { res ->
                            onProcessing(false)
                            currentPwd = ""
                            newPwd = ""
                            onResult(doc.id, res)
                        }.onFailure {
                            onProcessing(false)
                            onError(if (isLocked) "Incorrect password." else (it.message ?: "Failed."))
                        }
                    }
                },
                enabled = !isProcessing && (if (isLocked) currentPwd.isNotEmpty() else newPwd.isNotEmpty()),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isProcessing) "Working…" else if (isLocked) "Remove Password" else "Encrypt PDF")
            }
        }
    }
}

@Composable
private fun MergeToolView(
    allDocs: List<PdfDocument>,
    container: AppContainer,
    isProcessing: Boolean,
    onProcessing: (Boolean) -> Unit,
    onMerged: (com.example.engine.GeneratedPdfResult) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val pickedOrder = remember { mutableStateListOf<PdfDocument>() }
    var outputName by remember { mutableStateOf("DeloCraft_Merged_${System.currentTimeMillis() / 1000}") }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = outputName,
            onValueChange = { outputName = it },
            label = { Text("Merged Output Name") },
            suffix = { Text(".pdf") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "Selected (${pickedOrder.size}) — Tap PDFs below in desired merge order:",
            style = MaterialTheme.typography.labelMedium
        )
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(allDocs, key = { _, d -> d.id }) { _, d ->
                val order = pickedOrder.indexOfFirst { it.id == d.id }
                val checked = order >= 0
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (checked) pickedOrder.removeAll { it.id == d.id }
                            else pickedOrder.add(d)
                        },
                    colors = CardDefaults.cardColors(
                        containerColor = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = {
                            if (checked) pickedOrder.removeAll { it.id == d.id }
                            else pickedOrder.add(d)
                        })
                        PdfThumbnailBox(doc = d, renderCache = container.pdfRenderCache, modifier = Modifier.size(38.dp, 50.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(d.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text("${d.pageCount} pages", style = MaterialTheme.typography.bodySmall)
                        }
                        if (checked) {
                            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    text = "#${order + 1}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        Button(
            onClick = {
                onProcessing(true)
                scope.launch {
                    container.pdfEditorEngine.mergePdfs(pickedOrder.toList(), outputName)
                        .onSuccess {
                            onProcessing(false)
                            onMerged(it)
                        }
                        .onFailure {
                            onProcessing(false)
                            onError(it.message ?: "Merge failed.")
                        }
                }
            },
            enabled = !isProcessing && pickedOrder.size >= 2,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isProcessing) "Merging…" else "Merge ${pickedOrder.size} PDFs")
        }
    }
}

@Composable
private fun SplitToolView(
    doc: PdfDocument?,
    container: AppContainer,
    isProcessing: Boolean,
    onPickDoc: () -> Unit,
    onProcessing: (Boolean) -> Unit,
    onSplitDone: (List<com.example.engine.GeneratedPdfResult>) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var rangeSpec by remember { mutableStateOf("1-2") }
    var splitAllSingle by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SelectedPdfSelectorCard(doc = doc, container = container, onPick = onPickDoc)

        if (doc != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Split into Single-Page PDFs", style = MaterialTheme.typography.titleSmall)
                    Text("Creates 1 separate PDF per page", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = splitAllSingle, onCheckedChange = { splitAllSingle = it })
            }

            if (!splitAllSingle) {
                OutlinedTextField(
                    value = rangeSpec,
                    onValueChange = { rangeSpec = it },
                    label = { Text("Page Ranges (e.g. 1-3, 6, 8-10)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    onProcessing(true)
                    scope.launch {
                        container.pdfEditorEngine.splitPdf(doc, rangeSpec, splitAllSingle)
                            .onSuccess {
                                onProcessing(false)
                                onSplitDone(it)
                            }
                            .onFailure {
                                onProcessing(false)
                                onError(it.message ?: "Split failed.")
                            }
                    }
                },
                enabled = !isProcessing && (splitAllSingle || rangeSpec.isNotBlank()),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isProcessing) "Splitting…" else "Split PDF")
            }
        }
    }
}

@Composable
private fun PdfToImagesToolView(
    doc: PdfDocument?,
    container: AppContainer,
    isProcessing: Boolean,
    onPickDoc: () -> Unit,
    onProcessing: (Boolean) -> Unit,
    onExported: (Int, String) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var asPng by remember { mutableStateOf(false) }
    var exportAll by remember { mutableStateOf(true) }
    var rangeSpec by remember { mutableStateOf("1") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SelectedPdfSelectorCard(doc = doc, container = container, onPick = onPickDoc)

        if (doc != null) {
            Text("Image Format", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !asPng, onClick = { asPng = false }, label = { Text("JPG (High Res)") })
                FilterChip(selected = asPng, onClick = { asPng = true }, label = { Text("PNG (Lossless)") })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Export All ${doc.pageCount} Pages", style = MaterialTheme.typography.titleSmall)
                Switch(checked = exportAll, onCheckedChange = { exportAll = it })
            }

            if (!exportAll) {
                OutlinedTextField(
                    value = rangeSpec,
                    onValueChange = { rangeSpec = it },
                    label = { Text("Pages (e.g. 1-3, 5)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    val indices = if (exportAll) null else {
                        PdfEditorEngine.parsePageRanges(rangeSpec, doc.pageCount).map { it - 1 }
                    }
                    onProcessing(true)
                    scope.launch {
                        container.pdfEditorEngine.exportPdfToImages(doc, asPng, indices)
                            .onSuccess { count ->
                                onProcessing(false)
                                onExported(count, if (asPng) "PNG" else "JPG")
                            }
                            .onFailure {
                                onProcessing(false)
                                onError(it.message ?: "Export failed.")
                            }
                    }
                },
                enabled = !isProcessing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isProcessing) "Exporting…" else "Export to Gallery")
            }
        }
    }
}
