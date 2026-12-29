package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AllInbox
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import com.example.ui.components.DeloShimmerBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.HomeTab
import com.example.domain.model.PdfDocument
import com.example.domain.model.SortDirection
import com.example.domain.model.SortField
import com.example.domain.model.SortOption
import com.example.engine.AppReleaseInfo
import com.example.engine.AppUpdateChecker
import com.example.engine.UpdateCheckResult
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.BottomSection
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.DeloAdaptiveLayout
import com.example.ui.components.DeloDropdownMenu
import com.example.ui.components.DeloDropdownMenuItem
import com.example.ui.components.DeloToolId
import com.example.ui.components.EmptyDocumentsState
import com.example.ui.components.FileDetailsDialog
import com.example.ui.components.HighlightedFilename
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassBottomBar
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassCircleWell
import com.example.ui.components.LiquidGlassNavigationRail
import com.example.ui.components.PdfListItemCard
import com.example.ui.components.PdfRowContainer
import com.example.ui.components.PdfThumbnailBox
import com.example.ui.components.RenamePdfDialog
import com.example.ui.components.ToolArtworkIcon
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalDeloMotionProfile
import com.example.ui.theme.LocalDeloPalette
import com.example.ui.theme.LocalReducedGlassEffects
import com.example.ui.viewmodel.SharedWorkspaceViewModel

private val AppleRowPlacementSpring = spring<IntOffset>(
    dampingRatio = 0.90f,
    stiffness = 380f
)
private val AppleRowFadeInSpec = tween<Float>(durationMillis = 220, easing = DeloMotion.IosEase)
private val AppleRowFadeOutSpec = tween<Float>(durationMillis = 140, easing = DeloMotion.AppleEase)
private val GridCardShape = RoundedCornerShape(16.dp)

@Composable
private fun rememberScrollSettleAwaiter(isScrollInProgress: () -> Boolean): suspend () -> Unit {
    val settledFlow = remember { MutableStateFlow(!isScrollInProgress()) }
    LaunchedEffect(isScrollInProgress) {
        snapshotFlow { isScrollInProgress() }
            .distinctUntilChanged()
            .collectLatest { scrolling ->
                if (scrolling) {
                    settledFlow.value = false
                } else {
                    delay(90L)
                    settledFlow.value = true
                }
            }
    }
    return remember(settledFlow) {
        suspend {
            if (!settledFlow.value) {
                settledFlow.first { it }
            }
        }
    }
}

private fun Modifier.appleScrollEdgeEffect(
    listState: LazyListState,
    itemKey: Any,
    reducedEffects: Boolean
): Modifier {
    if (reducedEffects) return this
    return this.graphicsLayer {
        val layoutInfo = listState.layoutInfo
        val vpStart = layoutInfo.viewportStartOffset.toFloat()
        val vpEnd = layoutInfo.viewportEndOffset.toFloat()
        val vpHeight = (vpEnd - vpStart).coerceAtLeast(1f)
        val items = layoutInfo.visibleItemsInfo
        var matchedTop = Float.NaN
        var matchedHeight = 0f
        for (i in items.indices) {
            val info = items[i]
            if (info.key == itemKey) {
                matchedTop = info.offset.toFloat()
                matchedHeight = info.size.toFloat()
                break
            }
        }
        if (matchedTop.isNaN() || matchedHeight <= 0f) {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
            translationY = 0f
            return@graphicsLayer
        }
        val matchedBottom = matchedTop + matchedHeight
        val bottomBand = (vpHeight * 0.14f).coerceAtLeast(1f)
        val topBand = (vpHeight * 0.10f).coerceAtLeast(1f)
        val bottomOverlap = vpEnd - matchedTop
        val topOverlap = matchedBottom - vpStart

        when {
            bottomOverlap < bottomBand -> {
                val raw = (bottomOverlap / bottomBand).coerceIn(0f, 1f)
                val eased = raw * raw * (3f - 2f * raw)
                val s = 0.985f + (1f - 0.985f) * eased
                scaleX = s
                scaleY = s
                alpha = 0.88f + (1f - 0.88f) * eased
                translationY = (1f - eased) * 6f * density
            }
            topOverlap < topBand -> {
                val raw = (topOverlap / topBand).coerceIn(0f, 1f)
                val eased = raw * raw * (3f - 2f * raw)
                val s = 0.988f + (1f - 0.988f) * eased
                scaleX = s
                scaleY = s
                alpha = 0.90f + (1f - 0.90f) * eased
                translationY = -(1f - eased) * 3f * density
            }
            else -> {
                scaleX = 1f
                scaleY = 1f
                alpha = 1f
                translationY = 0f
            }
        }
    }
}

private fun Modifier.appleScrollEdgeEffect(
    gridState: LazyGridState,
    itemKey: Any,
    reducedEffects: Boolean
): Modifier {
    if (reducedEffects) return this
    return this.graphicsLayer {
        val layoutInfo = gridState.layoutInfo
        val vpStart = layoutInfo.viewportStartOffset.toFloat()
        val vpEnd = layoutInfo.viewportEndOffset.toFloat()
        val vpHeight = (vpEnd - vpStart).coerceAtLeast(1f)
        val items = layoutInfo.visibleItemsInfo
        var matchedTop = Float.NaN
        var matchedHeight = 0f
        for (i in items.indices) {
            val info = items[i]
            if (info.key == itemKey) {
                matchedTop = info.offset.y.toFloat()
                matchedHeight = info.size.height.toFloat()
                break
            }
        }
        if (matchedTop.isNaN() || matchedHeight <= 0f) {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
            translationY = 0f
            return@graphicsLayer
        }
        val matchedBottom = matchedTop + matchedHeight
        val bottomBand = (vpHeight * 0.14f).coerceAtLeast(1f)
        val topBand = (vpHeight * 0.10f).coerceAtLeast(1f)
        val bottomOverlap = vpEnd - matchedTop
        val topOverlap = matchedBottom - vpStart

        when {
            bottomOverlap < bottomBand -> {
                val raw = (bottomOverlap / bottomBand).coerceIn(0f, 1f)
                val eased = raw * raw * (3f - 2f * raw)
                val s = 0.985f + (1f - 0.985f) * eased
                scaleX = s
                scaleY = s
                alpha = 0.88f + (1f - 0.88f) * eased
                translationY = (1f - eased) * 6f * density
            }
            topOverlap < topBand -> {
                val raw = (topOverlap / topBand).coerceIn(0f, 1f)
                val eased = raw * raw * (3f - 2f * raw)
                val s = 0.988f + (1f - 0.988f) * eased
                scaleX = s
                scaleY = s
                alpha = 0.90f + (1f - 0.90f) * eased
                translationY = -(1f - eased) * 3f * density
            }
            else -> {
                scaleX = 1f
                scaleY = 1f
                alpha = 1f
                translationY = 0f
            }
        }
    }
}

private val HomeQuickTools = listOf(
    DeloToolId.IMAGE_TO_PDF,
    DeloToolId.SMART_SCAN,
    DeloToolId.IMPORT_PDF,
    DeloToolId.COMPRESS,
    DeloToolId.PDF_TO_JPG,
    DeloToolId.MERGE_PDF,
    DeloToolId.DOCX_TO_PDF,
    DeloToolId.MORE
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    homeViewModel: HomeViewModel,
    workspaceViewModel: SharedWorkspaceViewModel,
    onNavigateToGallery: () -> Unit,
    onNavigateToCamera: (startInIdCardMode: Boolean) -> Unit,
    onNavigateToWorkspace: () -> Unit,
    onNavigateToReader: (Long) -> Unit,
    onNavigateToAnnotator: (docId: Long, initialToolName: String?) -> Unit,
    onNavigateToTools: (Int, Long, Boolean) -> Unit,
    onNavigateToToolsHub: () -> Unit,
    onNavigateToSettings: (initialTab: Int) -> Unit,
    onNavigateToCameraTranslate: () -> Unit = {},
    onNavigateToHandwriting: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val prefs by homeViewModel.preferences.collectAsStateWithLifecycle()
    val motion = LocalDeloMotionProfile.current
    val snapshot by homeViewModel.listSnapshot.collectAsStateWithLifecycle()
    val rows = snapshot.rows
    val docs = snapshot.docs
    val homeRows = snapshot.allRows
    val homeDocs = snapshot.allDocs
    val hasDraft by workspaceViewModel.hasSavedDraft.collectAsStateWithLifecycle()

    // Hoist scroll states above AnimatedContent and empty checks so positions survive tab switches & empty searches
    val homeListState = rememberLazyListState()
    val homeGridState = rememberLazyGridState()
    val filesListState = rememberLazyListState()
    val filesGridState = rememberLazyGridState()
    val filesCardGridState = rememberLazyGridState()

    val snackbarHostState = remember { SnackbarHostState() }
    var currentSection by remember { mutableStateOf(BottomSection.HOME) }
    var showFabSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var overflowDoc by remember { mutableStateOf<PdfDocument?>(null) }
    var renameTarget by remember { mutableStateOf<PdfDocument?>(null) }
    var detailsTarget by remember { mutableStateOf<PdfDocument?>(null) }
    var deleteTargets by remember { mutableStateOf<List<PdfDocument>>(emptyList()) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var hasPlayedToolsEntrance by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }

    LaunchedEffect(Unit) {
        delay(2500L)
        if (!AppUpdateChecker.shouldRunAutoCheckThisSession()) return@LaunchedEffect
        val result = AppUpdateChecker.checkForUpdates(context)
        if (result is UpdateCheckResult.UpdateAvailable &&
            result.release.tagName != AppUpdateChecker.getDismissedTag(context)
        ) {
            availableUpdate = result.release
        }
    }

    val toolController = rememberToolActionController(
        container = container,
        homeViewModel = homeViewModel,
        snackbarHostState = snackbarHostState,
        onNavigateToGallery = onNavigateToGallery,
        onNavigateToCamera = onNavigateToCamera,
        onNavigateToReader = onNavigateToReader,
        onNavigateToAnnotator = onNavigateToAnnotator,
        onNavigateToTools = onNavigateToTools,
        onNavigateToToolsHub = onNavigateToToolsHub,
        onNavigateToCameraTranslate = onNavigateToCameraTranslate,
        onNavigateToHandwriting = onNavigateToHandwriting
    )

    val safPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            homeViewModel.importExternalPdfs(uris) { first ->
                onNavigateToReader(first.id)
            }
        }
    }

    val latestSelectionMode by rememberUpdatedState(uiState.isSelectionMode)
    val latestSearchQuery by rememberUpdatedState(uiState.searchQuery)
    val latestOnNavigateToReader by rememberUpdatedState(onNavigateToReader)
    val onOpenSafPicker = remember(safPdfLauncher) {
        { safPdfLauncher.launch(arrayOf("application/pdf")) }
    }
    val onRowClick = remember(homeViewModel) {
        { doc: PdfDocument ->
            if (latestSelectionMode) {
                homeViewModel.toggleItemSelected(doc.id)
            } else {
                val q = latestSearchQuery
                if (q.isNotBlank()) {
                    homeViewModel.commitRecentSearch(q)
                }
                latestOnNavigateToReader(doc.id)
            }
        }
    }
    val onRowLongClick = remember(homeViewModel) {
        { doc: PdfDocument -> homeViewModel.toggleSelectionMode(doc.id) }
    }
    val onRowToggleFavorite = remember(homeViewModel) {
        { doc: PdfDocument -> homeViewModel.toggleFavorite(doc) }
    }
    val onRowShare = remember(container.shareAndPrintHelper) {
        { doc: PdfDocument -> container.shareAndPrintHelper.sharePdf(doc) }
    }
    val onRowMoreClick = remember {
        { doc: PdfDocument -> overflowDoc = doc }
    }
    val onToggleSelectionModeClick = remember(homeViewModel) {
        { homeViewModel.toggleSelectionMode() }
    }
    val onShowSortMenuClick = remember {
        { showSortMenu = true }
    }
    val onDismissSortMenu = remember {
        { showSortMenu = false }
    }
    val onSelectSortOption = remember(homeViewModel) {
        { option: SortOption ->
            homeViewModel.setSortOption(option)
            showSortMenu = false
        }
    }
    val onDiscardDraft = remember(workspaceViewModel) {
        { workspaceViewModel.dismissDraft() }
    }
    val onResumeDraft = remember(workspaceViewModel, onNavigateToWorkspace) {
        {
            workspaceViewModel.restoreDraftWorkspace()
            onNavigateToWorkspace()
        }
    }

    // Re-sync external file changes whenever Home resumes
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                homeViewModel.refreshDevicePdfs()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            homeViewModel.clearMessage()
        }
    }

    BackHandler(enabled = uiState.isSelectionMode || uiState.isSearchActive || currentSection == BottomSection.FILES) {
        when {
            uiState.isSelectionMode -> homeViewModel.clearSelection()
            uiState.isSearchActive -> homeViewModel.setSearchActive(false)
            currentSection == BottomSection.FILES -> currentSection = BottomSection.HOME
        }
    }

    LiquidGlassBackdrop {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptive = rememberDeloAdaptiveLayout(maxWidth, maxHeight)

            Row(modifier = Modifier.fillMaxSize()) {
                if (adaptive.useNavigationRail) {
                    LiquidGlassNavigationRail(
                        currentSection = currentSection,
                        isTv = adaptive.isTelevision,
                        onSelectSection = { section ->
                            showSortMenu = false
                            currentSection = section
                        },
                        onCreateClick = { showFabSheet = true },
                        onToolsHubClick = onNavigateToToolsHub,
                        onSettingsClick = { onNavigateToSettings(0) },
                        onPrivacyClick = { onNavigateToSettings(1) },
                        onOpenSourceClick = { onNavigateToSettings(2) }
                    )
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    contentWindowInsets = WindowInsets(0),
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        if (uiState.isSelectionMode) {
                            TopAppBar(
                                title = { Text("${uiState.selectedIds.size} selected") },
                                navigationIcon = {
                                    IconButton(onClick = { homeViewModel.clearSelection() }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Exit selection")
                                    }
                                },
                                actions = {
                                    IconButton(onClick = { homeViewModel.selectAll(docs) }) {
                                        Icon(Icons.Filled.SelectAll, contentDescription = "Select all")
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.96f),
                                    titleContentColor = MaterialTheme.colorScheme.onSecondary,
                                    navigationIconContentColor = MaterialTheme.colorScheme.onSecondary,
                                    actionIconContentColor = MaterialTheme.colorScheme.onSecondary
                                )
                            )
                        } else {
                            TopAppBar(
                                title = {
                                    AnimatedContent(
                                        targetState = currentSection,
                                        transitionSpec = { DeloMotion.fadeThroughSpec(motion) },
                                        label = "home_topbar_title"
                                    ) { section ->
                                        Text(
                                            text = if (section == BottomSection.HOME) "Home" else "Files",
                                            style = if (adaptive.isWatch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                },
                        actions = {
                            IconButton(
                                onClick = { homeViewModel.setSearchActive(!uiState.isSearchActive) },
                                modifier = Modifier.testTag("home_search_button")
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = "Search PDFs")
                            }
                            AnimatedVisibility(
                                visible = currentSection == BottomSection.FILES && !adaptive.isWatch,
                                enter = fadeIn(tween(180, delayMillis = 40, easing = DeloMotion.IosEase)) +
                                    expandHorizontally(tween(200, easing = DeloMotion.IosEase)),
                                exit = fadeOut(tween(110, easing = DeloMotion.AppleEase)) +
                                    shrinkHorizontally(tween(160, easing = DeloMotion.AppleEase))
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box {
                                        IconButton(
                                            onClick = { showSortMenu = true },
                                            modifier = Modifier.testTag("home_sort_button")
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort PDFs")
                                        }
                                        SortDropdownMenu(
                                            expanded = showSortMenu,
                                            current = uiState.sortOption,
                                            onSelect = {
                                                homeViewModel.setSortOption(it)
                                                showSortMenu = false
                                            },
                                            onDismiss = { showSortMenu = false }
                                        )
                                    }
                                    IconButton(
                                        onClick = { homeViewModel.toggleGridView() },
                                        modifier = Modifier.testTag("home_view_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (uiState.isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                                            contentDescription = if (uiState.isGridView) "Switch to list view" else "Switch to grid view"
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onNavigateToSettings(0) },
                                modifier = Modifier.testTag("home_settings_button")
                            ) {
                                Icon(Icons.Filled.Settings, contentDescription = "Settings")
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
                },
                bottomBar = {
                    if (uiState.isSelectionMode) {
                        BottomAppBar(
                            modifier = Modifier.navigationBarsPadding(),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
                        ) {
                            val selectedDocs = docs.filter { it.id in uiState.selectedIds }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                TextButton(
                                    onClick = { container.shareAndPrintHelper.shareMultiplePdfs(selectedDocs) },
                                    enabled = selectedDocs.isNotEmpty()
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Share")
                                }
                                TextButton(
                                    onClick = { showMergeDialog = true },
                                    enabled = selectedDocs.size >= 2
                                ) {
                                    Icon(Icons.Filled.MergeType, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Merge")
                                }
                                TextButton(
                                    onClick = { homeViewModel.favoriteSelected(docs) },
                                    enabled = selectedDocs.isNotEmpty()
                                ) {
                                    Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Star")
                                }
                                TextButton(
                                    onClick = { deleteTargets = selectedDocs },
                                    enabled = selectedDocs.isNotEmpty()
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Delete", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    } else if (!adaptive.useNavigationRail) {
                        LiquidGlassBottomBar(
                            currentSection = currentSection,
                            onSelectSection = { section ->
                                showSortMenu = false
                                currentSection = section
                            },
                            onCreateClick = { showFabSheet = true },
                            isWatch = adaptive.isWatch
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .then(
                                if (adaptive.contentMaxWidth != Dp.Unspecified) {
                                    Modifier.widthIn(max = adaptive.contentMaxWidth)
                                } else {
                                    Modifier
                                }
                            )
                            .fillMaxSize()
                    ) {
                        // Fixed-height slot prevents list jumping when background sync toggles.
                        Box(modifier = Modifier.fillMaxWidth().height(3.dp)) {
                            if (uiState.isSyncing) {
                                DeloShimmerBar(height = 3.dp)
                            }
                        }
                        // Subtle Apple-style scroll-linked hairline divider under header chrome.
                        val activeHairlineDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.75.dp)
                                .graphicsLayer {
                                    val scrolled = when (currentSection) {
                                        BottomSection.HOME -> if (adaptive.pdfListColumns > 1) {
                                            homeGridState.firstVisibleItemIndex > 0 || homeGridState.firstVisibleItemScrollOffset > 8
                                        } else {
                                            homeListState.firstVisibleItemIndex > 0 || homeListState.firstVisibleItemScrollOffset > 8
                                        }
                                        BottomSection.FILES -> if (uiState.isGridView) {
                                            filesCardGridState.firstVisibleItemIndex > 0 || filesCardGridState.firstVisibleItemScrollOffset > 8
                                        } else if (adaptive.pdfListColumns > 1) {
                                            filesGridState.firstVisibleItemIndex > 0 || filesGridState.firstVisibleItemScrollOffset > 8
                                        } else {
                                            filesListState.firstVisibleItemIndex > 0 || filesListState.firstVisibleItemScrollOffset > 8
                                        }
                                    }
                                    alpha = if (scrolled) 1f else 0f
                                }
                                .background(activeHairlineDividerColor)
                        )

                // Expandable Search Bar + Recent Search Chips
                AnimatedVisibility(
                    visible = uiState.isSearchActive,
                    enter = fadeIn(DeloMotion.smoothTween((motion.colorTransitionMs * 0.65f).toInt())) +
                        expandVertically(DeloMotion.smoothTween((motion.colorTransitionMs * 0.78f).toInt())),
                    exit = fadeOut(DeloMotion.smoothTween((motion.colorTransitionMs * 0.45f).toInt())) +
                        shrinkVertically(DeloMotion.smoothTween((motion.colorTransitionMs * 0.62f).toInt()))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = { homeViewModel.updateSearchQuery(it) },
                            placeholder = { Text("Search PDFs by filename…") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = {
                                    if (uiState.searchQuery.isNotEmpty()) {
                                        homeViewModel.commitRecentSearch(uiState.searchQuery)
                                        homeViewModel.updateSearchQuery("")
                                    } else {
                                        homeViewModel.setSearchActive(false)
                                    }
                                }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_search_input")
                        )
                        if (prefs.recentSearches.isNotEmpty() && uiState.searchQuery.isBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                prefs.recentSearches.forEach { term ->
                                    AssistChip(
                                        onClick = { homeViewModel.updateSearchQuery(term) },
                                        label = { Text(term) }
                                    )
                                }
                                TextButton(onClick = { homeViewModel.clearRecentSearches() }) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = currentSection,
                    transitionSpec = {
                        DeloMotion.tabSwitchSpec(
                            forward = targetState == BottomSection.FILES,
                            profile = motion
                        )
                    },
                    label = "home_section_switch"
                ) { section ->
                if (section == BottomSection.HOME) {
                    val bottomPadding = if (adaptive.useNavigationRail) 32.dp else 110.dp
                    val reducedEffects = prefs.performanceMode == com.example.domain.model.PerformanceMode.LITE
                    if (adaptive.pdfListColumns > 1) {
                        val isHomeGridScrolling = remember(homeGridState) { { homeGridState.isScrollInProgress } }
                        val waitHomeGridSettle = rememberScrollSettleAwaiter(isHomeGridScrolling)
                        LazyVerticalGrid(
                            state = homeGridState,
                            columns = GridCells.Fixed(adaptive.pdfListColumns),
                            contentPadding = PaddingValues(
                                start = adaptive.overscanHorizontalPadding,
                                end = adaptive.overscanHorizontalPadding,
                                top = 4.dp,
                                bottom = bottomPadding
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (hasDraft) {
                                item(
                                    key = "draft_banner",
                                    contentType = "draft_banner",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    DraftRecoveryBanner(
                                        onDiscard = onDiscardDraft,
                                        onResume = onResumeDraft,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                            }
                            item(
                                key = "tools_grid",
                                contentType = "tools_grid",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                HomeQuickToolsGrid(
                                    columns = adaptive.quickActionColumns,
                                    onSelectTool = toolController.launchTool,
                                    playEntrance = !hasPlayedToolsEntrance,
                                    onEntrancePlayed = { hasPlayedToolsEntrance = true },
                                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                                )
                            }
                            item(
                                key = "list_header",
                                contentType = "list_header",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                HomeAllHeader(
                                    count = homeDocs.size,
                                    sortMenuExpanded = showSortMenu && currentSection == BottomSection.HOME,
                                    currentSort = uiState.sortOption,
                                    onToggleSelectionMode = onToggleSelectionModeClick,
                                    onOpenSortMenu = onShowSortMenuClick,
                                    onSelectSortOption = onSelectSortOption,
                                    onDismissSortMenu = onDismissSortMenu
                                )
                            }
                            if (homeRows.isEmpty()) {
                                item(
                                    key = "empty_state",
                                    contentType = "empty_state",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    HomeEmptyStateBox(
                                        uiState = uiState,
                                        isFilesSection = false,
                                        onNavigateToGallery = onNavigateToGallery,
                                        onOpenSafPicker = onOpenSafPicker,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 40.dp)
                                    )
                                }
                            } else {
                                items(
                                    items = homeRows,
                                    key = { it.doc.id },
                                    contentType = { "pdf_row" }
                                ) { row ->
                                    BoundPdfListItemCard(
                                        row = row,
                                        searchQuery = uiState.searchQuery,
                                        isSelectionMode = uiState.isSelectionMode,
                                        isSelected = row.doc.id in uiState.selectedIds,
                                        renderCache = container.pdfRenderCache,
                                        isScrollInProgress = isHomeGridScrolling,
                                        waitForScrollSettle = waitHomeGridSettle,
                                        modifier = Modifier
                                            .animateItem(
                                                fadeInSpec = AppleRowFadeInSpec,
                                                placementSpec = AppleRowPlacementSpring,
                                                fadeOutSpec = AppleRowFadeOutSpec
                                            )
                                            .appleScrollEdgeEffect(homeGridState, row.doc.id, reducedEffects),
                                        onRowClick = onRowClick,
                                        onRowLongClick = onRowLongClick,
                                        onRowToggleFavorite = onRowToggleFavorite,
                                        onRowShare = onRowShare,
                                        onRowMoreClick = onRowMoreClick
                                    )
                                }
                            }
                        }
                    } else {
                        val isHomeListScrolling = remember(homeListState) { { homeListState.isScrollInProgress } }
                        val waitHomeListSettle = rememberScrollSettleAwaiter(isHomeListScrolling)
                        LazyColumn(
                            state = homeListState,
                            contentPadding = PaddingValues(
                                start = adaptive.overscanHorizontalPadding,
                                end = adaptive.overscanHorizontalPadding,
                                top = 4.dp,
                                bottom = bottomPadding
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (hasDraft) {
                                item(key = "draft_banner", contentType = "draft_banner") {
                                    DraftRecoveryBanner(
                                        onDiscard = onDiscardDraft,
                                        onResume = onResumeDraft,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                            }
                            item(key = "tools_grid", contentType = "tools_grid") {
                                HomeQuickToolsGrid(
                                    columns = adaptive.quickActionColumns,
                                    onSelectTool = toolController.launchTool,
                                    playEntrance = !hasPlayedToolsEntrance,
                                    onEntrancePlayed = { hasPlayedToolsEntrance = true },
                                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                                )
                            }
                            item(key = "list_header", contentType = "list_header") {
                                HomeAllHeader(
                                    count = homeDocs.size,
                                    sortMenuExpanded = showSortMenu && currentSection == BottomSection.HOME,
                                    currentSort = uiState.sortOption,
                                    onToggleSelectionMode = onToggleSelectionModeClick,
                                    onOpenSortMenu = onShowSortMenuClick,
                                    onSelectSortOption = onSelectSortOption,
                                    onDismissSortMenu = onDismissSortMenu
                                )
                            }
                            if (homeRows.isEmpty()) {
                                item(key = "empty_state", contentType = "empty_state") {
                                    HomeEmptyStateBox(
                                        uiState = uiState,
                                        isFilesSection = false,
                                        onNavigateToGallery = onNavigateToGallery,
                                        onOpenSafPicker = onOpenSafPicker,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 40.dp)
                                    )
                                }
                            } else {
                                items(
                                    items = homeRows,
                                    key = { it.doc.id },
                                    contentType = { "pdf_row" }
                                ) { row ->
                                    BoundPdfListItemCard(
                                        row = row,
                                        searchQuery = uiState.searchQuery,
                                        isSelectionMode = uiState.isSelectionMode,
                                        isSelected = row.doc.id in uiState.selectedIds,
                                        renderCache = container.pdfRenderCache,
                                        isScrollInProgress = isHomeListScrolling,
                                        waitForScrollSettle = waitHomeListSettle,
                                        modifier = Modifier
                                            .animateItem(
                                                fadeInSpec = AppleRowFadeInSpec,
                                                placementSpec = AppleRowPlacementSpring,
                                                fadeOutSpec = AppleRowFadeOutSpec
                                            )
                                            .appleScrollEdgeEffect(homeListState, row.doc.id, reducedEffects),
                                        onRowClick = onRowClick,
                                        onRowLongClick = onRowLongClick,
                                        onRowToggleFavorite = onRowToggleFavorite,
                                        onRowShare = onRowShare,
                                        onRowMoreClick = onRowMoreClick
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Files Tab: 4 Category Tabs (All PDFs | Created | Recent | Favorites) + Grid/List
                    Column(modifier = Modifier.fillMaxSize()) {
                        AnimatedVisibility(
                            visible = hasDraft,
                            enter = fadeIn(DeloMotion.smoothTween((motion.colorTransitionMs * 0.65f).toInt())) +
                                expandVertically(DeloMotion.smoothTween((motion.colorTransitionMs * 0.78f).toInt())),
                            exit = fadeOut(DeloMotion.smoothTween((motion.colorTransitionMs * 0.45f).toInt())) +
                                shrinkVertically(DeloMotion.smoothTween((motion.colorTransitionMs * 0.62f).toInt()))
                        ) {
                            DraftRecoveryBanner(
                                onDiscard = onDiscardDraft,
                                onResume = onResumeDraft,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }

                        PrimaryTabRow(
                            selectedTabIndex = uiState.selectedTab.ordinal,
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onBackground
                        ) {
                            HomeTab.entries.forEach { tab ->
                                val isSelected = uiState.selectedTab == tab
                                val tabIcon = when (tab) {
                                    HomeTab.ALL -> Icons.Filled.AllInbox
                                    HomeTab.CREATED -> Icons.Filled.NoteAdd
                                    HomeTab.RECENT -> Icons.Filled.History
                                    HomeTab.FAVORITES -> Icons.Filled.Bookmark
                                }
                                val iconScale by animateFloatAsState(
                                    targetValue = if (isSelected) 1.05f else 1f,
                                    animationSpec = motion.snappySpring(),
                                    label = "home_tab_icon_${tab.name}"
                                )
                                Tab(
                                    selected = isSelected,
                                    onClick = { homeViewModel.selectTab(tab) },
                                    selectedContentColor = MaterialTheme.colorScheme.primary,
                                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    icon = if (!adaptive.isWatch) {
                                        {
                                            Icon(
                                                imageVector = tabIcon,
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .graphicsLayer {
                                                        val s = iconScale.coerceAtLeast(0.6f)
                                                        scaleX = s
                                                        scaleY = s
                                                    }
                                            )
                                        }
                                    } else null,
                                    text = {
                                        Text(
                                            text = if (adaptive.isWatch) tab.label.take(4) else tab.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("home_tab_${tab.name.lowercase()}")
                                )
                            }
                        }

                        if (!adaptive.isWatch) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = adaptive.overscanHorizontalPadding,
                                        vertical = 8.dp
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AssistChip(
                                    onClick = onOpenSafPicker,
                                    leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    label = { Text("Import PDF") },
                                    modifier = Modifier.testTag("chip_import_pdf")
                                )
                                AssistChip(
                                    onClick = onNavigateToToolsHub,
                                    leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    label = { Text("All Tools") },
                                    modifier = Modifier.testTag("chip_pdf_tools")
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Text(
                                    text = "${docs.size} PDF${if (docs.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        AnimatedContent(
                            targetState = (docs.isEmpty() || !uiState.isGridView),
                            transitionSpec = { DeloMotion.viewToggleSpec(motion) },
                            label = "files_view_mode"
                        ) { useListView ->
                            if (useListView) {
                                HomeDocumentList(
                                    rows = rows,
                                    uiState = uiState,
                                    adaptive = adaptive,
                                    container = container,
                                    listState = filesListState,
                                    gridState = filesGridState,
                                    onNavigateToGallery = onNavigateToGallery,
                                    onOpenSafPicker = onOpenSafPicker,
                                    onRowClick = onRowClick,
                                    onRowLongClick = onRowLongClick,
                                    onRowToggleFavorite = onRowToggleFavorite,
                                    onRowShare = onRowShare,
                                    onRowMoreClick = onRowMoreClick,
                                    disableEdgeMotion = prefs.performanceMode == com.example.domain.model.PerformanceMode.LITE
                                )
                            } else {
                                val cols = adaptive.pdfGridColumns
                                val reducedEffects = prefs.performanceMode == com.example.domain.model.PerformanceMode.LITE
                                val isGridScrolling = remember(filesCardGridState) { { filesCardGridState.isScrollInProgress } }
                                val waitGridSettle = rememberScrollSettleAwaiter(isGridScrolling)
                                LazyVerticalGrid(
                                    state = filesCardGridState,
                                    columns = GridCells.Fixed(cols),
                                    contentPadding = PaddingValues(
                                        start = adaptive.overscanHorizontalPadding,
                                        end = adaptive.overscanHorizontalPadding,
                                        top = 4.dp,
                                        bottom = if (adaptive.useNavigationRail) 32.dp else 110.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(
                                        items = rows,
                                        key = { it.doc.id },
                                        contentType = { "pdf_grid_card" }
                                    ) { row ->
                                        BoundPdfGridItemCard(
                                            row = row,
                                            searchQuery = uiState.searchQuery,
                                            isSelectionMode = uiState.isSelectionMode,
                                            isSelected = row.doc.id in uiState.selectedIds,
                                            renderCache = container.pdfRenderCache,
                                            isScrollInProgress = isGridScrolling,
                                            waitForScrollSettle = waitGridSettle,
                                            modifier = Modifier
                                                .animateItem(
                                                    fadeInSpec = AppleRowFadeInSpec,
                                                    placementSpec = AppleRowPlacementSpring,
                                                    fadeOutSpec = AppleRowFadeOutSpec
                                                )
                                                .appleScrollEdgeEffect(filesCardGridState, row.doc.id, reducedEffects),
                                            onRowClick = onRowClick,
                                            onRowLongClick = onRowLongClick,
                                            onRowMoreClick = onRowMoreClick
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
    }
    }
    }
    }

    // Center '+' Floating Action Sheet
    if (showFabSheet) {
        val isDark = LocalDeloDarkTheme.current
        val palette = LocalDeloPalette.current
        val scheme = MaterialTheme.colorScheme
        val fabSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFabSheet = false },
            sheetState = fabSheetState,
            containerColor = palette.cardFill(isDark),
            contentColor = scheme.onSurface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = scheme.onSurfaceVariant.copy(alpha = 0.42f)) },
            modifier = Modifier.statusBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = "New PDF",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    FabSheetOption(
                        icon = Icons.Filled.PhotoLibrary,
                        title = "Image to PDF",
                        subtitle = "Pick photos and put them in order",
                        tag = "fab_import_gallery",
                        onClick = {
                            showFabSheet = false
                            onNavigateToGallery()
                        }
                    )
                    FabSheetOption(
                        icon = Icons.Filled.CameraAlt,
                        title = "Scan Document",
                        subtitle = "Snap one page or scan a whole stack",
                        tag = "fab_scan_camera",
                        onClick = {
                            showFabSheet = false
                            onNavigateToCamera(false)
                        }
                    )
                    FabSheetOption(
                        icon = Icons.Filled.Badge,
                        title = "Scan ID Card",
                        subtitle = "Put front and back on one page",
                        tag = "fab_scan_id_card",
                        onClick = {
                            showFabSheet = false
                            onNavigateToCamera(true)
                        }
                    )
                    FabSheetOption(
                        icon = Icons.Filled.Description,
                        title = "Word / PPT to PDF",
                        subtitle = "Turn .docx or .pptx files into PDFs",
                        tag = "fab_office_to_pdf",
                        onClick = {
                            showFabSheet = false
                            onNavigateToToolsHub()
                        }
                    )
                    FabSheetOption(
                        icon = Icons.Filled.FolderOpen,
                        title = "Open PDF from Files",
                        subtitle = "Choose a PDF stored on your phone",
                        tag = "fab_open_saf_pdf",
                        onClick = {
                            showFabSheet = false
                            safPdfLauncher.launch(arrayOf("application/pdf"))
                        }
                    )
                }
            }
        }
    }

    // Single-File Overflow Bottom Sheet
    overflowDoc?.let { doc ->
        val isDark = LocalDeloDarkTheme.current
        val palette = LocalDeloPalette.current
        val scheme = MaterialTheme.colorScheme
        val overflowSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { overflowDoc = null },
            sheetState = overflowSheetState,
            containerColor = palette.cardFill(isDark),
            contentColor = scheme.onSurface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = scheme.onSurfaceVariant.copy(alpha = 0.42f)) },
            modifier = Modifier.statusBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.7f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp)
                ) {
                    OverflowItem(Icons.Filled.Description, "Open PDF") {
                        overflowDoc = null
                        onNavigateToReader(doc.id)
                    }
                    OverflowItem(Icons.Filled.Edit, "Annotate / Doodle / Sign") {
                        overflowDoc = null
                        onNavigateToAnnotator(doc.id, null)
                    }
                    OverflowItem(
                        icon = if (doc.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        label = if (doc.isFavorite) "Remove from Favorites" else "Add to Favorites"
                    ) {
                        overflowDoc = null
                        homeViewModel.toggleFavorite(doc)
                    }
                    OverflowItem(Icons.Filled.Share, "Share") {
                        overflowDoc = null
                        container.shareAndPrintHelper.sharePdf(doc)
                    }
                    OverflowItem(Icons.Filled.DriveFileRenameOutline, "Rename") {
                        overflowDoc = null
                        renameTarget = doc
                    }
                    OverflowItem(Icons.Filled.Lock, if (doc.isPasswordProtected) "Unlock Password" else "Add Password") {
                        overflowDoc = null
                        onNavigateToTools(PdfToolCategory.LOCK_UNLOCK.ordinal, doc.id, doc.isPasswordProtected)
                    }
                    OverflowItem(Icons.Filled.Compress, "Compress PDF") {
                        overflowDoc = null
                        onNavigateToTools(PdfToolCategory.COMPRESS.ordinal, doc.id, false)
                    }
                    OverflowItem(Icons.Filled.NoteAdd, "Add / Manage Pages") {
                        overflowDoc = null
                        onNavigateToTools(PdfToolCategory.MANAGE_APPEND.ordinal, doc.id, false)
                    }
                    OverflowItem(Icons.Filled.DocumentScanner, "Extract Text (OCR)") {
                        overflowDoc = null
                        onNavigateToTools(PdfToolCategory.OCR_TEXT.ordinal, doc.id, false)
                    }
                    OverflowItem(Icons.Filled.Translate, "Translate Document") {
                        overflowDoc = null
                        onNavigateToTools(PdfToolCategory.TRANSLATE.ordinal, doc.id, false)
                    }
                    OverflowItem(Icons.Filled.Print, "Print") {
                        overflowDoc = null
                        container.shareAndPrintHelper.printPdf(context, doc)
                    }
                    OverflowItem(Icons.Filled.Info, "File Details") {
                        overflowDoc = null
                        detailsTarget = doc
                    }
                    OverflowItem(Icons.Filled.Delete, "Delete", isDestructive = true) {
                        overflowDoc = null
                        deleteTargets = listOf(doc)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    renameTarget?.let { target ->
        RenamePdfDialog(
            initialName = target.displayName,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                homeViewModel.renameDocument(target, newName)
                renameTarget = null
            }
        )
    }

    detailsTarget?.let { target ->
        FileDetailsDialog(doc = target, onDismiss = { detailsTarget = null })
    }

    if (deleteTargets.isNotEmpty()) {
        ConfirmDeleteDialog(
            count = deleteTargets.size,
            onDismiss = { deleteTargets = emptyList() },
            onConfirm = {
                homeViewModel.deleteDocuments(deleteTargets)
                deleteTargets = emptyList()
            }
        )
    }

    if (showMergeDialog) {
        var mergedName by remember { mutableStateOf("DeloCraft_Merged_${System.currentTimeMillis() / 1000}") }
        AlertDialog(
            onDismissRequest = { showMergeDialog = false },
            title = { Text("Merge ${uiState.selectedIds.size} PDFs") },
            text = {
                OutlinedTextField(
                    value = mergedName,
                    onValueChange = { mergedName = it },
                    label = { Text("Merged file name") },
                    suffix = { Text(".pdf") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = mergedName.isNotBlank(),
                    onClick = {
                        showMergeDialog = false
                        homeViewModel.mergeSelected(docs, mergedName) { created ->
                            onNavigateToReader(created.id)
                        }
                    }
                ) {
                    Text("Merge")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMergeDialog = false }) { Text("Cancel") }
            }
        )
    }

    availableUpdate?.let { release ->
        AppUpdateDialog(
            release = release,
            isNewerConfirmed = true,
            onDismiss = {
                AppUpdateChecker.dismissTag(context, release.tagName)
                availableUpdate = null
            },
            onDownloadApk = {
                release.actionBuildNumber?.let { AppUpdateChecker.acknowledgeBuild(context, it) }
                AppUpdateChecker.dismissTag(context, release.tagName)
                availableUpdate = null
                AppUpdateChecker.openSafeGitHubUrl(context, release.apkDownloadUrl)
            },
            onViewRelease = {
                AppUpdateChecker.openSafeGitHubUrl(context, release.releaseUrl)
            },
            onMarkInstalled = release.actionBuildNumber?.let { buildNum ->
                {
                    AppUpdateChecker.acknowledgeBuild(context, buildNum)
                    AppUpdateChecker.dismissTag(context, release.tagName)
                    availableUpdate = null
                }
            }
        )
    }
}

@Composable
private fun HomeQuickToolsGrid(
    columns: Int,
    onSelectTool: (DeloToolId) -> Unit,
    playEntrance: Boolean = false,
    onEntrancePlayed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val motion = LocalDeloMotionProfile.current
    val rows = HomeQuickTools.chunked(columns.coerceAtLeast(1))
    val entranceProgress = remember { Animatable(if (playEntrance) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (playEntrance && entranceProgress.value < 1f) {
            onEntrancePlayed()
            entranceProgress.animateTo(
                targetValue = 1f,
                animationSpec = motion.liquidSpring()
            )
        }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        rows.forEachIndexed { rowIndex, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                rowItems.forEachIndexed { colIndex, tool ->
                    val stagger = ((rowIndex * columns + colIndex) * 0.038f).coerceAtMost(0.32f)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp)
                            .graphicsLayer {
                                val raw = (entranceProgress.value - stagger) / (1f - stagger)
                                val clamped = raw.coerceIn(0f, 1f)
                                val eased = clamped * clamped * (3f - 2f * clamped)
                                val s = 0.94f + 0.06f * eased
                                alpha = eased
                                scaleX = s
                                scaleY = s
                                translationY = (1f - eased) * 10f * density
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        LiquidGlassCircleWell(
                            size = 58.dp,
                            onClick = { onSelectTool(tool) },
                            modifier = Modifier.testTag("home_quick_${tool.name.lowercase()}")
                        ) {
                            ToolArtworkIcon(toolId = tool, size = 28.dp)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = tool.title,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftRecoveryBanner(
    onDiscard: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassCard(
        modifier = modifier.fillMaxWidth(),
        accentBorderColor = MaterialTheme.colorScheme.secondary,
        selected = true
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Unfinished PDF Draft",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Resume your previous image workspace.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onDiscard) {
                Text("Discard")
            }
            Button(onClick = onResume) {
                Text("Resume")
            }
        }
    }
}

@Composable
private fun HomeAllHeader(
    count: Int,
    sortMenuExpanded: Boolean,
    currentSort: SortOption,
    onToggleSelectionMode: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onSelectSortOption: (SortOption) -> Unit,
    onDismissSortMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "All",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "($count)",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.weight(1f))
        IconButton(
            onClick = onToggleSelectionMode,
            modifier = Modifier.testTag("home_select_mode_button")
        ) {
            Icon(
                imageVector = Icons.Filled.LibraryAddCheck,
                contentDescription = "Multi-select PDFs",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(
                onClick = onOpenSortMenu,
                modifier = Modifier.testTag("home_sort_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = "Sort PDFs",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SortDropdownMenu(
                expanded = sortMenuExpanded,
                current = currentSort,
                onSelect = onSelectSortOption,
                onDismiss = onDismissSortMenu
            )
        }
    }
}

@Composable
private fun HomeEmptyStateBox(
    uiState: HomeUiState,
    isFilesSection: Boolean = true,
    onNavigateToGallery: () -> Unit,
    onOpenSafPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val emptyTitle = when {
            uiState.searchQuery.isNotBlank() -> "No matches"
            isFilesSection && uiState.selectedTab == HomeTab.FAVORITES -> "No favorites yet"
            isFilesSection && uiState.selectedTab == HomeTab.RECENT -> "Nothing opened yet"
            isFilesSection && uiState.selectedTab == HomeTab.CREATED -> "No PDFs created yet"
            else -> "No PDFs here yet"
        }
        val emptySubtitle = when {
            uiState.searchQuery.isNotBlank() -> "Try a different search word."
            else -> "Pick photos, scan a page, or open a PDF from your phone."
        }
        EmptyDocumentsState(
            title = emptyTitle,
            subtitle = emptySubtitle,
            primaryActionLabel = "Pick Photos",
            onPrimaryAction = onNavigateToGallery,
            secondaryActionLabel = "Open PDF",
            onSecondaryAction = onOpenSafPicker
        )
    }
}

@Composable
private fun BoundPdfListItemCard(
    row: PdfListRowModel,
    searchQuery: String,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    renderCache: com.example.engine.PdfRenderCache,
    isScrollInProgress: () -> Boolean,
    waitForScrollSettle: (suspend () -> Unit)? = null,
    modifier: Modifier = Modifier,
    onRowClick: (PdfDocument) -> Unit,
    onRowLongClick: (PdfDocument) -> Unit,
    onRowToggleFavorite: (PdfDocument) -> Unit,
    onRowShare: (PdfDocument) -> Unit,
    onRowMoreClick: (PdfDocument) -> Unit
) {
    val doc = row.doc
    val onClick = remember(doc, onRowClick) { { onRowClick(doc) } }
    val onLongClick = remember(doc, onRowLongClick) { { onRowLongClick(doc) } }
    val onToggleFavorite = remember(doc, onRowToggleFavorite) { { onRowToggleFavorite(doc) } }
    val onShareClick = remember(doc, onRowShare) { { onRowShare(doc) } }
    val onMoreClick = remember(doc, onRowMoreClick) { { onRowMoreClick(doc) } }

    PdfListItemCard(
        doc = doc,
        searchQuery = searchQuery,
        isSelectionMode = isSelectionMode,
        isSelected = isSelected,
        renderCache = renderCache,
        metaText = row.metaText,
        pageBadgeText = row.pageBadgeText,
        isScrollInProgress = isScrollInProgress,
        waitForScrollSettle = waitForScrollSettle,
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick,
        onToggleFavorite = onToggleFavorite,
        onShareClick = onShareClick,
        onMoreClick = onMoreClick
    )
}

@Composable
private fun BoundPdfGridItemCard(
    row: PdfListRowModel,
    searchQuery: String,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    renderCache: com.example.engine.PdfRenderCache,
    isScrollInProgress: () -> Boolean,
    waitForScrollSettle: (suspend () -> Unit)? = null,
    modifier: Modifier = Modifier,
    onRowClick: (PdfDocument) -> Unit,
    onRowLongClick: (PdfDocument) -> Unit,
    onRowMoreClick: (PdfDocument) -> Unit
) {
    val doc = row.doc
    val onClick = remember(doc, onRowClick) { { onRowClick(doc) } }
    val onLongClick = remember(doc, onRowLongClick) { { onRowLongClick(doc) } }
    val onMoreClick = remember(doc, onRowMoreClick) { { onRowMoreClick(doc) } }

    PdfGridItemCard(
        row = row,
        searchQuery = searchQuery,
        isSelectionMode = isSelectionMode,
        isSelected = isSelected,
        renderCache = renderCache,
        isScrollInProgress = isScrollInProgress,
        waitForScrollSettle = waitForScrollSettle,
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick,
        onMoreClick = onMoreClick
    )
}

@Composable
private fun HomeDocumentList(
    rows: List<PdfListRowModel>,
    uiState: HomeUiState,
    adaptive: DeloAdaptiveLayout,
    container: AppContainer,
    listState: LazyListState,
    gridState: LazyGridState,
    onNavigateToGallery: () -> Unit,
    onOpenSafPicker: () -> Unit,
    onRowClick: (PdfDocument) -> Unit,
    onRowLongClick: (PdfDocument) -> Unit,
    onRowToggleFavorite: (PdfDocument) -> Unit,
    onRowShare: (PdfDocument) -> Unit,
    onRowMoreClick: (PdfDocument) -> Unit,
    disableEdgeMotion: Boolean = false
) {
    val reducedEffects = disableEdgeMotion
    if (rows.isEmpty()) {
        HomeEmptyStateBox(
            uiState = uiState,
            onNavigateToGallery = onNavigateToGallery,
            onOpenSafPicker = onOpenSafPicker,
            modifier = Modifier.fillMaxSize()
        )
    } else if (adaptive.pdfListColumns > 1) {
        val isGridScrolling = remember(gridState) { { gridState.isScrollInProgress } }
        val waitGridSettle = rememberScrollSettleAwaiter(isGridScrolling)
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(adaptive.pdfListColumns),
            contentPadding = PaddingValues(
                start = adaptive.overscanHorizontalPadding,
                end = adaptive.overscanHorizontalPadding,
                top = 4.dp,
                bottom = 32.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(
                items = rows,
                key = { it.doc.id },
                contentType = { "pdf_row" }
            ) { row ->
                BoundPdfListItemCard(
                    row = row,
                    searchQuery = uiState.searchQuery,
                    isSelectionMode = uiState.isSelectionMode,
                    isSelected = row.doc.id in uiState.selectedIds,
                    renderCache = container.pdfRenderCache,
                    isScrollInProgress = isGridScrolling,
                    waitForScrollSettle = waitGridSettle,
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = AppleRowFadeInSpec,
                            placementSpec = AppleRowPlacementSpring,
                            fadeOutSpec = AppleRowFadeOutSpec
                        )
                        .appleScrollEdgeEffect(gridState, row.doc.id, reducedEffects),
                    onRowClick = onRowClick,
                    onRowLongClick = onRowLongClick,
                    onRowToggleFavorite = onRowToggleFavorite,
                    onRowShare = onRowShare,
                    onRowMoreClick = onRowMoreClick
                )
            }
        }
    } else {
        val isListScrolling = remember(listState) { { listState.isScrollInProgress } }
        val waitListSettle = rememberScrollSettleAwaiter(isListScrolling)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = adaptive.overscanHorizontalPadding,
                end = adaptive.overscanHorizontalPadding,
                top = 4.dp,
                bottom = if (adaptive.useNavigationRail) 32.dp else 110.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(
                items = rows,
                key = { it.doc.id },
                contentType = { "pdf_row" }
            ) { row ->
                BoundPdfListItemCard(
                    row = row,
                    searchQuery = uiState.searchQuery,
                    isSelectionMode = uiState.isSelectionMode,
                    isSelected = row.doc.id in uiState.selectedIds,
                    renderCache = container.pdfRenderCache,
                    isScrollInProgress = isListScrolling,
                    waitForScrollSettle = waitListSettle,
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = AppleRowFadeInSpec,
                            placementSpec = AppleRowPlacementSpring,
                            fadeOutSpec = AppleRowFadeOutSpec
                        )
                        .appleScrollEdgeEffect(listState, row.doc.id, reducedEffects),
                    onRowClick = onRowClick,
                    onRowLongClick = onRowLongClick,
                    onRowToggleFavorite = onRowToggleFavorite,
                    onRowShare = onRowShare,
                    onRowMoreClick = onRowMoreClick
                )
            }
        }
    }
}

@Composable
private fun PdfGridItemCard(
    row: PdfListRowModel,
    searchQuery: String,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    renderCache: com.example.engine.PdfRenderCache,
    isScrollInProgress: () -> Boolean,
    waitForScrollSettle: (suspend () -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val doc = row.doc
    PdfRowContainer(
        selected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        shape = GridCardShape
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
            ) {
                PdfThumbnailBox(
                    doc = doc,
                    renderCache = renderCache,
                    thumbWidthPx = com.example.engine.PdfRenderCache.GRID_THUMB_WIDTH_PX,
                    thumbHeightPx = com.example.engine.PdfRenderCache.GRID_THUMB_HEIGHT_PX,
                    isScrollInProgress = isScrollInProgress,
                    waitForScrollSettle = waitForScrollSettle,
                    modifier = Modifier.fillMaxSize()
                )
                if (isSelectionMode) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(22.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    HighlightedFilename(text = doc.displayName, query = searchQuery)
                }
                IconButton(onClick = onMoreClick) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "More options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = row.gridMetaText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FabSheetOption(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text(subtitle, style = MaterialTheme.typography.bodySmall) },
        leadingContent = {
            Surface(
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag)
    )
}

@Composable
private fun OverflowItem(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        headlineContent = { Text(label, color = tint) },
        leadingContent = { Icon(icon, contentDescription = null, tint = tint) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick)
    )
}

@Composable
private fun SortDropdownMenu(
    expanded: Boolean,
    current: SortOption,
    onSelect: (SortOption) -> Unit,
    onDismiss: () -> Unit
) {
    val options = remember {
        listOf(
            Triple("Modified (Newest)", SortOption(SortField.MODIFIED_DATE, SortDirection.DESCENDING), Icons.Filled.Schedule),
            Triple("Modified (Oldest)", SortOption(SortField.MODIFIED_DATE, SortDirection.ASCENDING), Icons.Filled.Schedule),
            Triple("Created (Newest)", SortOption(SortField.CREATED_DATE, SortDirection.DESCENDING), Icons.Filled.CalendarToday),
            Triple("Created (Oldest)", SortOption(SortField.CREATED_DATE, SortDirection.ASCENDING), Icons.Filled.CalendarToday),
            Triple("Name (A → Z)", SortOption(SortField.NAME, SortDirection.ASCENDING), Icons.Filled.SortByAlpha),
            Triple("Name (Z → A)", SortOption(SortField.NAME, SortDirection.DESCENDING), Icons.Filled.SortByAlpha),
            Triple("Size (Largest)", SortOption(SortField.FILE_SIZE, SortDirection.DESCENDING), Icons.Filled.Storage),
            Triple("Size (Smallest)", SortOption(SortField.FILE_SIZE, SortDirection.ASCENDING), Icons.Filled.Storage)
        )
    }
    DeloDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        options.forEach { (label, opt, icon) ->
            DeloDropdownMenuItem(
                text = label,
                selected = opt == current,
                leadingIcon = icon,
                onClick = { onSelect(opt) }
            )
        }
    }
}
