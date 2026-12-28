package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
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
import com.example.domain.model.GlassSurfaceStyle
import com.example.domain.model.PdfDocument
import com.example.engine.PdfRenderCache
import com.example.ui.theme.LocalDeloCardCornerDp
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalDeloGlassStyle
import com.example.ui.theme.LocalDeloPalette
import java.text.DateFormat
import java.util.Date

private val LockedBadgeRed = Color(0xFFDC2626)
private val PdfCornerTagBg = Color(0xC7151923)
private val ThumbShape = RoundedCornerShape(10.dp)
private val PdfCornerTagShape = RoundedCornerShape(6.dp)
private val DefaultRowShape = RoundedCornerShape(16.dp)
private val BadgeShape = RoundedCornerShape(6.dp)
private val StarAmberDark = Color(0xFFF59E0B)
private val StarAmberLight = Color(0xFFD97706)
private val LockedBadgeFgDark = Color(0xFFFCA5A5)

@Composable
fun PdfThumbnailBox(
    doc: PdfDocument,
    renderCache: PdfRenderCache,
    modifier: Modifier = Modifier,
    pageIndex: Int = 0,
    showPdfCornerTag: Boolean = true,
    thumbWidthPx: Int = PdfRenderCache.LIST_THUMB_WIDTH_PX,
    thumbHeightPx: Int = PdfRenderCache.LIST_THUMB_HEIGHT_PX,
    isScrollInProgress: () -> Boolean = { false },
    waitForScrollSettle: (suspend () -> Unit)? = null
) {
    val cacheKeyPath = doc.contentUri ?: doc.filePath
    val skipRender = doc.isPasswordProtected || doc.isCorrupted
    val cacheKey = doc.thumbnailKey.ifEmpty {
        "$cacheKeyPath|${doc.modifiedAt}|${doc.fileSizeBytes}"
    }

    // Frame-1 synchronous L1 memory lookup (zero disk reads, zero SHA-256, zero placeholder flash)
    val initialThumb = remember(cacheKey, pageIndex, thumbWidthPx, thumbHeightPx, skipRender) {
        if (!skipRender) {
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
    var bitmap by remember(cacheKey, pageIndex, thumbWidthPx, thumbHeightPx, skipRender) {
        mutableStateOf(initialThumb)
    }
    var loaded by remember(cacheKey, pageIndex, thumbWidthPx, thumbHeightPx, skipRender) {
        mutableStateOf(skipRender || initialThumb != null)
    }
    // Only animate fresh PdfRenderer renders; L1 memory and L2 disk hits appear immediately at alpha 1f.
    var animateReveal by remember(cacheKey, pageIndex, thumbWidthPx, thumbHeightPx, skipRender) {
        mutableStateOf(false)
    }

    LaunchedEffect(cacheKey, pageIndex, thumbWidthPx, thumbHeightPx, skipRender) {
        if (loaded) return@LaunchedEffect

        // 1. Fast L2 disk cache check on its own isolated lane (never stalled behind PdfRenderer).
        val diskHit = renderCache.loadDiskThumbnail(
            pathOrUri = cacheKeyPath,
            pageIndex = pageIndex,
            targetWidthPx = thumbWidthPx,
            lastModified = doc.modifiedAt,
            fileSizeBytes = doc.fileSizeBytes,
            targetHeightPx = thumbHeightPx
        )
        if (diskHit != null) {
            bitmap = diskHit
            animateReveal = false
            loaded = true
            return@LaunchedEffect
        }

        // 2. Defer expensive uncached native PdfRenderer work until active fling scroll settles.
        if (waitForScrollSettle != null) {
            waitForScrollSettle()
        } else {
            while (isScrollInProgress()) {
                snapshotFlow { isScrollInProgress() }.first { !it }
                delay(90L)
            }
        }

        val rendered = renderCache.renderThumbnail(
            pathOrUri = cacheKeyPath,
            pageIndex = pageIndex,
            targetWidthPx = thumbWidthPx,
            lastModified = doc.modifiedAt,
            fileSizeBytes = doc.fileSizeBytes,
            targetHeightPx = thumbHeightPx
        )
        animateReveal = rendered != null
        bitmap = rendered
        loaded = true
    }

    val imageBitmap = remember(bitmap) {
        bitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val alphaAnim = remember(cacheKey, animateReveal) {
        if (animateReveal) Animatable(0f) else null
    }
    LaunchedEffect(alphaAnim) {
        alphaAnim?.animateTo(1f, animationSpec = tween(durationMillis = 140))
    }

    val isDark = LocalDeloDarkTheme.current
    val thumbBorderColor = if (isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)

    Box(
        modifier = modifier
            .clip(ThumbShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(0.5.dp, thumbBorderColor, ThumbShape),
        contentAlignment = Alignment.Center
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Preview of ${doc.displayName}",
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (alphaAnim != null) {
                            Modifier.graphicsLayer { alpha = alphaAnim.value }
                        } else {
                            Modifier
                        }
                    ),
                contentScale = ContentScale.Crop
            )
        } else if (!loaded) {
            // Static lightweight placeholder — zero infinite animations per row
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f))
            )
        } else {
            Icon(
                imageVector = if (doc.isPasswordProtected) Icons.Filled.Lock else Icons.Filled.PictureAsPdf,
                contentDescription = when {
                    doc.isPasswordProtected -> "Password protected PDF"
                    doc.isCorrupted -> "Unreadable PDF"
                    else -> "PDF"
                },
                tint = when {
                    doc.isPasswordProtected -> if (isDark) LockedBadgeFgDark else LockedBadgeRed
                    doc.isCorrupted -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(26.dp)
            )
        }

        if (doc.isPasswordProtected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(20.dp)
                    .background(LockedBadgeRed, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Password protected",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
            }
        } else if (showPdfCornerTag) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .background(PdfCornerTagBg, PdfCornerTagShape)
                    .border(0.5.dp, Color.White.copy(alpha = 0.20f), PdfCornerTagShape)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "PDF",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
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
            if (lowerQuery.isEmpty()) {
                append(text)
                return@buildAnnotatedString
            }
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

/**
 * High-speed flat row surface for 60/120 FPS LazyColumn/LazyVerticalGrid scrolling.
 * Avoids per-row Modifier.shadow(), hover/focus state subscriptions, and scale Animatables.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PdfRowContainer(
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(LocalDeloCardCornerDp.current),
    content: @Composable () -> Unit
) {
    val isDark = LocalDeloDarkTheme.current
    val palette = LocalDeloPalette.current
    val glassStyle = LocalDeloGlassStyle.current
    val isCrystal = glassStyle == GlassSurfaceStyle.CRYSTAL
    val isMatte = glassStyle == GlassSurfaceStyle.MATTE
    val fill = when {
        selected && isDark -> palette.darkCardSelected
        selected -> palette.lightCardSelected
        isDark -> palette.darkCardFill.copy(alpha = if (isMatte) 1f else if (isCrystal) 0.86f else 0.94f)
        else -> palette.lightCardFill
    }
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.80f)
        isCrystal -> MaterialTheme.colorScheme.tertiary.copy(alpha = if (isDark) 0.36f else 0.32f)
        isDark -> palette.darkCardBorder
        else -> palette.lightCardBorder
    }
    val glintTint = if (isDark) {
        Color.White.copy(alpha = if (isCrystal) 0.18f else 0.10f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = if (isCrystal) 0.14f else 0.08f)
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(fill, shape)
            .then(
                if (isMatte) Modifier else Modifier.drawWithCache {
                    val glintBrush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, glintTint, Color.Transparent)
                    )
                    onDrawBehind {
                        drawLine(
                            brush = glintBrush,
                            start = Offset(size.width * 0.08f, 0.5f),
                            end = Offset(size.width * 0.92f, 0.5f),
                            strokeWidth = if (isCrystal) 1.4f else 1f
                        )
                    }
                }
            )
            .border(width = if (selected) 1.dp else if (isCrystal) 0.75.dp else 0.5.dp, color = borderColor, shape = shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        content()
    }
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
    isScrollInProgress: () -> Boolean = { false },
    waitForScrollSettle: (suspend () -> Unit)? = null
) {
    val isDark = LocalDeloDarkTheme.current
    PdfRowContainer(
        selected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .fillMaxWidth()
            .height(94.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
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
                    isScrollInProgress = isScrollInProgress,
                    waitForScrollSettle = waitForScrollSettle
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

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        HighlightedFilename(text = doc.displayName, query = searchQuery)
                    }
                    if (doc.isFavorite) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Favorite",
                            tint = if (isDark) StarAmberDark else StarAmberLight,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val badgeLabel = pageBadgeText ?: when {
                        doc.isPasswordProtected -> "Lock"
                        doc.isCorrupted -> "—"
                        doc.pageCount > 0 -> "${doc.pageCount}"
                        else -> "Lock"
                    }
                    val badgeBg = if (doc.isPasswordProtected) {
                        LockedBadgeRed.copy(alpha = if (isDark) 0.22f else 0.12f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                    }
                    val badgeFg = if (doc.isPasswordProtected) {
                        if (isDark) LockedBadgeFgDark else LockedBadgeRed
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Box(
                        modifier = Modifier
                            .background(badgeBg, BadgeShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeFg,
                            maxLines = 1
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
