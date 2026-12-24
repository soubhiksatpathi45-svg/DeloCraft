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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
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
import com.example.ui.screens.ConversionSuccessScreen
import com.example.ui.screens.GalleryPickerScreen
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
            if (bestMode != null && bestMode.refreshRate > currentMode.refreshRate + 1f) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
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
                reducedGlassEffects = profile.reducedGlassEffects
            ) {
                val navController = rememberNavController()
                val navMs = profile.navTransitionDurationMs

                val homeViewModel: HomeViewModel = viewModel(
                    factory = HomeViewModel.factory(appContainer)
                )
                val workspaceViewModel: SharedWorkspaceViewModel = viewModel(
                    factory = SharedWorkspaceViewModel.factory(context, appContainer)
                )

                val splashCompleted = remember { mutableStateOf(false) }
                val pendingIncomingDocId = remember { mutableStateOf<Long?>(null) }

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

                val silkEase = remember { DeloMotion.SilkEase }
                val appleLaunchEase = remember { DeloMotion.AppleEase }
                val popMs = (navMs * 0.90f).toInt()
                NavHost(
                    navController = navController,
                    startDestination = DeloRoute.Splash,
                    enterTransition = {
                        fadeIn(tween((navMs * 0.72f).toInt(), easing = silkEase)) +
                            scaleIn(tween(navMs, easing = silkEase), initialScale = 0.96f) +
                            slideInHorizontally(tween(navMs, easing = silkEase)) { it / 3 }
                    },
                    exitTransition = {
                        fadeOut(tween((navMs * 0.80f).toInt(), easing = appleLaunchEase), targetAlpha = 0.35f) +
                            scaleOut(tween(navMs, easing = silkEase), targetScale = 0.94f) +
                            slideOutHorizontally(tween(navMs, easing = silkEase)) { -it / 6 }
                    },
                    popEnterTransition = {
                        fadeIn(tween((popMs * 0.85f).toInt(), easing = silkEase), initialAlpha = 0.35f) +
                            scaleIn(tween(popMs, easing = silkEase), initialScale = 0.94f) +
                            slideInHorizontally(tween(popMs, easing = silkEase)) { -it / 6 }
                    },
                    popExitTransition = {
                        fadeOut(tween((popMs * 0.75f).toInt(), easing = appleLaunchEase)) +
                            scaleOut(tween(popMs, easing = silkEase), targetScale = 0.96f) +
                            slideOutHorizontally(tween(popMs, easing = silkEase)) { it / 3 }
                    }
                ) {
                    composable<DeloRoute.Splash>(
                        enterTransition = { fadeIn(tween(180, easing = silkEase)) },
                        exitTransition = {
                            fadeOut(tween((navMs * 1.25f).toInt(), easing = silkEase)) +
                                scaleOut(
                                    animationSpec = tween((navMs * 1.25f).toInt(), easing = silkEase),
                                    targetScale = 1.07f
                                )
                        }
                    ) {
                        SplashScreen(
                            splashDurationMs = profile.splashDurationMs,
                            onFinished = {
                                splashCompleted.value = true
                                val nextRoute = if (StoragePermissionHelper.hasFileManagerPermission(context)) {
                                    DeloRoute.Home
                                } else {
                                    DeloRoute.PermissionGate
                                }
                                navController.navigate(nextRoute) {
                                    popUpTo(DeloRoute.Splash) { inclusive = true }
                                }
                                val docId = pendingIncomingDocId.value
                                if (docId != null) {
                                    pendingIncomingDocId.value = null
                                    navController.navigate(DeloRoute.PdfReader(docId)) {
                                        launchSingleTop = true
                                    }
                                }
                            }
                        )
                    }

                    composable<DeloRoute.PermissionGate>(
                        enterTransition = {
                            fadeIn(tween((navMs * 1.45f).toInt(), easing = DeloMotion.SilkEase)) +
                                scaleIn(
                                    animationSpec = tween((navMs * 1.45f).toInt(), easing = DeloMotion.SilkEase),
                                    initialScale = 0.94f
                                )
                        }
                    ) {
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

                    composable<DeloRoute.Home>(
                        enterTransition = {
                            fadeIn(tween((navMs * 1.45f).toInt(), easing = DeloMotion.SilkEase)) +
                                scaleIn(
                                    animationSpec = tween((navMs * 1.45f).toInt(), easing = DeloMotion.SilkEase),
                                    initialScale = 0.94f
                                )
                        }
                    ) {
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
                            onNavigateToSettings = {
                                navController.navigate(DeloRoute.Settings) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable<DeloRoute.ToolsHub> {
                        ToolsHubScreen(
                            container = appContainer,
                            homeViewModel = homeViewModel,
                            onBack = { navController.popBackStack() },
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
                            }
                        )
                    }

                    composable<DeloRoute.GalleryPicker> { entry ->
                        val route = entry.toRoute<DeloRoute.GalleryPicker>()
                        GalleryPickerScreen(
                            appendMode = route.appendMode,
                            workspaceViewModel = workspaceViewModel,
                            onBack = { navController.popBackStack() },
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
                                    navController.popBackStack()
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
                            onBack = { navController.popBackStack() },
                            onFinishedScanning = {
                                if (route.appendMode) {
                                    navController.popBackStack()
                                } else {
                                    navController.navigate(DeloRoute.Workspace) {
                                        popUpTo(DeloRoute.Home)
                                    }
                                }
                            },
                            startInIdCardMode = route.startInIdCardMode
                        )
                    }

                    composable<DeloRoute.Workspace> {
                        WorkspaceScreen(
                            container = appContainer,
                            workspaceViewModel = workspaceViewModel,
                            onBack = { navController.popBackStack() },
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
                            onBack = { navController.popBackStack() }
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
                            onBack = { navController.popBackStack() },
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
                            onBack = { navController.popBackStack() },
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
                            onBack = { navController.popBackStack() },
                            onOpenReader = { docId ->
                                navController.navigate(DeloRoute.PdfReader(docId)) {
                                    popUpTo(DeloRoute.Home)
                                }
                            },
                            preferUnlock = route.preferUnlock
                        )
                    }

                    composable<DeloRoute.Settings> {
                        SettingsScreen(
                            container = appContainer,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
