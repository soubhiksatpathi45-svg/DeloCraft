package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.rememberAsyncImagePainter
import com.example.ui.components.DeloDropdownMenu
import com.example.ui.components.DeloDropdownMenuItem
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalDeloPalette
import com.example.ui.viewmodel.SharedWorkspaceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PickedCandidate(
    val uri: Uri,
    val displayName: String,
    val bucket: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryPickerScreen(
    appendMode: Boolean,
    workspaceViewModel: SharedWorkspaceViewModel,
    onBack: () -> Unit,
    onImported: () -> Unit,
    onOpenCamera: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val candidates = remember { mutableStateListOf<PickedCandidate>() }
    val orderedSelection = remember { mutableStateListOf<Uri>() }
    var activeBucket by remember { mutableStateOf("All Images") }
    var showBucketMenu by remember { mutableStateOf(false) }
    var previewUri by remember { mutableStateOf<Uri?>(null) }
    val isDark = LocalDeloDarkTheme.current

    fun ingestUris(uris: List<Uri>, defaultBucket: String) {
        if (uris.isEmpty()) return
        val existingUris = candidates.mapTo(mutableSetOf()) { it.uri }
        val toQuery = uris.filter { it !in existingUris }.distinct()
        scope.launch {
            val resolved = if (toQuery.isEmpty()) {
                emptyList()
            } else {
                withContext(Dispatchers.IO) {
                    toQuery.map { uri ->
                        var name = "Photo"
                        runCatching {
                            context.contentResolver.query(
                                uri,
                                arrayOf(OpenableColumns.DISPLAY_NAME),
                                null,
                                null,
                                null
                            )?.use { c ->
                                if (c.moveToFirst()) {
                                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (idx >= 0) name = c.getString(idx) ?: name
                                }
                            }
                        }
                        val inferredBucket = when {
                            name.contains("screenshot", ignoreCase = true) -> "Screenshots"
                            name.contains("wa", ignoreCase = true) -> "WhatsApp Images"
                            else -> defaultBucket
                        }
                        PickedCandidate(uri, name, inferredBucket)
                    }
                }
            }
            for (candidate in resolved) {
                if (candidates.none { it.uri == candidate.uri }) {
                    candidates.add(candidate)
                }
            }
            for (uri in uris) {
                if (uri !in orderedSelection) {
                    orderedSelection.add(uri)
                }
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(100)
    ) { uris ->
        ingestUris(uris, "Camera / Photos")
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        ingestUris(uris, "Downloads / Files")
    }

    val buckets = remember(candidates.size) {
        listOf("All Images") + candidates.map { it.bucket }.distinct()
    }
    val visibleCandidates = remember(candidates.size, activeBucket) {
        if (activeBucket == "All Images") candidates.toList()
        else candidates.filter { it.bucket == activeBucket }
    }

    val palette = LocalDeloPalette.current
    val scheme = MaterialTheme.colorScheme
    val bottomSurface = palette.barBg(isDark)
    val cameraTileBg = if (isDark) palette.darkCardFill else scheme.primaryContainer.copy(alpha = 0.72f)
    val cameraTileTint = scheme.primary

    LiquidGlassBackdrop {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Image Selection",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("gallery_launch_photo_picker")
                        ) {
                            Icon(
                                Icons.Filled.GridView,
                                contentDescription = "Pick more photos",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            },
            bottomBar = {
                Surface(
                    tonalElevation = if (isDark) 0.dp else 4.dp,
                    shadowElevation = if (isDark) 0.dp else 8.dp,
                    color = bottomSurface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        // Selected thumbnail strip (mirrors reference video 0:04)
                        AnimatedVisibility(
                            visible = orderedSelection.isNotEmpty(),
                            enter = expandVertically(tween(280, easing = DeloMotion.SilkEase)) + fadeIn(tween(240, easing = DeloMotion.SilkEase)),
                            exit = shrinkVertically(tween(220, easing = DeloMotion.AppleEase)) + fadeOut(tween(180, easing = DeloMotion.AppleEase))
                        ) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isDark) palette.darkCardFill else scheme.surfaceVariant.copy(alpha = 0.65f))
                            ) {
                                items(orderedSelection.toList(), key = { "sel_$it" }) { uri ->
                                    Box(
                                        modifier = Modifier.size(58.dp)
                                    ) {
                                        Image(
                                            painter = rememberAsyncImagePainter(model = uri),
                                            contentDescription = "Selected photo",
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                                    RoundedCornerShape(8.dp)
                                                ),
                                            contentScale = ContentScale.Crop
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .minimumInteractiveRemoveTarget {
                                                    orderedSelection.remove(uri)
                                                }
                                        ) {
                                            Surface(
                                                color = Color.Black.copy(alpha = 0.72f),
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .padding(2.dp)
                                                    .size(20.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Filled.Close,
                                                        contentDescription = "Remove photo",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Bottom bar: Album Dropdown + IMPORT (N) pill button
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box {
                                val arrowRotation by animateFloatAsState(
                                    targetValue = if (showBucketMenu) 180f else 0f,
                                    animationSpec = tween(180, easing = DeloMotion.AppleEase),
                                    label = "bucket_dropdown_arrow"
                                )
                                TextButton(onClick = { showBucketMenu = true }) {
                                    Text(
                                        text = activeBucket,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Filled.ArrowDropDown,
                                        contentDescription = "Choose album",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .graphicsLayer { rotationZ = arrowRotation }
                                    )
                                }
                                DeloDropdownMenu(
                                    expanded = showBucketMenu,
                                    onDismissRequest = { showBucketMenu = false }
                                ) {
                                    buckets.forEach { bucket ->
                                        DeloDropdownMenuItem(
                                            text = bucket,
                                            selected = bucket == activeBucket,
                                            leadingIcon = if (bucket == "All Images") {
                                                Icons.Filled.PhotoLibrary
                                            } else {
                                                Icons.Filled.Folder
                                            },
                                            onClick = {
                                                activeBucket = bucket
                                                showBucketMenu = false
                                            }
                                        )
                                    }
                                    DeloDropdownMenuItem(
                                        text = "Browse Folders…",
                                        selected = false,
                                        leadingIcon = Icons.Filled.FolderOpen,
                                        onClick = {
                                            showBucketMenu = false
                                            filePickerLauncher.launch(
                                                arrayOf("image/jpeg", "image/png", "image/webp", "image/bmp", "image/heic", "image/*")
                                            )
                                        }
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    workspaceViewModel.addUris(
                                        orderedSelection.toList(),
                                        replaceExisting = !appendMode && workspaceViewModel.images.value.isEmpty()
                                    )
                                    onImported()
                                },
                                enabled = orderedSelection.isNotEmpty(),
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                                ),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                                modifier = Modifier.testTag("gallery_import_cta")
                            ) {
                                Text(
                                    text = "IMPORT (${orderedSelection.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                val adaptive = rememberDeloAdaptiveLayout(maxWidth, maxHeight)
                val cols = adaptive.galleryColumns.coerceAtLeast(3)

                Column(
                    modifier = Modifier
                        .widthIn(max = 1200.dp)
                        .fillMaxSize()
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(cols),
                        contentPadding = PaddingValues(
                            horizontal = 10.dp,
                            vertical = 8.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        // Slot 0: Inline Camera Tile (exact match to reference video 0:01)
                        item(key = "camera_slot") {
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(cameraTileBg)
                                    .border(
                                        1.dp,
                                        if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable(onClick = onOpenCamera)
                                    .testTag("gallery_camera_tile"),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CameraAlt,
                                        contentDescription = "Open camera scanner",
                                        tint = cameraTileTint,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                        }

                        // Slot 1 (when empty): Quick Photo Picker card right inside grid
                        if (visibleCandidates.isEmpty()) {
                            item(key = "pick_photos_slot") {
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PhotoLibrary,
                                            contentDescription = "Pick photos",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Text(
                                            text = "Pick Photos",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            item(key = "browse_folders_slot") {
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant,
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            filePickerLauncher.launch(
                                                arrayOf("image/jpeg", "image/png", "image/webp", "image/bmp", "image/heic", "image/*")
                                            )
                                        }
                                        .testTag("gallery_launch_file_picker"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.FolderOpen,
                                            contentDescription = "Browse folders",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Text(
                                            text = "Folders",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        items(visibleCandidates, key = { it.uri.toString() }) { item ->
                            val orderIdx = orderedSelection.indexOf(item.uri)
                            val isSelected = orderIdx >= 0
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (isSelected) 3.dp else 0.5.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        if (isSelected) {
                                            orderedSelection.remove(item.uri)
                                        } else {
                                            orderedSelection.add(item.uri)
                                        }
                                    }
                            ) {
                                Image(
                                    painter = rememberAsyncImagePainter(model = item.uri),
                                    contentDescription = item.displayName,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )

                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                                    )
                                }

                                // Top-right badge: Numbered pill when selected, Expand preview button when unselected
                                if (isSelected) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "${orderIdx + 1}",
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                } else {
                                    IconButton(
                                        onClick = { previewUri = item.uri },
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.55f),
                                            shape = CircleShape,
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.OpenInFull,
                                                    contentDescription = "Preview image",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (visibleCandidates.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Select photos in order using Photo Picker or snap directly with the camera.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        filePickerLauncher.launch(
                                            arrayOf("image/jpeg", "image/png", "image/webp", "image/bmp", "image/heic", "image/*")
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Browse")
                                }
                                Button(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pick Photos")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewUri?.let { uri ->
        Dialog(
            onDismissRequest = { previewUri = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                Image(
                    painter = rememberAsyncImagePainter(model = uri),
                    contentDescription = "Full image preview",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
                IconButton(
                    onClick = { previewUri = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close preview", tint = Color.White)
                }
            }
        }
    }
}

private fun Modifier.minimumInteractiveRemoveTarget(onClick: () -> Unit): Modifier =
    this
        .size(48.dp)
        .clickable(onClick = onClick)
