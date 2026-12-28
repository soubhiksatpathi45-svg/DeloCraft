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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.domain.model.ConversionConfig
import com.example.domain.model.DocumentFilter
import com.example.domain.model.PdfDocument
import com.example.domain.model.SortDirection
import com.example.domain.model.SortField
import com.example.domain.model.SortOption
import com.example.ui.components.DeloDropdownMenu
import com.example.ui.components.DeloDropdownMenuItem
import com.example.ui.components.EmptyDocumentsState
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloMotionProfile
import com.example.ui.theme.LocalDeloDarkTheme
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
    val currentImages by rememberUpdatedState(images)
    val draftConfig by workspaceViewModel.draftConfig.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val isDark = LocalDeloDarkTheme.current

    var showAddSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var lastSortOption by remember { mutableStateOf<SortOption?>(null) }
    var showBatchFilterDialog by remember { mutableStateOf(false) }
    var showConvertSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    val defaultFileName = remember { container.storageHelper.defaultPdfFileName() }
    val activeTitle = draftConfig?.fileName?.takeIf { it.isNotBlank() } ?: defaultFileName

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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showRenameDialog = true }
                                .padding(horizontal = 4.dp, vertical = 6.dp)
                                .testTag("workspace_title_rename")
                        ) {
                            Text(
                                text = activeTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Rename PDF",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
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
                            Box {
                                IconButton(
                                    onClick = { showSortMenu = true },
                                    modifier = Modifier.testTag("workspace_sort_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Sort,
                                        contentDescription = "Sort pages"
                                    )
                                }
                                DeloDropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false }
                                ) {
                                    val nameAsc = SortOption(SortField.NAME, SortDirection.ASCENDING)
                                    val dateDesc = SortOption(SortField.MODIFIED_DATE, SortDirection.DESCENDING)
                                    val sizeDesc = SortOption(SortField.FILE_SIZE, SortDirection.DESCENDING)
                                    DeloDropdownMenuItem(
                                        text = "Name (A → Z)",
                                        selected = lastSortOption == nameAsc,
                                        leadingIcon = Icons.Filled.SortByAlpha,
                                        onClick = {
                                            lastSortOption = nameAsc
                                            workspaceViewModel.sortImages(nameAsc)
                                            showSortMenu = false
                                        }
                                    )
                                    DeloDropdownMenuItem(
                                        text = "Date (Newest)",
                                        selected = lastSortOption == dateDesc,
                                        leadingIcon = Icons.Filled.Schedule,
                                        onClick = {
                                            lastSortOption = dateDesc
                                            workspaceViewModel.sortImages(dateDesc)
                                            showSortMenu = false
                                        }
                                    )
                                    DeloDropdownMenuItem(
                                        text = "Size (Largest)",
                                        selected = lastSortOption == sizeDesc,
                                        leadingIcon = Icons.Filled.Storage,
                                        onClick = {
                                            lastSortOption = sizeDesc
                                            workspaceViewModel.sortImages(sizeDesc)
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.testTag("workspace_more_menu")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = "More options"
                                    )
                                }
                                DeloDropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    DeloDropdownMenuItem(
                                        text = "Filter All",
                                        leadingIcon = Icons.Filled.Tune,
                                        onClick = {
                                            showMoreMenu = false
                                            showBatchFilterDialog = true
                                        }
                                    )
                                    DeloDropdownMenuItem(
                                        text = "PDF Options",
                                        leadingIcon = Icons.Filled.Tune,
                                        onClick = {
                                            showMoreMenu = false
                                            showConvertSheet = true
                                        }
                                    )
                                    DeloDropdownMenuItem(
                                        text = "Clear Workspace",
                                        leadingIcon = Icons.Filled.DeleteSweep,
                                        onClick = {
                                            showMoreMenu = false
                                            workspaceViewModel.clearWorkspace()
                                        }
                                    )
                                }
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
                        tonalElevation = if (isDark) 2.dp else 4.dp,
                        shadowElevation = 8.dp,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 880.dp)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Compact circular + button
                                Surface(
                                    onClick = { showAddSheet = true },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .size(50.dp)
                                        .border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                        .testTag("workspace_add_more")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = "Add more images",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                // Full-width primary pill CTA
                                Button(
                                    onClick = { showConvertSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("workspace_convert_cta"),
                                    shape = CircleShape
                                ) {
                                    val nup = draftConfig?.let {
                                        (it.effectiveCols * it.effectiveRows).coerceAtLeast(1)
                                    } ?: 1
                                    val ctaLabel = if (nup > 1) {
                                        val sheets = ((images.size + nup - 1) / nup).coerceAtLeast(1)
                                        "Convert to PDF ($sheets sheets)"
                                    } else {
                                        "Convert to PDF"
                                    }
                                    val motion = LocalDeloMotionProfile.current
                                    AnimatedContent(
                                        targetState = ctaLabel,
                                        transitionSpec = { DeloMotion.fadeThroughSpec(motion) },
                                        label = "workspace_cta_label"
                                    ) { labelText ->
                                        Text(
                                            text = labelText,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            LaunchedEffect(images) {
                val activeIds = images.mapTo(mutableSetOf()) { it.id }
                itemBounds.keys.retainAll(activeIds)
            }
            if (images.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyDocumentsState(
                        title = "No pages yet",
                        subtitle = "Add photos or scan a page to get started.",
                        primaryActionLabel = "Pick Photos",
                        onPrimaryAction = onAddFromGallery,
                        secondaryActionLabel = "Scan Pages",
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
                            vertical = 14.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .widthIn(max = 1160.dp)
                            .fillMaxSize()
                    ) {
                        itemsIndexed(
                            items = images,
                            key = { _, item -> item.id },
                            contentType = { _, _ -> "workspace_page_card" }
                        ) { index, item ->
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
                                    .animateItem(
                                        fadeInSpec = tween(260, easing = DeloMotion.SilkEase),
                                        placementSpec = if (isDragging) null else DeloMotion.snappySpring(),
                                        fadeOutSpec = tween(180, easing = DeloMotion.AppleEase)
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
                                                val currentBounds = itemBounds[item.id]
                                                    ?: return@detectDragGesturesAfterLongPress
                                                val center = currentBounds.center + dragOffset
                                                val liveList = currentImages
                                                val curIdx = liveList.indexOfFirst { it.id == item.id }
                                                if (curIdx < 0) return@detectDragGesturesAfterLongPress

                                                val targetEntry = itemBounds.entries.firstOrNull { (otherId, rect) ->
                                                    otherId != item.id && rect.contains(center)
                                                }
                                                if (targetEntry != null) {
                                                    val targetIdx = liveList.indexOfFirst { it.id == targetEntry.key }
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
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        val liveIdx = currentImages.indexOfFirst { it.id == item.id }
                                        if (liveIdx >= 0) onOpenEditor(liveIdx)
                                    },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(
                                    defaultElevation = if (isDark) 0.dp else 2.dp
                                )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.74f)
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

                                    // Quick rotate button (top-left, 48dp touch target)
                                    IconButton(
                                        onClick = { workspaceViewModel.rotateImage90(item.id) },
                                        modifier = Modifier.align(Alignment.TopStart)
                                    ) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.52f),
                                            shape = CircleShape,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.RotateRight,
                                                    contentDescription = "Rotate page ${index + 1}",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Delete quick button (top-right, 48dp touch target)
                                    IconButton(
                                        onClick = { workspaceViewModel.removeImage(item.id) },
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.58f),
                                            shape = CircleShape,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = "Remove page ${index + 1}",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Dark translucent bottom filename strip matching reference video
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(
                                                        Color.Transparent,
                                                        Color.Black.copy(alpha = 0.72f),
                                                        Color.Black.copy(alpha = 0.86f)
                                                    )
                                                )
                                            )
                                            .padding(horizontal = 10.dp, vertical = 9.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "${index + 1}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                            Text(
                                                text = item.displayName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.92f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (item.editConfig.filter != DocumentFilter.ORIGINAL) {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = item.editConfig.filter.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Trailing dashed "+ Add Images" card inside the grid
                        item(key = "workspace_add_images_card", contentType = "add_card") {
                            val dashColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.74f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .drawBehind {
                                        drawRoundRect(
                                            color = dashColor,
                                            style = Stroke(
                                                width = 1.6.dp.toPx(),
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f))
                                            ),
                                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                                        )
                                    }
                                    .clickable { showAddSheet = true }
                                    .testTag("workspace_add_images_grid_card"),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        shape = CircleShape,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = "Add images",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Add Images",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var nameInput by remember(activeTitle) { mutableStateOf(activeTitle) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename PDF") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("File name") },
                    suffix = { Text(".pdf") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = nameInput.trim().removeSuffix(".pdf").trim()
                        if (cleaned.isNotEmpty()) {
                            val current = draftConfig ?: ConversionConfig(fileName = cleaned)
                            workspaceViewModel.updateDraftConfig(current.copy(fileName = cleaned))
                        }
                        showRenameDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAddSheet) {
        val addPalette = com.example.ui.theme.LocalDeloPalette.current
        val addDark = com.example.ui.theme.LocalDeloDarkTheme.current
        val addScheme = MaterialTheme.colorScheme
        val addSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = addSheetState,
            containerColor = addPalette.cardFill(addDark),
            contentColor = addScheme.onSurface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = addScheme.onSurfaceVariant.copy(alpha = 0.42f)) },
            modifier = Modifier.statusBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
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
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onAddFromGallery()
                    }
                )
                ListItem(
                    headlineContent = { Text("Scan with Camera") },
                    leadingContent = { Icon(Icons.Filled.CameraAlt, contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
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
            title = { Text("Apply Filter to All Pages") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    DocumentFilter.EditorStrip.forEach { filter ->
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
