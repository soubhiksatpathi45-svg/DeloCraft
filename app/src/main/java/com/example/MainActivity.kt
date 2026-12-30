package com.example

import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.StoragePermissionHelper
import com.example.domain.model.AppPreferences
import com.example.engine.DevicePerformanceProfile
import com.example.engine.runCatchingCancellable
import com.example.ui.navigation.DeloRoute
import com.example.ui.screens.CameraScannerScreen
import com.example.ui.screens.CameraTranslateScreen
import com.example.ui.screens.ConversionSuccessScreen
import com.example.ui.screens.GalleryPickerScreen
import com.example.ui.screens.HandwritingPadScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HomeViewModel
import com.example.ui.screens.ImageEditorScreen
import com.example.ui.screens.PdfAnnotatorScreen
import com.example.ui.screens.PdfReaderScreen
import com.example.ui.screens.PdfToolsScreen
import com.example.ui.screens.PermissionGateScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.ToolsHubScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.DeloCraftTheme
import com.example.ui.theme.DeloMotion
import com.example.ui.viewmodel.SharedWorkspaceViewModel

class MainActivity : ComponentActivity() {
    private val pendingIncomingPdfUri = mutableStateOf<Uri?>(null)

    private fun extractPdfUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPdfUri(intent)?.let { uri ->
            pendingIncomingPdfUri.value = uri
        }
    }

    private fun enableHighRefreshRate() {
        runCatching {
            val dm = getSystemService(DisplayManager::class.java)
            val disp = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
            val currentMode = disp.mode
            val bestMode = disp.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
            if (bestMode != null) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
                    preferredRefreshRate = bestMode.refreshRate
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        enableHighRefreshRate()

        if (savedInstanceState == null) {
            pendingIncomingPdfUri.value = extractPdfUri(intent)
        }

        val appContainer = (application as DeloCraftApp).container

        setContent {
            val prefs by appContainer.preferencesRepository.preferences
                .collectAsStateWithLifecycle(AppPreferences())

            val context = LocalContext.current
            val profile = remember(prefs.performanceMode) {
                DevicePerformanceProfile.detect(context.applicationContext, prefs.performanceMode)
            }
            LaunchedEffect(profile) {
                if (appContainer.performanceProfile != profile) {
                    appContainer.applyPerformanceMode(prefs.performanceMode)
                }
            }

            DeloCraftTheme(
                themeMode = prefs.themeMode,
                colorPalette = prefs.colorPalette,
                motionStyle = prefs.motionStyle,
                glassSurfaceStyle = prefs.glassSurfaceStyle,
                cornerStyle = prefs.cornerStyle,
                ambientGlowEnabled = prefs.ambientGlowEnabled,
                reducedGlassEffects = profile.reducedGlassEffects
            ) {
                val navController = rememberNavController()
                val safePopBackStack: () -> Unit = {
                    val entry = navController.currentBackStackEntry
                    if (entry?.lifecycle?.currentState == Lifecycle.State.RESUMED &&
                        navController.previousBackStackEntry != null
                    ) {
                        navController.popBackStack()
                    }
                }
                val navMs = profile.navTransitionDurationMs

                val homeViewModel: HomeViewModel = viewModel(
                    factory = HomeViewModel.factory(appContainer)
                )
                val workspaceViewModel: SharedWorkspaceViewModel = viewModel(
                    factory = SharedWorkspaceViewModel.factory(context, appContainer)
                )

                val splashRevealStarted = remember { mutableStateOf(false) }
                val splashCompleted = remember { mutableStateOf(false) }
                val splashAudioFinished = remember { mutableStateOf(false) }
                val revealProgress = remember { Animatable(0f) }
                val pendingIncomingDocId = remember { mutableStateOf<Long?>(null) }

                val startDestination = remember {
                    if (StoragePermissionHelper.hasFileManagerPermission(context)) {
                        DeloRoute.Home
                    } else {
                        DeloRoute.PermissionGate
                    }
                }

                // Drive a silky GPU-only zoom-through dissolve overlapping the final music tail
                val silkEase = remember { DeloMotion.SilkEase }
                val appleLaunchEase = remember { DeloMotion.AppleEase }
                val densityPx = LocalDensity.current.density

                LaunchedEffect(splashRevealStarted.value) {
                    if (splashRevealStarted.value) {
                        revealProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = if (profile.reducedGlassEffects) 360 else 640,
                                easing = silkEase
                            )
                        )
                        if (splashAudioFinished.value) {
                            splashCompleted.value = true
                            val docId = pendingIncomingDocId.value
                            if (docId != null) {
                                pendingIncomingDocId.value = null
                                navController.navigate(DeloRoute.PdfReader(docId)) {
                                    launchSingleTop = true
                                }
                            }
                        }
                    }
                }

                LaunchedEffect(splashAudioFinished.value) {
                    if (splashAudioFinished.value && revealProgress.value >= 0.999f) {
                        splashCompleted.value = true
                        val docId = pendingIncomingDocId.value
                        if (docId != null) {
                            pendingIncomingDocId.value = null
                            navController.navigate(DeloRoute.PdfReader(docId)) {
                                launchSingleTop = true
                            }
                        }
                    }
                }

                // Handle external "Open with DeloCraft" / Share PDF intents safely once per intent
                val incomingUri = pendingIncomingPdfUri.value
                LaunchedEffect(incomingUri) {
                    if (incomingUri != null) {
                        pendingIncomingPdfUri.value = null
                        val imported = runCatchingCancellable {
                            appContainer.pdfRepository.importSafPdf(incomingUri)
                        }.getOrNull()
                        if (imported != null) {
                            if (splashCompleted.value) {
                                navController.navigate(DeloRoute.PdfReader(imported.id)) {
                                    launchSingleTop = true
                                }
                            } else {
                                pendingIncomingDocId.value = imported.id
                            }
                        }
                    }
                }

                val activeMotionProfile = com.example.ui.theme.LocalDeloMotionProfile.current
                val smoothNavMs = (navMs * activeMotionProfile.navDurationMultiplier).toInt().coerceIn(190, 560)
                val popMs = (smoothNavMs * 0.90f).toInt()

                Box(modifier = Modifier.fillMaxSize()) {
                    // Main UI pre-warmed beneath the intro overlay for zero-hitch editorial reveal
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (!splashCompleted.value) {
                                    val p = revealProgress.value
                                    val s = 1.028f - 0.028f * p
                                    scaleX = s
                                    scaleY = s
                                    translationY = (1f - p) * 10f * densityPx
                                    alpha = (0.20f + 0.80f * p).coerceIn(0f, 1f)
                                } else {
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationY = 0f
                                    alpha = 1f
                                }
                            }
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = startDestination,
                            enterTransition = {
                                fadeIn(tween((smoothNavMs * 0.72f).toInt(), delayMillis = (smoothNavMs * 0.12f).toInt(), easing = DeloMotion.SilkEase)) +
                                    slideInHorizontally(tween(smoothNavMs, easing = DeloMotion.EmphasizedDecel)) { it / 8 } +
                                    scaleIn(tween(smoothNavMs, easing = DeloMotion.EmphasizedDecel), initialScale = 0.985f)
                            },
                            exitTransition = {
                                fadeOut(tween((smoothNavMs * 0.34f).toInt(), easing = appleLaunchEase)) +
                                    slideOutHorizontally(tween((smoothNavMs * 0.62f).toInt(), easing = appleLaunchEase)) { -it / 16 } +
                                    scaleOut(tween((smoothNavMs * 0.62f).toInt(), easing = appleLaunchEase), targetScale = 0.97f)
                            },
                            popEnterTransition = {
                                fadeIn(tween((popMs * 0.72f).toInt(), delayMillis = (popMs * 0.10f).toInt(), easing = DeloMotion.SilkEase)) +
                                    slideInHorizontally(tween(popMs, easing = DeloMotion.EmphasizedDecel)) { -it / 12 } +
                                    scaleIn(tween(popMs, easing = DeloMotion.EmphasizedDecel), initialScale = 0.97f)
                            },
                            popExitTransition = {
                                fadeOut(tween((popMs * 0.34f).toInt(), easing = appleLaunchEase)) +
                                    slideOutHorizontally(tween((popMs * 0.62f).toInt(), easing = appleLaunchEase)) { it / 10 } +
                                    scaleOut(tween((popMs * 0.62f).toInt(), easing = appleLaunchEase), targetScale = 0.985f)
                            }
                        ) {
                            composable<DeloRoute.PermissionGate> {
                                PermissionGateScreen(
                                    onPermissionGranted = {
                                        homeViewModel.refreshDevicePdfs(force = true)
                                        navController.navigate(DeloRoute.Home) {
                                            popUpTo(DeloRoute.PermissionGate) { inclusive = true }
                                        }
                                    },
                                    onDeclineExit = {
                                        finishAffinity()
                                    }
                                )
                            }

                            composable<DeloRoute.Home> {
                        HomeScreen(
                            container = appContainer,
                            homeViewModel = homeViewModel,
                            workspaceViewModel = workspaceViewModel,
                            onNavigateToGallery = {
                                navController.navigate(DeloRoute.GalleryPicker(appendMode = false)) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToCamera = { idCardMode ->
                                navController.navigate(
                                    DeloRoute.CameraScanner(
                                        appendMode = false,
                                        startInIdCardMode = idCardMode
                                    )
                                ) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToWorkspace = {
                                navController.navigate(DeloRoute.Workspace) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToReader = { docId ->
                                navController.navigate(DeloRoute.PdfReader(docId)) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToAnnotator = { docId, toolName ->
                                navController.navigate(DeloRoute.PdfAnnotator(docId, toolName)) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToTools = { toolIdx, preselectedId, preferUnlock ->
                                navController.navigate(
                                    DeloRoute.PdfTools(toolIdx, preselectedId, preferUnlock)
                                ) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToToolsHub = {
                                navController.navigate(DeloRoute.ToolsHub) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToSettings = { initialTab ->
                                navController.navigate(DeloRoute.Settings(initialTab = initialTab)) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToCameraTranslate = {
                                navController.navigate(DeloRoute.CameraTranslate) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToHandwriting = {
                                navController.navigate(DeloRoute.HandwritingPad) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable<DeloRoute.ToolsHub> {
                        ToolsHubScreen(
                            container = appContainer,
                            homeViewModel = homeViewModel,
                            onBack = safePopBackStack,
                            onNavigateToGallery = {
                                navController.navigate(DeloRoute.GalleryPicker(appendMode = false)) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToCamera = { idCardMode ->
                                navController.navigate(
                                    DeloRoute.CameraScanner(
                                        appendMode = false,
                                        startInIdCardMode = idCardMode
                                    )
                                ) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToReader = { docId ->
                                navController.navigate(DeloRoute.PdfReader(docId)) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToAnnotator = { docId, toolName ->
                                navController.navigate(DeloRoute.PdfAnnotator(docId, toolName)) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToTools = { toolIdx, preselectedId, preferUnlock ->
                                navController.navigate(
                                    DeloRoute.PdfTools(toolIdx, preselectedId, preferUnlock)
                                ) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToCameraTranslate = {
                                navController.navigate(DeloRoute.CameraTranslate) {
                                    launchSingleTop = true
                                }
                            },
                            onNavigateToHandwriting = {
                                navController.navigate(DeloRoute.HandwritingPad) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable<DeloRoute.GalleryPicker> { entry ->
                        val route = entry.toRoute<DeloRoute.GalleryPicker>()
                        GalleryPickerScreen(
                            appendMode = route.appendMode,
                            workspaceViewModel = workspaceViewModel,
                            onBack = safePopBackStack,
                            onOpenCamera = {
                                navController.navigate(
                                    DeloRoute.CameraScanner(
                                        appendMode = route.appendMode,
                                        startInIdCardMode = false
                                    )
                                )
                            },
                            onImported = {
                                if (route.appendMode) {
                                    safePopBackStack()
                                } else {
                                    navController.navigate(DeloRoute.Workspace) {
                                        popUpTo(DeloRoute.Home)
                                    }
                                }
                            }
                        )
                    }

                    composable<DeloRoute.CameraScanner> { entry ->
                        val route = entry.toRoute<DeloRoute.CameraScanner>()
                        CameraScannerScreen(
                            container = appContainer,
                            appendMode = route.appendMode,
                            workspaceViewModel = workspaceViewModel,
                            onBack = safePopBackStack,
                            onFinishedScanning = {
                                if (route.appendMode) {
                                    safePopBackStack()
                                } else {
                                    navController.navigate(DeloRoute.Workspace) {
                                        popUpTo(DeloRoute.Home)
                                    }
                                }
                            },
                            startInIdCardMode = route.startInIdCardMode,
                            onOpenCameraTranslate = {
                                navController.navigate(DeloRoute.CameraTranslate) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable<DeloRoute.Workspace> {
                        WorkspaceScreen(
                            container = appContainer,
                            workspaceViewModel = workspaceViewModel,
                            onBack = safePopBackStack,
                            onAddFromGallery = {
                                navController.navigate(DeloRoute.GalleryPicker(appendMode = true)) {
                                    launchSingleTop = true
                                }
                            },
                            onAddFromCamera = {
                                navController.navigate(DeloRoute.CameraScanner(appendMode = true)) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenEditor = { idx ->
                                navController.navigate(DeloRoute.ImageEditor(initialIndex = idx)) {
                                    launchSingleTop = true
                                }
                            },
                            onConversionSuccess = { createdDoc ->
                                navController.navigate(DeloRoute.ConversionSuccess(createdDoc.id)) {
                                    popUpTo(DeloRoute.Home)
                                }
                            }
                        )
                    }

                    composable<DeloRoute.ImageEditor> { entry ->
                        val route = entry.toRoute<DeloRoute.ImageEditor>()
                        ImageEditorScreen(
                            initialIndex = route.initialIndex,
                            container = appContainer,
                            workspaceViewModel = workspaceViewModel,
                            onBack = safePopBackStack
                        )
                    }

                    composable<DeloRoute.ConversionSuccess> { entry ->
                        val route = entry.toRoute<DeloRoute.ConversionSuccess>()
                        ConversionSuccessScreen(
                            documentId = route.documentId,
                            container = appContainer,
                            onOpenPdf = { docId ->
                                navController.navigate(DeloRoute.PdfReader(docId)) {
                                    popUpTo(DeloRoute.Home)
                                }
                            },
                            onOpenAnnotator = { docId, toolName ->
                                navController.navigate(DeloRoute.PdfAnnotator(docId, toolName)) {
                                    popUpTo(DeloRoute.Home)
                                }
                            },
                            onDoneHome = {
                                navController.popBackStack(DeloRoute.Home, inclusive = false)
                            }
                        )
                    }

                    composable<DeloRoute.PdfReader> { entry ->
                        val route = entry.toRoute<DeloRoute.PdfReader>()
                        PdfReaderScreen(
                            documentId = route.documentId,
                            container = appContainer,
                            onBack = safePopBackStack,
                            onOpenAnnotator = { docId ->
                                navController.navigate(DeloRoute.PdfAnnotator(docId)) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable<DeloRoute.PdfAnnotator> { entry ->
                        val route = entry.toRoute<DeloRoute.PdfAnnotator>()
                        PdfAnnotatorScreen(
                            documentId = route.documentId,
                            container = appContainer,
                            onBack = safePopBackStack,
                            onSaved = { savedId ->
                                navController.navigate(DeloRoute.PdfReader(savedId)) {
                                    popUpTo(DeloRoute.Home)
                                }
                            },
                            initialToolName = route.initialToolName
                        )
                    }

                    composable<DeloRoute.PdfTools> { entry ->
                        val route = entry.toRoute<DeloRoute.PdfTools>()
                        PdfToolsScreen(
                            initialToolIndex = route.initialToolIndex,
                            preselectedDocId = route.preselectedDocId,
                            container = appContainer,
                            onBack = safePopBackStack,
                            onOpenReader = { docId ->
                                navController.navigate(DeloRoute.PdfReader(docId)) {
                                    popUpTo(DeloRoute.Home)
                                }
                            },
                            preferUnlock = route.preferUnlock,
                            initialText = route.initialText,
                            onOpenCameraTranslate = {
                                navController.navigate(DeloRoute.CameraTranslate) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable<DeloRoute.CameraTranslate> {
                        CameraTranslateScreen(
                            container = appContainer,
                            onBack = safePopBackStack,
                            onOpenReader = { docId ->
                                navController.navigate(DeloRoute.PdfReader(docId)) {
                                    popUpTo(DeloRoute.Home)
                                }
                            }
                        )
                    }

                    composable<DeloRoute.HandwritingPad> {
                        HandwritingPadScreen(
                            container = appContainer,
                            onBack = safePopBackStack,
                            onOpenReader = { docId ->
                                navController.navigate(DeloRoute.PdfReader(docId)) {
                                    popUpTo(DeloRoute.Home)
                                }
                            },
                            onTranslateText = { text ->
                                navController.navigate(
                                    DeloRoute.PdfTools(
                                        initialToolIndex = com.example.ui.screens.PdfToolCategory.TRANSLATE.ordinal,
                                        preselectedDocId = -1L,
                                        preferUnlock = false,
                                        initialText = text
                                    )
                                ) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable<DeloRoute.Settings> { entry ->
                        val route = entry.toRoute<DeloRoute.Settings>()
                        SettingsScreen(
                            container = appContainer,
                            initialTab = route.initialTab,
                            onBack = safePopBackStack
                        )
                    }
                }
                    }

                    // Seamless cinema intro overlay zooming & dissolving gently off the pre-warmed UI
                    if (!splashCompleted.value) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val p = revealProgress.value
                                    val s = 1f + 0.065f * p
                                    scaleX = s
                                    scaleY = s
                                    alpha = (1f - p).coerceIn(0f, 1f)
                                }
                        ) {
                            SplashScreen(
                                splashDurationMs = profile.splashDurationMs,
                                onRevealStart = {
                                    splashRevealStarted.value = true
                                },
                                onFinished = {
                                    splashAudioFinished.value = true
                                    splashRevealStarted.value = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
