package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.StorageHelper
import com.example.domain.model.PdfDocument
import com.example.engine.PdfRenderCache
import com.example.ui.theme.LocalDeloDarkTheme
import java.text.DateFormat
import java.util.Date

@Composable
fun PdfThumbnailBox(
    doc: PdfDocument,
    renderCache: PdfRenderCache,
    modifier: Modifier = Modifier,
    pageIndex: Int = 0,
    showPdfCornerTag: Boolean = true,
    thumbWidthPx: Int = PdfRenderCache.LIST_THUMB_WIDTH_PX,
    thumbHeightPx: Int = PdfRenderCache.LIST_THUMB_HEIGHT_PX,
    isScrollInProgress: () -> Boolean = { false }
) {
    val cacheKeyPath = doc.contentUri ?: doc.filePath
    val initialThumb = remember(cacheKeyPath, doc.modifiedAt, doc.fileSizeBytes, pageIndex, thumbWidthPx, thumbHeightPx) {
        if (!doc.isPasswordProtected) {
            renderCache.getCachedThumbnail(
                pathOrUri = cacheKeyPath,
                pageIndex = pageIndex,
                targetWidthPx = thumbWidthPx,
                lastModified = doc.modifiedAt,
                fileSizeBytes = doc.fileSizeBytes,
                targetHeightPx = thumbHeightPx
            )
        } else null
    }
    var bitmap by remember(cacheKeyPath, doc.modifiedAt, doc.fileSizeBytes, pageIndex, thumbWidthPx, thumbHeightPx) {
        mutableStateOf(initialThumb)
    }
    var loaded by remember(cacheKeyPath, doc.modifiedAt, doc.fileSizeBytes, pageIndex, thumbWidthPx, thumbHeightPx) {
        mutableStateOf(doc.isPasswordProtected || initialThumb != null)
    }
    // L1 memory hits render instantly at alpha 1f with zero flicker or crossfade.
    // Only async loads (L2 disk decode or fresh PdfRenderer render) do a short fade-in.
    val imageAlpha = remember(cacheKeyPath, doc.modifiedAt, doc.fileSizeBytes, pageIndex, thumbWidthPx, thumbHeightPx) {
        Animatable(if (initialThumb != null) 1f else 0f)
    }

    LaunchedEffect(cacheKeyPath, doc.modifiedAt, doc.fileSizeBytes, pageIndex, thumbWidthPx, thumbHeightPx) {
        if (loaded) return@LaunchedEffect
        // Defer uncached disk/PDF work until active fling scroll settles.
        while (isScrollInProgress()) {
            snapshotFlow { isScrollInProgress() }.first { !it }
            delay(70L)
        }
        val result = renderCache.renderThumbnail(
            pathOrUri = cacheKeyPath,
            pageIndex = pageIndex,
            targetWidthPx = thumbWidthPx,
            lastModified = doc.modifiedAt,
            fileSizeBytes = doc.fileSizeBytes,
            targetHeightPx = thumbHeightPx
        )
        bitmap = result
        loaded = true
        if (result != null) {
            imageAlpha.animateTo(1f, animationSpec = tween(durationMillis = 150))
        }
    }

    val isDark = LocalDeloDarkTheme.current
    val thumbBorderColor = if (isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, thumbBorderColor, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Preview of ${doc.displayName}",
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = imageAlpha.value },
                contentScale = ContentScale.Crop
            )
        } else if (!loaded) {
            // Static lightweight placeholder avoids spawning per-card infinite animations during fast fling
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            )
        } else {
            Icon(
                imageVector = if (doc.isPasswordProtected) Icons.Filled.Lock else Icons.Filled.PictureAsPdf,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }

        if (doc.isPasswordProtected) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Password protected",
                    tint = Color.White,
                    modifier = Modifier
                        .padding(4.dp)
                        .size(12.dp)
                )
            }
        } else if (showPdfCornerTag) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF151923).copy(alpha = 0.78f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            ) {
                Text(
                    text = "PDF",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
fun HighlightedFilename(
    text: String,
    query: String,
    maxLines: Int = 1
) {
    if (query.isBlank()) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
        return
    }
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.primary
    val annotated = remember(text, query, highlightBg, highlightFg) {
        buildAnnotatedString {
            var startIndex = 0
            val lowerText = text.lowercase()
            val lowerQuery = query.lowercase().trim()
            while (true) {
                val found = lowerText.indexOf(lowerQuery, startIndex)
                if (found < 0) {
                    append(text.substring(startIndex))
                    break
                }
                if (found > startIndex) {
                    append(text.substring(startIndex, found))
                }
                withStyle(
                    SpanStyle(
                        background = highlightBg,
                        color = highlightFg,
                        fontWeight = FontWeight.Bold
                    )
                ) {
                    append(text.substring(found, found + lowerQuery.length))
                }
                startIndex = found + lowerQuery.length
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

private val SharedCompactDateFmt = object : ThreadLocal<java.text.SimpleDateFormat>() {
    override fun initialValue(): java.text.SimpleDateFormat =
        java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.US)
}

@Composable
fun PdfListItemCard(
    doc: PdfDocument,
    searchQuery: String,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    renderCache: PdfRenderCache,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    onShareClick: () -> Unit = {},
    metaText: String? = null,
    pageBadgeText: String? = null,
    isScrollInProgress: () -> Boolean = { false }
) {
    LiquidGlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        accentBorderColor = if (isSelected) MaterialTheme.colorScheme.secondary else null,
        selected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(width = 58.dp, height = 74.dp)) {
                PdfThumbnailBox(
                    doc = doc,
                    renderCache = renderCache,
                    modifier = Modifier.fillMaxSize(),
                    thumbWidthPx = PdfRenderCache.LIST_THUMB_WIDTH_PX,
                    thumbHeightPx = PdfRenderCache.LIST_THUMB_HEIGHT_PX,
                    isScrollInProgress = isScrollInProgress
                )
                if (isSelectionMode) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = if (isSelected) "Selected" else "Not selected",
                        tint = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(2.dp)
                            .size(20.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        HighlightedFilename(text = doc.displayName, query = searchQuery)
                    }
                    if (doc.isFavorite) {
                        val isDark = LocalDeloDarkTheme.current
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Favorite",
                            tint = if (isDark) Color(0xFFF59E0B) else Color(0xFFD97706),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = pageBadgeText ?: if (doc.pageCount > 0) "${doc.pageCount}" else "Lock",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    val metaStr = metaText ?: remember(doc.modifiedAt, doc.fileSizeBytes) {
                        val dateStr = SharedCompactDateFmt.get()?.format(Date(doc.modifiedAt)).orEmpty()
                        val sizeStr = StorageHelper.formatFileSize(doc.fileSizeBytes)
                        "$dateStr   $sizeStr"
                    }
                    Text(
                        text = metaStr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!isSelectionMode) {
                IconButton(onClick = onShareClick) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share ${doc.displayName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onMoreClick) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "More actions for ${doc.displayName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onLongClick,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (isSelected) "Picked" else "Pick")
                }
            }
        }
    }
}

@Composable
fun EmptyDocumentsState(
    title: String,
    subtitle: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_documents_1797911090702),
            contentDescription = "Empty documents illustration",
            modifier = Modifier
                .size(width = 210.dp, height = 160.dp)
                .clip(MaterialTheme.shapes.large),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onPrimaryAction,
                modifier = Modifier.testTag("empty_primary_cta")
            ) {
                Text(primaryActionLabel)
            }
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                OutlinedButton(onClick = onSecondaryAction) {
                    Text(secondaryActionLabel)
                }
            }
        }
    }
}

@Composable
fun PasswordPromptDialog(
    title: String,
    subtitle: String,
    confirmLabel: String = "Unlock",
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    isError = !errorMessage.isNullOrBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_input")
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = password.isNotEmpty(),
                modifier = Modifier.testTag("password_confirm_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RenamePdfDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName.removeSuffix(".pdf")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename PDF", style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("File name") },
                suffix = { Text(".pdf") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ConfirmDeleteDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Delete PDF?" else "Delete $count PDFs?") },
        text = {
            Text("This removes the selected file(s) from your device storage. This cannot be undone.")
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun FileDetailsDialog(
    doc: PdfDocument,
    onDismiss: () -> Unit
) {
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("File Details", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow("Name", doc.displayName)
                DetailRow("Local Path", doc.filePath)
                DetailRow("Size", StorageHelper.formatFileSize(doc.fileSizeBytes))
                DetailRow("Pages", if (doc.pageCount > 0) "${doc.pageCount}" else "Encrypted")
                DetailRow("Created", fmt.format(Date(doc.createdAt)))
                DetailRow("Modified", fmt.format(Date(doc.modifiedAt)))
                DetailRow("Security", if (doc.isPasswordProtected) "AES Password Protected" else "Unlocked")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
