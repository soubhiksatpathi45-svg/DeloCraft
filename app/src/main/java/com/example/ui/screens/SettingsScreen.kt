package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.ui.components.DeloOrbitalSpinner
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.BuildConfig
import com.example.R
import com.example.data.local.StorageHelper
import com.example.data.local.StoragePermissionHelper
import com.example.domain.model.AppPreferences
import com.example.domain.model.CompressionTier
import com.example.domain.model.PageMarginOption
import com.example.domain.model.PageSizePreset
import com.example.domain.model.PerformanceMode
import com.example.domain.model.ReaderScrollMode
import com.example.domain.model.ThemeMode
import com.example.engine.AppReleaseInfo
import com.example.engine.AppUpdateChecker
import com.example.engine.SocialLinkHelper
import com.example.engine.UpdateCheckResult
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.ColorMotionLabCard
import com.example.ui.components.DeloCraftBlueprintLogo
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.OfflineAiModelsDialog
import com.example.ui.components.PaperWatermarkSection
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloMotionProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    initialTab: Int = 0,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val prefs by container.preferencesRepository.preferences.collectAsStateWithLifecycle(AppPreferences())
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var isAppUpToDate by remember { mutableStateOf(false) }
    var updateStatusText by remember { mutableStateOf<String?>(null) }
    var updateDialogState by remember { mutableStateOf<Pair<AppReleaseInfo, Boolean>?>(null) }
    var showOfflineModelsDialog by remember { mutableStateOf(false) }

    val copiedTemplate = stringResource(id = R.string.copied_to_clipboard)
    fun copyToClipboard(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        scope.launch {
            snackbarHostState.showSnackbar(
                String.format(java.util.Locale.getDefault(), copiedTemplate, label)
            )
        }
    }
    fun openLinkOrCopy(label: String, url: String) {
        if (!SocialLinkHelper.openSocialLink(context, url)) {
            copyToClipboard(label, url)
        }
    }

    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) {
            container.storageHelper.calculateTempCacheSizeBytes()
        }
    }

    val safImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                var added = 0
                for (u in uris) {
                    if (container.pdfRepository.importSafPdf(u) != null) added++
                }
                snackbarHostState.showSnackbar("Added $added PDF(s)")
            }
        }
    }

    val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

    LiquidGlassBackdrop {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Settings",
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
                val constrainedMax = if (adaptive.isTelevision || maxWidth >= 600.dp) 840.dp else maxWidth

                Column(
                    modifier = Modifier
                        .widthIn(max = constrainedMax)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = adaptive.overscanHorizontalPadding, vertical = if (adaptive.isWatch) 8.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (adaptive.isWatch) 12.dp else 18.dp)
                ) {
                    // Apple-style segmented tab control: General | Privacy | Open Source
                    SettingsSegmentedTabs(
                        selectedTab = selectedTab,
                        isWatch = adaptive.isWatch,
                        onSelectTab = { selectedTab = it }
                    )

                    val motion = LocalDeloMotionProfile.current
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            DeloMotion.tabSwitchSpec(
                                forward = targetState > initialState,
                                profile = motion
                            )
                        },
                        label = "settings_tab_content"
                    ) { tabIndex ->
                        when (tabIndex) {
                            1 -> PrivacyPolicyTabContent(
                                isWatch = adaptive.isWatch,
                                onOpenUrl = ::openLinkOrCopy,
                                onCopyUrl = ::copyToClipboard
                            )
                            2 -> OpenSourceTabContent(
                                isWatch = adaptive.isWatch,
                                onOpenUrl = ::openLinkOrCopy,
                                onCopyUrl = ::copyToClipboard
                            )
                            else -> Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(if (adaptive.isWatch) 12.dp else 18.dp)
                            ) {
                    // 100% Offline Privacy Banner
                    LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            DeloCraftBlueprintLogo(
                                modifier = Modifier.size(64.dp),
                                contentDescription = "DeloCraft offline blueprint logo"
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(id = R.string.offline_privacy_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = stringResource(id = R.string.offline_privacy_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Theme
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.themeMode == mode,
                                onClick = { scope.launch { container.preferencesRepository.setThemeMode(mode) } },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("settings_theme_${mode.name.lowercase()}")
                            )
                        }
                    }

                    ColorMotionLabCard(
                        selectedPalette = prefs.colorPalette,
                        selectedMotion = prefs.motionStyle,
                        selectedGlassStyle = prefs.glassSurfaceStyle,
                        selectedCornerStyle = prefs.cornerStyle,
                        ambientGlowEnabled = prefs.ambientGlowEnabled,
                        onSelectPalette = { palette ->
                            scope.launch { container.preferencesRepository.setColorPalette(palette) }
                        },
                        onSelectMotion = { style ->
                            scope.launch { container.preferencesRepository.setMotionStyle(style) }
                        },
                        onSelectGlassStyle = { glass ->
                            scope.launch { container.preferencesRepository.setGlassSurfaceStyle(glass) }
                        },
                        onSelectCornerStyle = { corner ->
                            scope.launch { container.preferencesRepository.setCornerStyle(corner) }
                        },
                        onToggleAmbientGlow = { enabled ->
                            scope.launch { container.preferencesRepository.setAmbientGlowEnabled(enabled) }
                        }
                    )

                    HorizontalDivider()

                    // Default Save Folder
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = "Default Save Folder",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = container.storageHelper.getDisplaySaveFolder(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Default Compression Quality
                    Text(
                        text = "Default Compression Quality",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompressionTier.entries.forEach { tier ->
                            FilterChip(
                                selected = prefs.defaultCompression == tier,
                                onClick = { scope.launch { container.preferencesRepository.setDefaultCompression(tier) } },
                                label = { Text(tier.label) }
                            )
                        }
                    }

                    // Default Page Size
                    Text(
                        text = "Default Page Size",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PageSizePreset.entries
                            .filter { it != PageSizePreset.CUSTOM }
                            .forEach { size ->
                                FilterChip(
                                    selected = prefs.defaultPageSize == size,
                                    onClick = { scope.launch { container.preferencesRepository.setDefaultPageSize(size) } },
                                    label = { Text(size.label) }
                                )
                            }
                    }

                    // Default Margin
                    Text(
                        text = "Default Page Margin",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PageMarginOption.entries.forEach { margin ->
                            FilterChip(
                                selected = prefs.defaultMargin == margin,
                                onClick = { scope.launch { container.preferencesRepository.setDefaultMargin(margin) } },
                                label = { Text(margin.label) }
                            )
                        }
                    }

                    // Default Reader Scroll Mode
                    Text(
                        text = "Default PDF Reader Mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderScrollMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.defaultReaderScrollMode == mode,
                                onClick = { scope.launch { container.preferencesRepository.setReaderScrollMode(mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    HorizontalDivider()

                    // Paper Watermark Logo (100% Offline)
                    Text(
                        text = "Paper Watermark",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Upload your own logo to print a subtle watermark behind text and borders on exported PDFs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PaperWatermarkSection(
                        config = prefs.paperWatermark,
                        watermarkEngine = container.paperWatermarkEngine,
                        onConfigChange = { updated ->
                            container.persistPaperWatermark(updated)
                        },
                        onError = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    HorizontalDivider()

                    // Smoothness & Performance
                    val activeProfile = remember(prefs.performanceMode) {
                        com.example.engine.DevicePerformanceProfile.detect(context, prefs.performanceMode)
                    }
                    LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Speed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Smoothness & Performance",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Active profile: ${activeProfile.tierLabel} · Render cache up to ${StorageHelper.formatFileSize(container.pdfRenderCache.cacheMaxBytes())}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PerformanceMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = prefs.performanceMode == mode,
                                        onClick = {
                                            container.applyPerformanceMode(mode)
                                            scope.launch { container.preferencesRepository.setPerformanceMode(mode) }
                                        },
                                        label = { Text(mode.label) },
                                        modifier = Modifier.testTag("settings_perf_${mode.name.lowercase()}")
                                    )
                                }
                            }
                            Text(
                                text = prefs.performanceMode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (activeProfile.isBudgetTier) {
                                    "Compact RGB_565 page buffers and lighter glass keep scrolling fluid on low-memory devices."
                                } else {
                                    "Full-color ARGB_8888 reader pages, ${activeProfile.maxParallelWorkers} parallel workers, and layered glass effects enabled."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider()

                    // Storage & Cache Cleanup
                    Text(
                        text = "Storage & Cache",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Temporary Cache",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = StorageHelper.formatFileSize(cacheBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val (freedDisk, remaining) = withContext(Dispatchers.IO) {
                                        val freed = container.storageHelper.clearTempCache()
                                        val left = container.storageHelper.calculateTempCacheSizeBytes()
                                        freed to left
                                    }
                                    container.pdfRenderCache.clearAll()
                                    container.trimAllMemoryCaches()
                                    cacheBytes = remaining
                                    snackbarHostState.showSnackbar(
                                        "Cleared ${StorageHelper.formatFileSize(freedDisk)}"
                                    )
                                }
                            },
                            modifier = Modifier.testTag("settings_clear_cache")
                        ) {
                            Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Clear")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Offline AI Models",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Manage cached translation & handwriting packs",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { showOfflineModelsDialog = true },
                            modifier = Modifier.testTag("settings_manage_ai_models")
                        ) {
                            Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Manage")
                        }
                    }

                    if (showOfflineModelsDialog) {
                        OfflineAiModelsDialog(
                            container = container,
                            onDismiss = { showOfflineModelsDialog = false },
                            onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                    }

                    HorizontalDivider()

                    // Permissions & Storage Access Framework
                    val hasFileAccess = StoragePermissionHelper.hasFileManagerPermission(context)
                    Text(
                        text = "Permissions",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Files: ${if (hasFileAccess) "Allowed" else "Off"} • Camera: ${if (cameraGranted) "Allowed" else "Asked when scanning"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!hasFileAccess) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(StoragePermissionHelper.buildAllFilesAccessIntent(context))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Turn on file access")
                        }
                    }
                    Button(
                        onClick = { safImportLauncher.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Open PDF from files")
                    }

                    HorizontalDivider()

                    // Automatic & Manual App Updates (GitHub Releases)
                    Text(
                        text = stringResource(id = R.string.updates_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AnimatedContent(
                                    targetState = Triple(isCheckingUpdate, isAppUpToDate, updateStatusText),
                                    contentKey = { it.first to it.second },
                                    transitionSpec = { DeloMotion.iconCrossfadeSpec() },
                                    label = "settings_update_icon_morph"
                                ) { (checking, upToDate, _) ->
                                    if (checking) {
                                        DeloOrbitalSpinner(
                                            size = 22.dp,
                                            strokeWidth = 2.3.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (upToDate) Icons.Filled.CheckCircle else Icons.Filled.SystemUpdate,
                                            contentDescription = if (upToDate) "Up to date" else null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "DeloCraft v${BuildConfig.VERSION_NAME}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = updateStatusText ?: stringResource(id = R.string.updates_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isAppUpToDate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Button(
                                enabled = !isCheckingUpdate,
                                onClick = {
                                    isCheckingUpdate = true
                                    isAppUpToDate = false
                                    updateStatusText = resources.getString(R.string.updates_checking)
                                    scope.launch {
                                        when (val result = AppUpdateChecker.checkForUpdates(context)) {
                                            is UpdateCheckResult.UpdateAvailable -> {
                                                isAppUpToDate = false
                                                updateStatusText = "Update available: ${result.release.title}"
                                                updateDialogState = result.release to true
                                            }
                                            is UpdateCheckResult.LatestBuildPrompt -> {
                                                isAppUpToDate = false
                                                updateStatusText = "Latest GitHub release: ${result.release.tagName}"
                                                updateDialogState = result.release to false
                                            }
                                            is UpdateCheckResult.UpToDate -> {
                                                isAppUpToDate = true
                                                updateStatusText = resources.getString(
                                                    R.string.updates_up_to_date_status,
                                                    result.latestTag
                                                )
                                                snackbarHostState.showSnackbar(
                                                    resources.getString(R.string.updates_up_to_date_snackbar)
                                                )
                                            }
                                            is UpdateCheckResult.Error -> {
                                                isAppUpToDate = false
                                                updateStatusText = result.message
                                                snackbarHostState.showSnackbar(result.message)
                                            }
                                        }
                                        isCheckingUpdate = false
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_check_updates_button")
                            ) {
                                if (isCheckingUpdate) {
                                    DeloOrbitalSpinner(
                                        size = 18.dp,
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(stringResource(id = R.string.updates_checking))
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.SystemUpdate,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(stringResource(id = R.string.updates_check_button))
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    // Developer Information
                    val devGithubHandle = stringResource(id = R.string.developer_github_handle)
                    val devGithubUrl = stringResource(id = R.string.developer_github_url)
                    val devInstagram = stringResource(id = R.string.developer_instagram_handle)
                    val devInstagramUrl = stringResource(id = R.string.developer_instagram_url)

                    Text(
                        text = stringResource(id = R.string.developer_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Soubhik Satpathi",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(id = R.string.developer_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                            // GitHub Contact Row — opens GitHub app or browser directly on developer profile
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusable()
                                    .clickable {
                                        if (!SocialLinkHelper.openSocialLink(context, devGithubUrl)) {
                                            copyToClipboard("GitHub", devGithubUrl)
                                        }
                                    }
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                                    .testTag("settings_dev_github_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Code,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.developer_github_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = devGithubHandle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = devGithubUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open GitHub profile",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                IconButton(
                                    onClick = { copyToClipboard("GitHub", devGithubUrl) },
                                    modifier = Modifier.testTag("settings_dev_copy_github")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy developer GitHub link",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                            // Instagram Contact Row — opens Instagram app directly on @soubhik_satpathi_official
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusable()
                                    .clickable {
                                        if (!SocialLinkHelper.openSocialLink(context, devInstagramUrl)) {
                                            copyToClipboard("Instagram ID", devInstagram)
                                        }
                                    }
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                                    .testTag("settings_dev_instagram_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AlternateEmail,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.developer_instagram_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = devInstagram,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open Instagram profile",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                IconButton(
                                    onClick = { copyToClipboard("Instagram ID", devInstagram) },
                                    modifier = Modifier.testTag("settings_dev_copy_instagram")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy developer Instagram handle",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    // Open Source notice & repository link
                    val repoUrl = stringResource(id = R.string.open_source_repo_url)
                    val repoDisplay = stringResource(id = R.string.open_source_repo_display)
                    Text(
                        text = stringResource(id = R.string.open_source_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LiquidGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_open_source_card"),
                        onClick = {
                            if (!SocialLinkHelper.openSocialLink(context, repoUrl)) {
                                copyToClipboard("Repository URL", repoUrl)
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(id = R.string.open_source_repo_display),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(id = R.string.open_source_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open source repository on GitHub",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            IconButton(
                                onClick = { copyToClipboard(repoDisplay, repoUrl) },
                                modifier = Modifier.testTag("settings_copy_repo_url")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copy repository URL",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(id = R.string.app_version_label, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 4.dp)
                            .testTag("settings_app_version")
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    updateDialogState?.let { (release, isNewer) ->
        AppUpdateDialog(
            release = release,
            isNewerConfirmed = isNewer,
            onDismiss = {
                AppUpdateChecker.dismissTag(context, release.tagName)
                updateDialogState = null
            },
            onDownloadApk = {
                release.actionBuildNumber?.let { AppUpdateChecker.acknowledgeBuild(context, it) }
                val opened = AppUpdateChecker.openSafeGitHubUrl(context, release.apkDownloadUrl)
                if (!opened) {
                    scope.launch {
                        snackbarHostState.showSnackbar("Couldn't open browser for download.")
                    }
                }
                updateDialogState = null
            },
            onViewRelease = {
                val opened = AppUpdateChecker.openSafeGitHubUrl(context, release.releaseUrl)
                if (!opened) {
                    scope.launch {
                        snackbarHostState.showSnackbar("Couldn't open GitHub release page.")
                    }
                }
            },
            onMarkInstalled = release.actionBuildNumber?.let { buildNum ->
                {
                    AppUpdateChecker.acknowledgeBuild(context, buildNum)
                    isAppUpToDate = true
                    updateStatusText = resources.getString(
                        R.string.updates_up_to_date_status,
                        release.tagName
                    )
                    updateDialogState = null
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            resources.getString(R.string.updates_up_to_date_snackbar)
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun SettingsSegmentedTabs(
    selectedTab: Int,
    isWatch: Boolean,
    onSelectTab: (Int) -> Unit
) {
    val tabs = listOf(
        Triple(0, stringResource(id = R.string.settings_tab_general), "settings_tab_general"),
        Triple(1, stringResource(id = R.string.settings_tab_privacy), "settings_tab_privacy"),
        Triple(2, if (isWatch) "Source" else stringResource(id = R.string.settings_tab_open_source), "settings_tab_opensource")
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEach { (index, label, tag) ->
            val selected = selectedTab == index
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.surface else Color.Transparent
                    )
                    .clickable { onSelectTab(index) }
                    .padding(horizontal = if (isWatch) 4.dp else 8.dp, vertical = 8.dp)
                    .testTag(tag),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = if (isWatch) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
