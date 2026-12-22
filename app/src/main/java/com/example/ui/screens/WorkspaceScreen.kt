package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.example.AppContainer
import com.example.domain.model.DocumentFilter
import com.example.domain.model.PdfDocument
import com.example.domain.model.SortDirection
import com.example.domain.model.SortField
import com.example.domain.model.SortOption
import com.example.ui.components.EmptyDocumentsState
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloMotion
import com.example.ui.viewmodel.SharedWorkspaceViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    container: AppContainer,
    workspaceViewModel: SharedWorkspaceViewModel,
    onBack: () -> Unit,
    onAddFromGallery: () -> Unit,
    onAddFromCamera: () -> Unit,
    onOpenEditor: (Int) -> Unit,
    onConversionSuccess: (PdfDocument) -> Unit
) {
    val images by workspaceViewModel.images.collectAsStateWithLifecycle()
    val draftConfig by workspaceViewModel.draftConfig.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    var showAddSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showBatchFilterDialog by remember { mutableStateOf(false) }
    var showConvertSheet by remember { mutableStateOf(false) }

    // Drag-and-drop state
    val itemBounds = remember { mutableStateMapOf<String, Rect>() }
    var draggedId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    LiquidGlassBackdrop {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Workspace",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${images.size} page${if (images.size == 1) "" else "s"} • Long-press to reorder",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (images.isNotEmpty()) {
                            TextButton(onClick = { workspaceViewModel.clearWorkspace() }) {
                                Text("Clear")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            },
            bottomBar = {
                if (images.isNotEmpty()) {
                    Surface(
                        tonalElevation = 3.dp,
                        shadowElevation = 6.dp,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                    ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 880.dp)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = { showAddSheet = true },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text("Add More") },
                                modifier = Modifier.testTag("workspace_add_more")
                            )
                            AssistChip(
                                onClick = { showConvertSheet = true },
                                leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = {
                                    val summary = draftConfig?.let { cfg ->
                                        val sizeTag = cfg.pageSize.label.substringBefore(" ")
                                        val nup = (cfg.effectiveCols * cfg.effectiveRows).coerceAtLeast(1)
                                        if (nup > 1) "$sizeTag • ${cfg.compressionTier.label} • $nup/sheet"
                                        else "$sizeTag • ${cfg.compressionTier.label}"
                                    } ?: "PDF Options"
                                    AnimatedContent(
                                        targetState = summary,
                                        transitionSpec = {
                                            fadeIn(tween(180, easing = DeloMotion.AppleEase))
                                                .togetherWith(fadeOut(tween(130, easing = DeloMotion.AppleEase)))
                                        },
                                        label = "workspace_options_summary"
                                    ) { textVal ->
                                        Text(textVal)
                                    }
                                },
                                modifier = Modifier.testTag("workspace_pdf_options")
                            )
                            Box {
                                AssistChip(
                                    onClick = { showSortMenu = true },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    label = { Text("Auto-Sort") }
                                )
                                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Name (A → Z)") },
                                        onClick = {
                                            workspaceViewModel.sortImages(SortOption(SortField.NAME, SortDirection.ASCENDING))
                                            showSortMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Date (Newest)") },
                                        onClick = {
                                            workspaceViewModel.sortImages(SortOption(SortField.MODIFIED_DATE, SortDirection.DESCENDING))
                                            showSortMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Size (Largest)") },
                                        onClick = {
                                            workspaceViewModel.sortImages(SortOption(SortField.FILE_SIZE, SortDirection.DESCENDING))
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                            AssistChip(
                                onClick = { showBatchFilterDialog = true },
                                leadingIcon = { Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text("Filter All") }
                            )
                        }

                        Button(
                            onClick = { showConvertSheet = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("workspace_convert_cta"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            val nup = draftConfig?.let { (it.effectiveCols * it.effectiveRows).coerceAtLeast(1) } ?: 1
                            val ctaLabel = if (nup > 1) {
                                val sheets = ((images.size + nup - 1) / nup).coerceAtLeast(1)
                                "Convert to PDF ($sheets sheet${if (sheets == 1) "" else "s"} • $nup/sheet)"
                            } else {
                                "Convert to PDF (${images.size} page${if (images.size == 1) "" else "s"})"
                            }
                            AnimatedContent(
                                targetState = ctaLabel,
                                transitionSpec = {
                                    fadeIn(tween(180, easing = DeloMotion.AppleEase))
                                        .togetherWith(fadeOut(tween(130, easing = DeloMotion.AppleEase)))
                                },
                                label = "workspace_cta_label"
                            ) { labelText ->
                                Text(
                                    text = labelText,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (images.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                EmptyDocumentsState(
                    title = "Workspace is Empty",
                    subtitle = "Import images from your gallery or scan pages with the camera to begin crafting a PDF.",
                    primaryActionLabel = "Import from Gallery",
                    onPrimaryAction = onAddFromGallery,
                    secondaryActionLabel = "Scan with Camera",
                    onSecondaryAction = onAddFromCamera
                )
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                val adaptive = rememberDeloAdaptiveLayout(maxWidth, maxHeight)
                val columns = adaptive.workspaceColumns
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(
                        horizontal = adaptive.overscanHorizontalPadding,
                        vertical = 16.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .widthIn(max = 1160.dp)
                        .fillMaxSize()
                ) {
                    itemsIndexed(images, key = { _, item -> item.id }) { index, item ->
                        val isDragging = draggedId == item.id
                        val dragScale by animateFloatAsState(
                            targetValue = if (isDragging) 1.05f else 1f,
                            animationSpec = DeloMotion.snappySpring(),
                            label = "workspace_drag_scale"
                        )
                        val animatedRotation by animateFloatAsState(
                            targetValue = item.editConfig.rotationDegrees.toFloat(),
                            animationSpec = DeloMotion.snappySpring(),
                            label = "workspace_item_rotation"
                        )
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (!isDragging) {
                                        Modifier.animateItem(
                                            fadeInSpec = tween(220, easing = DeloMotion.AppleEase),
                                            placementSpec = DeloMotion.snappySpring(),
                                            fadeOutSpec = tween(160, easing = DeloMotion.AppleEase)
                                        )
                                    } else Modifier
                                )
                                .zIndex(if (isDragging) 10f else 0f)
                                .graphicsLayer {
                                    if (isDragging) {
                                        translationX = dragOffset.x
                                        translationY = dragOffset.y
                                    }
                                    scaleX = dragScale
                                    scaleY = dragScale
                                }
                                .onGloballyPositioned { coords ->
                                    itemBounds[item.id] = coords.boundsInWindow()
                                }
                                .pointerInput(item.id, images.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggedId = item.id
                                            dragOffset = Offset.Zero
                                        },
                                        onDragEnd = {
                                            draggedId = null
                                            dragOffset = Offset.Zero
                                        },
                                        onDragCancel = {
                                            draggedId = null
                                            dragOffset = Offset.Zero
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffset += dragAmount
                                            val currentBounds = itemBounds[item.id] ?: return@detectDragGesturesAfterLongPress
                                            val center = currentBounds.center + dragOffset
                                            val curIdx = images.indexOfFirst { it.id == item.id }
                                            if (curIdx < 0) return@detectDragGesturesAfterLongPress

                                            val targetEntry = itemBounds.entries.firstOrNull { (otherId, rect) ->
                                                otherId != item.id && rect.contains(center)
                                            }
                                            if (targetEntry != null) {
                                                val targetIdx = images.indexOfFirst { it.id == targetEntry.key }
                                                if (targetIdx >= 0 && targetIdx != curIdx) {
                                                    workspaceViewModel.moveImage(curIdx, targetIdx)
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    dragOffset = Offset.Zero
                                                }
                                            }
                                        }
                                    )
                                }
                                .border(
                                    width = if (isDragging) 2.dp else 1.dp,
                                    color = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = MaterialTheme.shapes.medium
                                )
                                .clickable { onOpenEditor(index) },
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.76f)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Image(
                                        painter = rememberAsyncImagePainter(model = File(item.sourcePath)),
                                        contentDescription = item.displayName,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                rotationZ = animatedRotation
                                                scaleX = if (item.editConfig.flipHorizontal) -1f else 1f
                                                scaleY = if (item.editConfig.flipVertical) -1f else 1f
                                            },
                                        contentScale = ContentScale.Crop
                                    )

                                    // Page Number Badge
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }

                                    // Filter indicator badge
                                    if (item.editConfig.filter != DocumentFilter.ORIGINAL) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.85f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(8.dp)
                                        ) {
                                            Text(
                                                text = item.editConfig.filter.label,
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    // Delete quick button (48dp touch target)
                                    IconButton(
                                        onClick = { workspaceViewModel.removeImage(item.id) },
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.6f),
                                            shape = CircleShape,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Filled.Close,
                                                    contentDescription = "Remove page ${index + 1}",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { workspaceViewModel.rotateImage90(item.id) }) {
                                        Icon(
                                            Icons.Filled.RotateRight,
                                            contentDescription = "Rotate page ${index + 1} 90 degrees",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = "Add More Pages",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                ListItem(
                    headlineContent = { Text("Import from Gallery") },
                    leadingContent = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onAddFromGallery()
                    }
                )
                ListItem(
                    headlineContent = { Text("Scan with Camera") },
                    leadingContent = { Icon(Icons.Filled.CameraAlt, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onAddFromCamera()
                    }
                )
            }
        }
    }

    if (showBatchFilterDialog) {
        AlertDialog(
            onDismissRequest = { showBatchFilterDialog = false },
            title = { Text("Batch Document Filter") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DocumentFilter.entries.forEach { filter ->
                        ListItem(
                            headlineContent = { Text(filter.label) },
                            modifier = Modifier.clickable {
                                workspaceViewModel.applyFilterToAll(filter)
                                showBatchFilterDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBatchFilterDialog = false }) { Text("Close") }
            }
        )
    }

    if (showConvertSheet) {
        ConvertSettingsSheet(
            container = container,
            workspaceViewModel = workspaceViewModel,
            onDismiss = { showConvertSheet = false },
            onSuccess = { doc ->
                showConvertSheet = false
                onConversionSuccess(doc)
            }
        )
    }
    }
}
