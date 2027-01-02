package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.ui.theme.LocalDeloMotionProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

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
            val motion = LocalDeloMotionProfile.current
            AnimatedContent(
                targetState = titleText,
                transitionSpec = { DeloMotion.fadeThroughSpec(motion) },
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

                val bodyMotion = LocalDeloMotionProfile.current
                AnimatedContent(
                    targetState = currentState,
                    contentKey = { it::class },
                    transitionSpec = { DeloMotion.viewToggleSpec(bodyMotion) },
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
                                val progress = state.progress
                                val pctText = if (progress != null) {
                                    "${(progress * 100f).toInt().coerceIn(0, 100)}%"
                                } else {
                                    "Pending…"
                                }
                                val sizeText = if (progress != null && state.totalBytes > 0L) {
                                    "${AppUpdateInstaller.formatBytes(state.downloadedBytes)} of ${AppUpdateInstaller.formatBytes(state.totalBytes)}"
                                } else {
                                    "${AppUpdateInstaller.formatBytes(state.downloadedBytes)} downloaded"
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = pctText,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = sizeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                DeloShimmerBar(
                                    progress = progress,
                                    height = 8.dp,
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
    PlayStoreProgressRing(
        progress = (state as? ApkDownloadState.Downloading)?.progress,
        isActive = state is ApkDownloadState.Downloading,
        isComplete = state is ApkDownloadState.ReadyToInstall,
        isWarning = state is ApkDownloadState.NeedsInstallPermission,
        isError = state is ApkDownloadState.Error,
        size = 92.dp,
        strokeWidth = 4.5.dp
    ) {
        DeloCraftBlueprintLogo(
            modifier = Modifier.fillMaxSize(),
            contentDescription = "DeloCraft update icon"
        )
    }
}
