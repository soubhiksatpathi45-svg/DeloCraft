package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.PdfDocument
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.PdfThumbnailBox
import com.example.ui.components.RenamePdfDialog
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.DeloSuccess
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalDeloPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversionSuccessScreen(
    documentId: Long,
    container: AppContainer,
    onOpenPdf: (Long) -> Unit,
    onDoneHome: () -> Unit,
    onOpenAnnotator: (Long, String?) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalDeloDarkTheme.current
    val iconPalette = LocalDeloPalette.current.icons(isDark)
    var doc by remember { mutableStateOf<PdfDocument?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val checkScale = remember { Animatable(0.55f) }
    val contentAlpha = remember { Animatable(0f) }
    val contentLift = remember { Animatable(22f) }

    fun copyPathAndNotify(pathText: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("PDF Location", pathText))
        scope.launch {
            snackbarHostState.showSnackbar("Copied location: $pathText")
        }
    }

    val motion = com.example.ui.theme.LocalDeloMotionProfile.current
    LaunchedEffect(documentId) {
        doc = container.pdfRepository.getById(documentId)
        launch {
            checkScale.animateTo(
                targetValue = 1f,
                animationSpec = motion.heroPopSpring()
            )
        }
        launch {
            delay(40)
            contentAlpha.animateTo(1f, DeloMotion.smoothTween((motion.colorTransitionMs * 0.72f).toInt().coerceIn(170, 360)))
        }
        launch {
            delay(40)
            contentLift.animateTo(0f, motion.liquidSpring())
        }
    }

    LiquidGlassBackdrop {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {},
                    actions = {
                        IconButton(onClick = onDoneHome) {
                            Icon(
                                imageVector = Icons.Filled.Home,
                                contentDescription = "Home",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        ) { innerPadding ->
            val currentDoc = doc
            if (currentDoc == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Button(onClick = onDoneHome) { Text("Back to Home") }
                }
                return@Scaffold
            }

            val savedPathLabel = "Documents/DeloCraft/${currentDoc.displayName}"

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                val adaptive = rememberDeloAdaptiveLayout(maxWidth, maxHeight)
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = adaptive.overscanHorizontalPadding, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Checkmark + headline
                    Surface(
                        color = DeloSuccess.copy(alpha = 0.14f),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(76.dp)
                            .graphicsLayer {
                                scaleX = checkScale.value
                                scaleY = checkScale.value
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Converted to PDF successfully",
                                tint = DeloSuccess,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }

                    Text(
                        text = "Converted to PDF successfully!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.graphicsLayer {
                            alpha = contentAlpha.value
                            translationY = contentLift.value * density * 0.6f
                        }
                    )

                    // Thumbnail + editable filename + copyable file path
                    LiquidGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = contentAlpha.value
                                translationY = contentLift.value * density
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PdfThumbnailBox(
                                doc = currentDoc,
                                renderCache = container.pdfRenderCache,
                                modifier = Modifier.size(width = 68.dp, height = 90.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = currentDoc.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { showRenameDialog = true },
                                        modifier = Modifier.testTag("success_rename_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Rename PDF",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${StorageHelper.formatFileSize(currentDoc.fileSizeBytes)}  •  ${currentDoc.pageCount} page${if (currentDoc.pageCount == 1) "" else "s"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = savedPathLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    textDecoration = TextDecoration.Underline,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { copyPathAndNotify(savedPathLabel) }
                                        .padding(vertical = 2.dp)
                                )
                            }
                        }
                    }

                    // Stacked full-width pill buttons: SHARE (filled) & OPEN (outlined)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = contentAlpha.value
                                translationY = contentLift.value * density * 0.9f
                            },
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { container.shareAndPrintHelper.sharePdf(currentDoc) },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("success_share_pdf")
                        ) {
                            Text(
                                text = "SHARE",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = { onOpenPdf(currentDoc.id) },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("success_open_pdf")
                        ) {
                            Text(
                                text = "OPEN",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // More Features 3x2 Icon Grid
                    LiquidGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = contentAlpha.value
                                translationY = contentLift.value * density
                            }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "More Features",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                SuccessFeatureTile(
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    label = "Open With",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    onClick = { container.shareAndPrintHelper.openWithExternalApp(currentDoc) },
                                    modifier = Modifier.weight(1f)
                                )
                                SuccessFeatureTile(
                                    icon = Icons.Filled.FolderOpen,
                                    label = "Save Location",
                                    tint = MaterialTheme.colorScheme.primary,
                                    onClick = { copyPathAndNotify(savedPathLabel) },
                                    modifier = Modifier.weight(1f)
                                )
                                SuccessFeatureTile(
                                    icon = Icons.AutoMirrored.Filled.Chat,
                                    label = "WhatsApp",
                                    tint = iconPalette.glyphTeal,
                                    onClick = { container.shareAndPrintHelper.shareToWhatsApp(currentDoc) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                SuccessFeatureTile(
                                    icon = Icons.Filled.Brush,
                                    label = "Doodle",
                                    tint = iconPalette.glyphAmber,
                                    onClick = { onOpenAnnotator(currentDoc.id, "PEN") },
                                    modifier = Modifier.weight(1f)
                                )
                                SuccessFeatureTile(
                                    icon = Icons.Filled.TextFields,
                                    label = "Add Text",
                                    tint = iconPalette.glyphPdf,
                                    onClick = { onOpenAnnotator(currentDoc.id, "TEXT") },
                                    modifier = Modifier.weight(1f)
                                )
                                SuccessFeatureTile(
                                    icon = Icons.Filled.Draw,
                                    label = "Signature",
                                    tint = iconPalette.glyphViolet,
                                    onClick = { onOpenAnnotator(currentDoc.id, "SIGNATURE") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    TextButton(
                        onClick = onDoneHome,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("success_done_home")
                    ) {
                        Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Back to Home", fontWeight = FontWeight.SemiBold)
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }

        val currentDoc = doc
        if (showRenameDialog && currentDoc != null) {
            RenamePdfDialog(
                initialName = currentDoc.displayName,
                onDismiss = { showRenameDialog = false },
                onConfirm = { newName ->
                    showRenameDialog = false
                    scope.launch {
                        val renamed = container.pdfRepository.renameDocument(currentDoc, newName)
                        if (renamed != null) {
                            doc = renamed
                            snackbarHostState.showSnackbar("Renamed to ${renamed.displayName}")
                        } else {
                            snackbarHostState.showSnackbar("Could not rename this PDF.")
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun SuccessFeatureTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = tint.copy(alpha = 0.14f),
            shape = CircleShape,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
