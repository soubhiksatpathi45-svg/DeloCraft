package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Brightness2
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.ui.components.DeloFolioLoader
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.domain.model.AppPreferences
import com.example.domain.model.PdfDocument
import com.example.domain.model.ReaderScrollMode
import com.example.engine.SecurityCryptoEngine
import com.example.ui.components.DeloDropdownMenu
import com.example.ui.components.DeloDropdownMenuItem
import com.example.ui.components.PasswordPromptDialog
import com.example.ui.components.ReaderOcrBottomSheet
import com.example.ui.components.ReaderTranslateBottomSheet
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloMotion
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun PdfReaderScreen(
    documentId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onOpenAnnotator: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by container.preferencesRepository.preferences.collectAsStateWithLifecycle(AppPreferences())

    var doc by remember { mutableStateOf<PdfDocument?>(null) }
    var activeRenderPath by remember { mutableStateOf<String?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var needsPassword by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var unlockedTempFile by remember { mutableStateOf<File?>(null) }

    var scrollMode by remember { mutableStateOf(prefs.defaultReaderScrollMode) }
    var nightMode by remember { mutableStateOf(false) }
    var showChrome by remember { mutableStateOf(true) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showOcrSheet by remember { mutableStateOf(false) }
    var showTranslateSheet by remember { mutableStateOf(false) }
    var unlockedPassword by remember { mutableStateOf<String?>(null) }

    var currentPage by remember { mutableIntStateOf(0) }
    var hasRestoredInitialPage by remember(documentId) { mutableStateOf(false) }
    var targetPageForRestore by remember(documentId) { mutableStateOf<Int?>(null) }
    val zoomAnim = remember { Animatable(1f) }
    val panAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    // Coarse boolean prevents 120Hz full-screen recompositions while pinching/panning
    val isZoomed by remember { derivedStateOf { zoomAnim.value > 1.05f } }
    var settledZoomBucket by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(Unit) {
        snapshotFlow { zoomAnim.value }
            .map { z ->
                when {
                    z >= 1.75f -> 2f
                    z >= 1.25f -> 1.5f
                    else -> 1f
                }
            }
            .distinctUntilChanged()
            .debounce(180)
            .collect { bucket ->
                settledZoomBucket = bucket
            }
    }

    LaunchedEffect(prefs.defaultReaderScrollMode) {
        scrollMode = prefs.defaultReaderScrollMode
    }

    LaunchedEffect(documentId) {
        val loaded = container.pdfRepository.getById(documentId)
        if (loaded == null) {
            loadError = "PDF file could not be found."
            return@LaunchedEffect
        }
        doc = loaded
        val restored = loaded.lastReadPage.coerceIn(0, (loaded.pageCount - 1).coerceAtLeast(0))
        currentPage = restored
        targetPageForRestore = restored
        container.pdfRepository.markOpened(loaded.id)

        if (loaded.isPasswordProtected) {
            needsPassword = true
        } else {
            val (pages, locked) = container.devicePdfScanner.inspectPdf(
                loaded.contentUri?.let { android.net.Uri.parse(it) },
                loaded.filePath
            )
            if (locked) {
                needsPassword = true
            } else if (pages <= 0) {
                loadError = "Unable to open this PDF. The file may be corrupted or unreadable."
            } else {
                pageCount = pages
                activeRenderPath = loaded.contentUri ?: loaded.filePath
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val temp = unlockedTempFile
            unlockedTempFile = null
            unlockedPassword = null
            if (temp != null) {
                container.pdfRenderCache.invalidateForDocument(temp.absolutePath)
                container.appScope.launch { SecurityCryptoEngine.secureDelete(temp) }
            }
        }
    }

    // Persist last-read page whenever page changes (only after initial page restore)
    LaunchedEffect(currentPage, doc?.id, hasRestoredInitialPage) {
        val d = doc ?: return@LaunchedEffect
        if (pageCount > 0 && hasRestoredInitialPage) {
            container.pdfRepository.updateLastReadPage(d.id, currentPage)
        }
    }

    if (needsPassword && doc != null) {
        PasswordPromptDialog(
            title = "Unlock Protected PDF",
            subtitle = "Enter the password for ${doc?.displayName}",
            errorMessage = passwordError,
            onDismiss = onBack,
            onConfirm = { entered ->
                val targetDoc = doc ?: return@PasswordPromptDialog
                scope.launch {
                    container.pdfEditorEngine.verifyPasswordAndMaterializeUnlocked(targetDoc, entered)
                        .onSuccess { unlocked ->
                            val previous = unlockedTempFile
                            unlockedTempFile = unlocked
                            if (previous != null) {
                                container.pdfRenderCache.invalidateForDocument(previous.absolutePath)
                                container.appScope.launch { SecurityCryptoEngine.secureDelete(previous) }
                            }
                            val (pages, _) = container.devicePdfScanner.inspectPdf(null, unlocked.absolutePath)
                            if (pages > 0) {
                                pageCount = pages
                                activeRenderPath = unlocked.absolutePath
                                unlockedPassword = entered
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

    val errorMsg = loadError
    if (errorMsg != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Cannot Open PDF", style = MaterialTheme.typography.headlineMedium)
                Text(errorMsg, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onBack) { Text("Back") }
            }
        }
        return
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentPage.coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = currentPage.coerceAtLeast(0),
        pageCount = { pageCount.coerceAtLeast(1) }
    )

    // Restore target page when PDF finishes loading or when switching scroll modes
    LaunchedEffect(pageCount, scrollMode, targetPageForRestore) {
        val target = targetPageForRestore ?: return@LaunchedEffect
        if (pageCount <= 0) return@LaunchedEffect
        val clamped = target.coerceIn(0, pageCount - 1)
        currentPage = clamped
        if (scrollMode == ReaderScrollMode.VERTICAL) {
            listState.scrollToItem(clamped)
        } else {
            pagerState.scrollToPage(clamped)
        }
        targetPageForRestore = null
        hasRestoredInitialPage = true
    }

    // Sync currentPage with center-most visible page in vertical mode so indicator never lags
    val visibleVerticalIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val items = info.visibleItemsInfo
            if (items.isEmpty()) {
                listState.firstVisibleItemIndex
            } else {
                val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
                items.minByOrNull { item ->
                    val itemCenter = item.offset + item.size / 2
                    abs(itemCenter - viewportCenter)
                }?.index ?: listState.firstVisibleItemIndex
            }
        }
    }
    LaunchedEffect(visibleVerticalIndex) {
        if (hasRestoredInitialPage && targetPageForRestore == null &&
            scrollMode == ReaderScrollMode.VERTICAL && pageCount > 0
        ) {
            currentPage = visibleVerticalIndex.coerceIn(0, pageCount - 1)
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        if (hasRestoredInitialPage && targetPageForRestore == null &&
            scrollMode == ReaderScrollMode.HORIZONTAL && pageCount > 0
        ) {
            currentPage = pagerState.currentPage.coerceIn(0, pageCount - 1)
        }
    }

    val isDark = com.example.ui.theme.LocalDeloDarkTheme.current
    val bgColor by animateColorAsState(
        targetValue = when {
            nightMode -> Color(0xFF000000)
            isDark -> MaterialTheme.colorScheme.background
            else -> MaterialTheme.colorScheme.background
        },
        animationSpec = tween(240, easing = DeloMotion.AppleEase),
        label = "reader_bg_color"
    )
    val readingProgress by animateFloatAsState(
        targetValue = if (pageCount <= 1) 1f else (currentPage.toFloat() / (pageCount - 1).toFloat()).coerceIn(0f, 1f),
        animationSpec = DeloMotion.snappySpring(),
        label = "reader_progress_hairline"
    )

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val resetChipTopPadding by animateDpAsState(
        targetValue = if (showChrome) statusBarTop + 72.dp else statusBarTop + 16.dp,
        animationSpec = DeloMotion.snappySpring(),
        label = "reader_reset_chip_top"
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = bgColor
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val adaptive = rememberDeloAdaptiveLayout(maxWidth, maxHeight)
            val path = activeRenderPath
            if (path == null || pageCount == 0) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    DeloFolioLoader(size = 72.dp, label = "Opening document…")
                }
            } else {
                var viewportSize by remember { mutableStateOf(IntSize.Zero) }
                val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                    val nextZoom = (zoomAnim.value * zoomChange).coerceIn(1f, 5f)
                    val nextPan = if (nextZoom > 1.01f) {
                        val maxX = (viewportSize.width * (nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                        val maxY = (viewportSize.height * (nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                        val raw = panAnim.value + panChange
                        Offset(
                            x = raw.x.coerceIn(-maxX, maxX),
                            y = raw.y.coerceIn(-maxY, maxY)
                        )
                    } else {
                        Offset.Zero
                    }
                    scope.launch {
                        zoomAnim.snapTo(nextZoom)
                        panAnim.snapTo(nextPan)
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewportSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { showChrome = !showChrome },
                            onDoubleTap = {
                                scope.launch {
                                    if (zoomAnim.value > 1.2f) {
                                        launch { zoomAnim.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 380f)) }
                                        launch { panAnim.animateTo(Offset.Zero, spring(dampingRatio = 0.88f, stiffness = 380f)) }
                                    } else {
                                        zoomAnim.animateTo(2.4f, DeloMotion.snappySpring())
                                    }
                                }
                            }
                        )
                    }
                    .transformable(
                        state = transformState,
                        canPan = { isZoomed },
                        enabled = true
                    )
            ) {
                val targetWidthPx = (constraints.maxWidth * settledZoomBucket)
                    .roundToInt()
                    .coerceIn(720, 2000)

                // Asynchronous background prefetch of +/- 1..2 neighboring pages for lag-free scrolling
                LaunchedEffect(path, currentPage, pageCount, targetWidthPx, nightMode) {
                    container.pdfRenderCache.prefetchPages(
                        scope = scope,
                        pathOrUri = path,
                        currentPage = currentPage,
                        pageCount = pageCount,
                        targetWidthPx = targetWidthPx,
                        nightMode = nightMode
                    )
                }

                val contentMod = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val z = zoomAnim.value.coerceAtLeast(1f)
                        val p = panAnim.value
                        scaleX = z
                        scaleY = z
                        translationX = p.x
                        translationY = p.y
                    }

                if (scrollMode == ReaderScrollMode.VERTICAL) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = statusBarTop + 72.dp,
                            bottom = navBarBottom + 88.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = contentMod
                    ) {
                        items(
                            count = pageCount,
                            key = { it },
                            contentType = { "pdf_page" }
                        ) { pageIdx ->
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 980.dp)
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        val info = listState.layoutInfo
                                        val itemInfo = info.visibleItemsInfo.firstOrNull { it.index == pageIdx }
                                        if (itemInfo != null && itemInfo.size > 0) {
                                            val vpHeight = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
                                            val vpCenter = info.viewportStartOffset + vpHeight * 0.5f
                                            val itemCenter = itemInfo.offset + itemInfo.size * 0.5f
                                            val norm = ((itemCenter - vpCenter) / (vpHeight * 0.68f)).coerceIn(-1f, 1f)
                                            val dist = abs(norm)
                                            val eased = dist * dist
                                            val s = 1f - eased * 0.036f
                                            scaleX = s
                                            scaleY = s
                                            alpha = 1f - eased * 0.16f
                                            rotationX = -norm * 1.8f
                                            cameraDistance = 16f * density
                                        }
                                    }
                            ) {
                                PdfRenderedPageCard(
                                    pathOrUri = path,
                                    pageIndex = pageIdx,
                                    targetWidthPx = targetWidthPx,
                                    nightMode = nightMode,
                                    renderCache = container.pdfRenderCache
                                )
                            }
                        }
                    }
                } else {
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 1,
                        userScrollEnabled = !isZoomed,
                        key = { it },
                        modifier = contentMod
                    ) { pageIdx ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val offset = ((pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction)
                                        .coerceIn(-1f, 1f)
                                    val dist = abs(offset)
                                    val depthScale = 1f - (dist * 0.06f)
                                    scaleX = depthScale
                                    scaleY = depthScale
                                    alpha = 1f - (dist * 0.28f)
                                    translationX = offset * size.width * 0.06f
                                }
                                .padding(if (adaptive.isWatch) 6.dp else 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 980.dp)
                                    .fillMaxWidth()
                            ) {
                                PdfRenderedPageCard(
                                    pathOrUri = path,
                                    pageIndex = pageIdx,
                                    targetWidthPx = targetWidthPx,
                                    nightMode = nightMode,
                                    renderCache = container.pdfRenderCache
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isZoomed,
                    enter = DeloMotion.topBarEnter(),
                    exit = DeloMotion.topBarExit(),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = resetChipTopPadding.coerceAtLeast(statusBarTop + 8.dp), end = 16.dp)
                ) {
                    val zoomLabel by remember {
                        derivedStateOf { "${String.format(Locale.US, "%.1f", zoomAnim.value)}× Reset" }
                    }
                    Surface(
                        onClick = {
                            scope.launch {
                                launch { zoomAnim.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 380f)) }
                                launch { panAnim.animateTo(Offset.Zero, spring(dampingRatio = 0.88f, stiffness = 380f)) }
                            }
                        },
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = zoomLabel,
                            color = MaterialTheme.colorScheme.onSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            }

            AnimatedVisibility(
                visible = showChrome,
                enter = DeloMotion.topBarEnter(),
                exit = DeloMotion.topBarExit(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        title = {
                            if (adaptive.isWatch) {
                                Text(
                                    text = if (pageCount > 0) "${currentPage + 1}/$pageCount" else "PDF",
                                    maxLines = 1,
                                    style = MaterialTheme.typography.titleSmall
                                )
                            } else {
                                Column {
                                    Text(
                                        text = doc?.displayName ?: "PDF Reader",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (pageCount > 0) {
                                        Text(
                                            text = "Page ${currentPage + 1} of $pageCount",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { nightMode = !nightMode },
                                modifier = Modifier.testTag("reader_night_mode")
                            ) {
                                Icon(
                                    imageVector = if (nightMode) Icons.Filled.BrightnessHigh else Icons.Filled.Brightness2,
                                    contentDescription = "Toggle Night Reading Mode"
                                )
                            }
                            if (!adaptive.isWatch) {
                                IconButton(
                                    onClick = {
                                        targetPageForRestore = currentPage
                                        scrollMode = if (scrollMode == ReaderScrollMode.VERTICAL) {
                                            ReaderScrollMode.HORIZONTAL
                                        } else {
                                            ReaderScrollMode.VERTICAL
                                        }
                                        scope.launch {
                                            launch { zoomAnim.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 380f)) }
                                            launch { panAnim.animateTo(Offset.Zero, spring(dampingRatio = 0.88f, stiffness = 380f)) }
                                        }
                                    },
                                    modifier = Modifier.testTag("reader_scroll_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (scrollMode == ReaderScrollMode.VERTICAL) Icons.Filled.SwapHoriz else Icons.Filled.SwapVert,
                                        contentDescription = "Toggle reading direction"
                                    )
                                }
                                doc?.let { currentDoc ->
                                    if (adaptive.formFactor == com.example.ui.components.DeloFormFactor.COMPACT) {
                                        Box {
                                            IconButton(
                                                onClick = { showOverflowMenu = true },
                                                modifier = Modifier.testTag("reader_more_actions")
                                            ) {
                                                Icon(Icons.Filled.MoreVert, contentDescription = "More PDF actions")
                                            }
                                            DeloDropdownMenu(
                                                expanded = showOverflowMenu,
                                                onDismissRequest = { showOverflowMenu = false }
                                            ) {
                                                DeloDropdownMenuItem(
                                                    text = "Extract Text (OCR)",
                                                    leadingIcon = Icons.Filled.DocumentScanner,
                                                    onClick = {
                                                        showOverflowMenu = false
                                                        showOcrSheet = true
                                                    }
                                                )
                                                DeloDropdownMenuItem(
                                                    text = "Translate Offline",
                                                    leadingIcon = Icons.Filled.Translate,
                                                    onClick = {
                                                        showOverflowMenu = false
                                                        showTranslateSheet = true
                                                    }
                                                )
                                                DeloDropdownMenuItem(
                                                    text = "Edit / Annotate",
                                                    leadingIcon = Icons.Filled.Edit,
                                                    onClick = {
                                                        showOverflowMenu = false
                                                        onOpenAnnotator(currentDoc.id)
                                                    }
                                                )
                                                DeloDropdownMenuItem(
                                                    text = "Share PDF",
                                                    leadingIcon = Icons.Filled.Share,
                                                    onClick = {
                                                        showOverflowMenu = false
                                                        container.shareAndPrintHelper.sharePdf(currentDoc)
                                                    }
                                                )
                                                DeloDropdownMenuItem(
                                                    text = "Print PDF",
                                                    leadingIcon = Icons.Filled.Print,
                                                    onClick = {
                                                        showOverflowMenu = false
                                                        container.shareAndPrintHelper.printPdf(context, currentDoc)
                                                    }
                                                )
                                            }
                                        }
                                    } else {
                                        IconButton(
                                            onClick = { showOcrSheet = true },
                                            modifier = Modifier.testTag("reader_ocr_button")
                                        ) {
                                            Icon(Icons.Filled.DocumentScanner, contentDescription = "Extract Text (OCR)")
                                        }
                                        IconButton(
                                            onClick = { showTranslateSheet = true },
                                            modifier = Modifier.testTag("reader_translate_button")
                                        ) {
                                            Icon(Icons.Filled.Translate, contentDescription = "Translate Offline")
                                        }
                                        IconButton(
                                            onClick = { onOpenAnnotator(currentDoc.id) },
                                            modifier = Modifier.testTag("reader_annotate_button")
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit / Annotate")
                                        }
                                        IconButton(onClick = { container.shareAndPrintHelper.sharePdf(currentDoc) }) {
                                            Icon(Icons.Filled.Share, contentDescription = "Share PDF")
                                        }
                                        IconButton(onClick = { container.shareAndPrintHelper.printPdf(context, currentDoc) }) {
                                            Icon(Icons.Filled.Print, contentDescription = "Print PDF")
                                        }
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    if (pageCount > 1) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(readingProgress.coerceIn(0f, 1f))
                                    .height(2.dp)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showChrome && pageCount > 1 && !adaptive.isWatch,
                enter = DeloMotion.bottomBarEnter(),
                exit = DeloMotion.bottomBarExit(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    tonalElevation = 3.dp,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { showJumpDialog = true }
                        ) {
                            Text(
                                text = "${currentPage + 1} / $pageCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        Slider(
                            value = currentPage.toFloat(),
                            onValueChange = { value ->
                                val target = value.roundToInt().coerceIn(0, pageCount - 1)
                                currentPage = target
                                scope.launch {
                                    if (scrollMode == ReaderScrollMode.VERTICAL) {
                                        listState.scrollToItem(target)
                                    } else {
                                        pagerState.scrollToPage(target)
                                    }
                                }
                            },
                            valueRange = 0f..(pageCount - 1).toFloat().coerceAtLeast(1f),
                            modifier = Modifier.weight(1f)
                        )
                        doc?.let { currentDoc ->
                            TextButton(onClick = { onOpenAnnotator(currentDoc.id) }) {
                                Text("Annotate")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showJumpDialog && pageCount > 0) {
        var jumpInput by remember { mutableStateOf("${currentPage + 1}") }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Go to Page") },
            text = {
                OutlinedTextField(
                    value = jumpInput,
                    onValueChange = { jumpInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Page (1–$pageCount)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val num = jumpInput.toIntOrNull()?.coerceIn(1, pageCount)
                    if (num != null) {
                        val idx = num - 1
                        currentPage = idx
                        scope.launch {
                            if (scrollMode == ReaderScrollMode.VERTICAL) {
                                listState.animateScrollToItem(idx)
                            } else {
                                pagerState.animateScrollToPage(idx)
                            }
                        }
                    }
                    showJumpDialog = false
                }) {
                    Text("Jump")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
            }
        )
    }

    val ocrDoc = doc
    if (showOcrSheet && ocrDoc != null && pageCount > 0 && !needsPassword) {
        ReaderOcrBottomSheet(
            doc = ocrDoc,
            currentPageIndex = currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
            pageCount = pageCount,
            unlockedPassword = unlockedPassword,
            container = container,
            onDismiss = { showOcrSheet = false },
            onMessage = { msg ->
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            },
            onSavedTextPdf = { res ->
                scope.launch {
                    val reg = container.pdfRepository.registerCreatedPdf(
                        res.filePath, res.contentUri, res.displayName,
                        res.fileSizeBytes, res.pageCount, false
                    )
                    android.widget.Toast.makeText(
                        context,
                        "Saved searchable PDF: ${reg.displayName}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    showOcrSheet = false
                }
            }
        )
    }

    if (showTranslateSheet && ocrDoc != null && pageCount > 0 && !needsPassword) {
        ReaderTranslateBottomSheet(
            doc = ocrDoc,
            currentPageIndex = currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
            pageCount = pageCount,
            unlockedPassword = unlockedPassword,
            container = container,
            onDismiss = { showTranslateSheet = false },
            onMessage = { msg ->
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            },
            onSavedPdf = { res ->
                scope.launch {
                    val reg = container.pdfRepository.registerCreatedPdf(
                        res.filePath, res.contentUri, res.displayName,
                        res.fileSizeBytes, res.pageCount, false
                    )
                    android.widget.Toast.makeText(
                        context,
                        "Saved translated PDF: ${reg.displayName}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    showTranslateSheet = false
                }
            }
        )
    }
}

@Composable
private fun PdfRenderedPageCard(
    pathOrUri: String,
    pageIndex: Int,
    targetWidthPx: Int,
    nightMode: Boolean,
    renderCache: com.example.engine.PdfRenderCache
) {
    val cached = remember(pathOrUri, pageIndex, targetWidthPx, nightMode) {
        renderCache.getCachedPage(pathOrUri, pageIndex, targetWidthPx, nightMode)
    }
    var bitmap by remember(pathOrUri, pageIndex, nightMode) { mutableStateOf(cached) }
    val pageAlpha = remember(pathOrUri, pageIndex, nightMode) { Animatable(if (cached != null) 1f else 0f) }

    LaunchedEffect(pathOrUri, pageIndex, targetWidthPx, nightMode) {
        val hit = renderCache.getCachedPage(pathOrUri, pageIndex, targetWidthPx, nightMode)
        if (hit != null) {
            bitmap = hit
            if (pageAlpha.value < 1f) pageAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        val rendered = renderCache.renderPage(pathOrUri, pageIndex, targetWidthPx, nightMode)
        bitmap = rendered
        if (rendered != null) {
            pageAlpha.animateTo(1f, tween(140, easing = DeloMotion.AppleEase))
        }
    }

    val isDark = com.example.ui.theme.LocalDeloDarkTheme.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 0.dp,
        shadowElevation = if (nightMode || isDark) 2.dp else 4.dp,
        border = if (!nightMode && !isDark) {
            androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        } else null,
        color = if (nightMode) Color(0xFF1A1D22) else Color.White,
        modifier = Modifier.fillMaxWidth()
    ) {
        val bmp = bitmap
        val pageImage = remember(bmp) {
            bmp?.takeIf { !it.isRecycled }?.asImageBitmap()
        }
        if (bmp != null && pageImage != null && !bmp.isRecycled) {
            Image(
                bitmap = pageImage,
                contentDescription = "Page ${pageIndex + 1}",
                filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = pageAlpha.value },
                contentScale = ContentScale.FillWidth
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f),
                contentAlignment = Alignment.Center
            ) {
                DeloFolioLoader(size = 44.dp)
            }
        }
    }
}
