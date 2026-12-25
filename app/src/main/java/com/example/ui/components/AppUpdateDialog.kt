package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.engine.ApkDownloadState
import com.example.engine.AppReleaseInfo
import com.example.engine.AppUpdateInstaller
import com.example.ui.theme.DeloMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AppUpdateDialog(
    release: AppReleaseInfo,
    isNewerConfirmed: Boolean,
    onDismiss: () -> Unit,
    onDownloadApk: () -> Unit,
    onViewRelease: () -> Unit,
    onMarkInstalled: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val stateFlow = remember(release.tagName) { MutableStateFlow<ApkDownloadState>(ApkDownloadState.Idle) }
    val downloadState by stateFlow.collectAsStateWithLifecycle()
    var activeJob by remember(release.tagName) { mutableStateOf<Job?>(null) }
    var awaitingPermissionReturn by remember(release.tagName) { mutableStateOf(false) }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
    }

    fun startInAppDownload() {
        cancelDownload()
        stateFlow.value = ApkDownloadState.Downloading(0L, -1L)
        activeJob = scope.launch {
            val result = AppUpdateInstaller.downloadApk(
                context = context,
                apkUrl = release.apkDownloadUrl,
                onProgress = { downloaded, total ->
                    stateFlow.value = ApkDownloadState.Downloading(downloaded, total)
                }
            )
            activeJob = null
            result.fold(
                onSuccess = { apkFile ->
                    if (AppUpdateInstaller.canInstallPackages(context)) {
                        stateFlow.value = ApkDownloadState.ReadyToInstall(apkFile)
                        if (!AppUpdateInstaller.launchApkInstaller(context, apkFile)) {
                            stateFlow.value = ApkDownloadState.Error(
                                "Couldn't open Android's installer. Try Open in Browser."
                            )
                        }
                    } else {
                        stateFlow.value = ApkDownloadState.NeedsInstallPermission(apkFile)
                    }
                },
                onFailure = { error ->
                    stateFlow.value = ApkDownloadState.Error(
                        error.message ?: "Couldn't download update. Check your connection and try again."
                    )
                }
            )
        }
    }

    // Resume installer cleanly when returning from "Allow from this source" and cancel active download on dispose.
    DisposableEffect(lifecycleOwner, release.tagName) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingPermissionReturn) {
                val current = stateFlow.value
                if (current is ApkDownloadState.NeedsInstallPermission &&
                    AppUpdateInstaller.canInstallPackages(context)
                ) {
                    awaitingPermissionReturn = false
                    stateFlow.value = ApkDownloadState.ReadyToInstall(current.apkFile)
                    if (!AppUpdateInstaller.launchApkInstaller(context, current.apkFile)) {
                        stateFlow.value = ApkDownloadState.Error(
                            "Couldn't open Android's installer. Try Open in Browser."
                        )
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cancelDownload()
        }
    }

    val currentState = downloadState
    val isDownloading = currentState is ApkDownloadState.Downloading

    AlertDialog(
        onDismissRequest = {
            if (!isDownloading) {
                onDismiss()
            }
        },
        icon = {
            UpdateHeroVisual(state = currentState)
        },
        title = {
            val titleText = when (currentState) {
                is ApkDownloadState.Downloading -> "Downloading Update…"
                is ApkDownloadState.NeedsInstallPermission -> "Allow App Installs"
                is ApkDownloadState.ReadyToInstall -> "Ready to Install!"
                is ApkDownloadState.Error -> "Update Failed"
                ApkDownloadState.Idle -> if (isNewerConfirmed) "Update Available" else "Latest GitHub Release"
            }
            AnimatedContent(
                targetState = titleText,
                transitionSpec = {
                    (fadeIn(tween(260, easing = DeloMotion.SilkEase)) +
                        slideInVertically(tween(260, easing = DeloMotion.SilkEase)) { it / 4 }) togetherWith
                        (fadeOut(tween(180, easing = DeloMotion.AppleEase)) + slideOutVertically(tween(180, easing = DeloMotion.AppleEase)) { -it / 5 })
                },
                label = "update_title_anim"
            ) { text ->
                Text(
                    text = text,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = release.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        val dateSuffix = release.publishedAt?.let { " • $it" }.orEmpty()
                        Text(
                            text = "Installed: v${BuildConfig.VERSION_NAME} • Latest: ${release.tagName}$dateSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }

                AnimatedContent(
                    targetState = currentState,
                    contentKey = { it::class },
                    transitionSpec = {
                        (fadeIn(tween(280, easing = DeloMotion.SilkEase)) +
                            scaleIn(DeloMotion.liquidSpring(), initialScale = 0.965f)) togetherWith
                            (fadeOut(tween(190, easing = DeloMotion.AppleEase)) + scaleOut(tween(190, easing = DeloMotion.AppleEase), targetScale = 0.975f))
                    },
                    label = "update_body_anim"
                ) { state ->
                    when (state) {
                        ApkDownloadState.Idle -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (release.notes.isNotBlank()) {
                                    Text(
                                        text = release.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "Downloads directly inside DeloCraft and opens Android's installer.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Tip: If a build uses a new signing key, uninstall the previous version first (Samsung users may also need Auto Blocker off).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = onViewRelease,
                                        modifier = Modifier.testTag("update_dialog_view_github")
                                    ) {
                                        Text("View on GitHub")
                                    }
                                    if (onMarkInstalled != null) {
                                        TextButton(
                                            onClick = onMarkInstalled,
                                            modifier = Modifier.testTag("update_dialog_mark_current")
                                        ) {
                                            Text("Mark as current")
                                        }
                                    }
                                }
                            }
                        }

                        is ApkDownloadState.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ShimmerUpdateProgressBar(progress = state.progress)
                                val progress = state.progress
                                val label = if (progress != null) {
                                    val pct = (progress * 100f).toInt().coerceIn(0, 100)
                                    "$pct% • ${AppUpdateInstaller.formatBytes(state.downloadedBytes)} / ${AppUpdateInstaller.formatBytes(state.totalBytes)}"
                                } else {
                                    "${AppUpdateInstaller.formatBytes(state.downloadedBytes)} downloaded…"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        is ApkDownloadState.NeedsInstallPermission -> {
                            Text(
                                text = "The update is downloaded! Turn on \"Allow from this source\" once in Settings so DeloCraft can open Android's installer.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        is ApkDownloadState.ReadyToInstall -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Update downloaded and verified. Tap Install Now if Android's installer didn't open automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "If Android shows a signature conflict on a temporary debug build, uninstall the older version first.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        is ApkDownloadState.Error -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                TextButton(
                                    onClick = onDownloadApk,
                                    modifier = Modifier.testTag("update_dialog_browser_fallback")
                                ) {
                                    Text("Open in Browser")
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            when (currentState) {
                is ApkDownloadState.Downloading -> {
                    TextButton(
                        onClick = {
                            cancelDownload()
                            stateFlow.value = ApkDownloadState.Idle
                        },
                        modifier = Modifier.testTag("update_dialog_cancel")
                    ) {
                        Text("Cancel")
                    }
                }
                else -> {
                    TextButton(
                        onClick = {
                            cancelDownload()
                            onDismiss()
                        },
                        modifier = Modifier.testTag("update_dialog_later")
                    ) {
                        Text("Later")
                    }
                }
            }
        },
        confirmButton = {
            when (currentState) {
                ApkDownloadState.Idle -> {
                    Button(
                        onClick = { startInAppDownload() },
                        modifier = Modifier.testTag("update_dialog_download")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RocketLaunch,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Update Now")
                    }
                }
                is ApkDownloadState.Downloading -> {
                    // Cancel lives in dismissButton while downloading.
                }
                is ApkDownloadState.NeedsInstallPermission -> {
                    Button(
                        onClick = {
                            awaitingPermissionReturn = true
                            val opened = AppUpdateInstaller.openUnknownAppSourcesSettings(context)
                            if (!opened) {
                                awaitingPermissionReturn = false
                                stateFlow.value = ApkDownloadState.Error(
                                    "Couldn't open install settings. Enable unknown app installs for DeloCraft in Settings."
                                )
                            }
                        },
                        modifier = Modifier.testTag("update_dialog_allow_install")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Allow & Install")
                    }
                }
                is ApkDownloadState.ReadyToInstall -> {
                    Button(
                        onClick = {
                            if (!AppUpdateInstaller.launchApkInstaller(context, currentState.apkFile)) {
                                stateFlow.value = ApkDownloadState.Error(
                                    "Couldn't open Android's installer. Try Open in Browser."
                                )
                            }
                        },
                        modifier = Modifier.testTag("update_dialog_install_now")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.InstallMobile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Install Now")
                    }
                }
                is ApkDownloadState.Error -> {
                    Button(
                        onClick = { startInAppDownload() },
                        modifier = Modifier.testTag("update_dialog_retry")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
        }
    )
}

@Composable
private fun UpdateHeroVisual(state: ApkDownloadState) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val errorColor = MaterialTheme.colorScheme.error
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    val infinite = rememberInfiniteTransition(label = "update_hero_loop")
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "update_orbit_spin"
    )
    val floatOffset by infinite.animateFloat(
        initialValue = -3.5f,
        targetValue = 3.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "update_float_bob"
    )
    val pulseScale by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "update_pulse"
    )

    val burstProgress = remember { Animatable(0f) }
    val errorShake = remember { Animatable(0f) }
    val animatedArcProgress by animateFloatAsState(
        targetValue = if (state is ApkDownloadState.Downloading) (state.progress ?: 0.25f) else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 220f),
        label = "update_arc_progress"
    )

    LaunchedEffect(state::class) {
        when (state) {
            is ApkDownloadState.ReadyToInstall -> {
                burstProgress.snapTo(0f)
                burstProgress.animateTo(1f, animationSpec = tween(720, easing = DeloMotion.SilkEase))
            }
            is ApkDownloadState.Error -> {
                errorShake.snapTo(0f)
                for (target in listOf(-9f, 9f, -5.5f, 5.5f, -2f, 0f)) {
                    errorShake.animateTo(target, tween(65, easing = DeloMotion.AppleEase))
                }
            }
            else -> Unit
        }
    }

    Box(
        modifier = Modifier
            .size(84.dp)
            .graphicsLayer { translationX = errorShake.value },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f

            when (state) {
                ApkDownloadState.Idle -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(primary.copy(alpha = 0.28f), secondary.copy(alpha = 0.10f), Color.Transparent),
                            center = center,
                            radius = maxR * pulseScale
                        ),
                        radius = maxR * pulseScale,
                        center = center
                    )
                    // Two delicate orbiting spark dots
                    rotate(degrees = spinAngle * 0.45f, pivot = center) {
                        val orbitR = maxR * 0.80f
                        for (angleDeg in listOf(0.0, 180.0)) {
                            val rad = angleDeg * PI / 180.0
                            val dx = (cos(rad) * orbitR).toFloat()
                            val dy = (sin(rad) * orbitR).toFloat()
                            drawCircle(
                                color = if (angleDeg == 0.0) primary else secondary,
                                radius = 3.2.dp.toPx(),
                                center = Offset(center.x + dx, center.y + dy)
                            )
                        }
                    }
                    drawCircle(
                        color = primary.copy(alpha = 0.16f),
                        radius = maxR * 0.66f,
                        center = center
                    )
                }

                is ApkDownloadState.Downloading -> {
                    val strokeW = 5.dp.toPx()
                    val inset = strokeW / 2f + 2.dp.toPx()
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)

                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    if (state.progress != null) {
                        drawArc(
                            brush = Brush.sweepGradient(listOf(primary, secondary, primary), center = center),
                            startAngle = -90f,
                            sweepAngle = (animatedArcProgress * 360f).coerceIn(10f, 360f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    } else {
                        rotate(degrees = spinAngle, pivot = center) {
                            drawArc(
                                brush = Brush.sweepGradient(listOf(Color.Transparent, secondary, primary), center = center),
                                startAngle = 0f,
                                sweepAngle = 220f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                        }
                    }
                    drawCircle(
                        color = primary.copy(alpha = 0.14f),
                        radius = maxR * 0.62f,
                        center = center
                    )
                }

                is ApkDownloadState.NeedsInstallPermission -> {
                    val wave1 = pulseScale.coerceIn(0.85f, 1.15f)
                    drawCircle(
                        color = secondary.copy(alpha = 0.16f),
                        radius = maxR * 0.88f * wave1,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawCircle(
                        color = primary.copy(alpha = 0.18f),
                        radius = maxR * 0.64f,
                        center = center
                    )
                }

                is ApkDownloadState.ReadyToInstall -> {
                    val p = burstProgress.value.coerceIn(0f, 1f)
                    if (p < 1f) {
                        drawCircle(
                            color = primary.copy(alpha = (1f - p) * 0.55f),
                            radius = maxR * (0.45f + p * 0.55f),
                            center = center,
                            style = Stroke(width = (1f - p) * 6.dp.toPx() + 1.dp.toPx())
                        )
                    }
                    drawCircle(
                        color = primary.copy(alpha = 0.18f),
                        radius = maxR * 0.68f,
                        center = center
                    )
                }

                is ApkDownloadState.Error -> {
                    drawCircle(
                        color = errorColor.copy(alpha = 0.16f),
                        radius = maxR * 0.66f,
                        center = center
                    )
                }
            }
        }

        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(tween(230, easing = DeloMotion.SilkEase)) + scaleIn(DeloMotion.liquidSpring(), initialScale = 0.72f)) togetherWith
                    (fadeOut(tween(160, easing = DeloMotion.AppleEase)) + scaleOut(tween(160, easing = DeloMotion.AppleEase), targetScale = 0.78f))
            },
            label = "update_hero_icon"
        ) { target ->
            when (target) {
                ApkDownloadState.Idle -> Icon(
                    imageVector = Icons.Filled.RocketLaunch,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier
                        .size(30.dp)
                        .graphicsLayer { translationY = floatOffset.dp.toPx() }
                )
                is ApkDownloadState.Downloading -> Icon(
                    imageVector = Icons.Filled.ArrowDownward,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier
                        .size(28.dp)
                        .graphicsLayer { translationY = floatOffset.dp.toPx() * 0.8f }
                )
                is ApkDownloadState.NeedsInstallPermission -> Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = secondary,
                    modifier = Modifier.size(30.dp)
                )
                is ApkDownloadState.ReadyToInstall -> Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(34.dp)
                )
                is ApkDownloadState.Error -> Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = errorColor,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}

@Composable
private fun ShimmerUpdateProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest

    val animatedProgress by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 200f),
        label = "bar_progress"
    )
    val infinite = rememberInfiniteTransition(label = "bar_shimmer")
    val shimmerOffset by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bar_shimmer_x"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
            .background(track)
    ) {
        if (progress != null) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedProgress.coerceAtLeast(0.03f))
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(primary, secondary)))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val startX = size.width * shimmerOffset
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.45f),
                                Color.Transparent
                            ),
                            startX = startX - size.width * 0.25f,
                            endX = startX + size.width * 0.25f
                        )
                    )
                }
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val segW = size.width * 0.36f
                val left = (size.width + segW) * shimmerOffset.coerceIn(-0.35f, 1.35f) - segW
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(primary.copy(alpha = 0.3f), primary, secondary, secondary.copy(alpha = 0.3f)),
                        startX = left,
                        endX = left + segW
                    ),
                    topLeft = Offset(left, 0f),
                    size = Size(segW, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f)
                )
            }
        }
    }
}
