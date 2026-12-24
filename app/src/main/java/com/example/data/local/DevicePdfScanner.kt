package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import com.example.engine.PdfRenderCache
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import kotlin.math.abs

data class CachedPdfMeta(
    val fileSizeBytes: Long,
    val modifiedAt: Long,
    val pageCount: Int,
    val isPasswordProtected: Boolean,
    val isCorrupted: Boolean = false
)

data class PdfInspectionResult(
    val pageCount: Int,
    val isPasswordProtected: Boolean,
    val isCorrupted: Boolean
)

data class ScannedPdfInfo(
    val filePath: String,
    val contentUri: String?,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val createdAt: Long,
    val modifiedAt: Long,
    val isCreatedByApp: Boolean,
    val isPasswordProtected: Boolean,
    val isCorrupted: Boolean = false,
    val thumbnailKey: String = ""
)

class DevicePdfScanner(
    private val context: Context,
    private val storageHelper: StorageHelper
) {

    companion object {
        private const val TAG = "DevicePdfScanner"
        private const val MAX_PDFBOX_FALLBACK_BYTES = 25L * 1024L * 1024L
    }

    fun scanDevicePdfs(
        knownMetadata: Map<String, CachedPdfMeta> = emptyMap(),
        checkCanceled: () -> Unit = {}
    ): List<ScannedPdfInfo> {
        val discovered = linkedMapOf<String, ScannedPdfInfo>()

        // 1. Scan MediaStore PDF files (zero-permission for DeloCraft/accessible media)
        scanMediaStore(discovered, knownMetadata, checkCanceled)

        // 2. Scan public Documents/DeloCraft if directly readable
        checkCanceled()
        val publicDeloDir = storageHelper.getPublicDocumentsDeloCraftDir()
        if (publicDeloDir.exists() && publicDeloDir.isDirectory) {
            scanDirectory(publicDeloDir, isCreatedByApp = true, discovered, knownMetadata, checkCanceled)
        }

        // 3. Scan internal DeloCraft directory
        checkCanceled()
        val internalDir = storageHelper.internalCreatedDir
        if (internalDir.exists() && internalDir.isDirectory) {
            scanDirectory(internalDir, isCreatedByApp = true, discovered, knownMetadata, checkCanceled)
        }

        // 4. Full recursive external storage scan when All Files Access / storage permission is granted
        checkCanceled()
        if (StoragePermissionHelper.hasFileManagerPermission(context)) {
            @Suppress("DEPRECATION")
            val externalRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            if (externalRoot != null && externalRoot.exists() && externalRoot.canRead()) {
                scanDirectoryRecursive(externalRoot, discovered, knownMetadata, checkCanceled)
            }
        }

        return discovered.values.toList()
    }

    fun scanDirectoryRecursive(
        root: File,
        out: MutableMap<String, ScannedPdfInfo>,
        knownMetadata: Map<String, CachedPdfMeta> = emptyMap(),
        checkCanceled: () -> Unit = {}
    ) {
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.addLast(root to 0)
        val delocraftPathSegment = "/DeloCraft/"

        while (stack.isNotEmpty()) {
            checkCanceled()
            val (dir, depth) = stack.removeLast()
            if (depth > 8) continue
            val children = dir.listFiles() ?: continue
            for (child in children) {
                checkCanceled()
                val name = child.name
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    val lowerPath = child.absolutePath.lowercase()
                    if (lowerPath.endsWith("/android/data") ||
                        lowerPath.endsWith("/android/obb") ||
                        lowerPath.endsWith("/android/media")
                    ) {
                        continue
                    }
                    stack.addLast(child to (depth + 1))
                } else if (child.isFile && child.extension.equals("pdf", ignoreCase = true) && child.length() > 0) {
                    val absPath = child.absolutePath
                    if (out.containsKey(absPath)) continue
                    val isDelo = absPath.contains(delocraftPathSegment, ignoreCase = true)
                    val uri = storageHelper.getShareableUri(child)?.toString()
                    val size = child.length()
                    val mod = child.lastModified()
                    val result = resolveMetaOrInspect(absPath, size, mod, null, absPath, knownMetadata)
                    val keyPath = uri ?: absPath
                    out[absPath] = ScannedPdfInfo(
                        filePath = absPath,
                        contentUri = uri,
                        displayName = child.name,
                        fileSizeBytes = size,
                        pageCount = result.pageCount,
                        createdAt = mod,
                        modifiedAt = mod,
                        isCreatedByApp = isDelo,
                        isPasswordProtected = result.isPasswordProtected,
                        isCorrupted = result.isCorrupted,
                        thumbnailKey = PdfRenderCache.computeBaseThumbnailKey(keyPath, mod, size)
                    )
                }
            }
        }
    }

    private fun scanMediaStore(
        out: MutableMap<String, ScannedPdfInfo>,
        knownMetadata: Map<String, CachedPdfMeta>,
        checkCanceled: () -> Unit
    ) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

        val projection = buildList {
            add(MediaStore.Files.FileColumns._ID)
            add(MediaStore.Files.FileColumns.DISPLAY_NAME)
            add(MediaStore.Files.FileColumns.SIZE)
            add(MediaStore.Files.FileColumns.DATE_ADDED)
            add(MediaStore.Files.FileColumns.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            }
            @Suppress("DEPRECATION")
            add(MediaStore.MediaColumns.DATA)
        }.toTypedArray()

        val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} = ?"
        val args = arrayOf("application/pdf")

        try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                args,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val addedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
                val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)

                while (cursor.moveToNext()) {
                    checkCanceled()
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(collection, id)
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else -1L
                    if (size == 0L) continue
                    val addedSec = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
                    val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val relPath = if (relCol >= 0) cursor.getString(relCol).orEmpty() else ""
                    val dataPath = if (dataCol >= 0) cursor.getString(dataCol) else null

                    val canonicalPath = if (!dataPath.isNullOrBlank() && File(dataPath).exists()) {
                        dataPath
                    } else {
                        contentUri.toString()
                    }
                    val isDelo = relPath.contains("DeloCraft", ignoreCase = true) ||
                        canonicalPath.contains("/DeloCraft/", ignoreCase = true)

                    val existingMeta = knownMetadata[canonicalPath]
                        ?: knownMetadata[contentUri.toString()]
                    val modMs = when {
                        modSec > 0 -> modSec * 1000L
                        addedSec > 0 -> addedSec * 1000L
                        existingMeta != null -> existingMeta.modifiedAt
                        else -> 0L
                    }
                    val safeSize = size.coerceAtLeast(0L)
                    val result = resolveMetaOrInspect(
                        canonicalPath, safeSize, modMs, contentUri, dataPath, knownMetadata
                    )
                    val name = (displayName ?: dataPath?.substringAfterLast('/') ?: "Document.pdf")
                    out[canonicalPath] = ScannedPdfInfo(
                        filePath = canonicalPath,
                        contentUri = contentUri.toString(),
                        displayName = name,
                        fileSizeBytes = safeSize,
                        pageCount = result.pageCount,
                        createdAt = if (addedSec > 0) addedSec * 1000L else modMs,
                        modifiedAt = modMs,
                        isCreatedByApp = isDelo,
                        isPasswordProtected = result.isPasswordProtected,
                        isCorrupted = result.isCorrupted,
                        thumbnailKey = PdfRenderCache.computeBaseThumbnailKey(contentUri.toString(), modMs, safeSize)
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (se: SecurityException) {
            Log.w(TAG, "MediaStore scan permission denied", se)
        } catch (iae: IllegalArgumentException) {
            Log.w(TAG, "MediaStore scan failed", iae)
        }
    }

    private fun scanDirectory(
        dir: File,
        isCreatedByApp: Boolean,
        out: MutableMap<String, ScannedPdfInfo>,
        knownMetadata: Map<String, CachedPdfMeta>,
        checkCanceled: () -> Unit
    ) {
        dir.listFiles()?.forEach { file ->
            checkCanceled()
            if (file.isFile && file.extension.equals("pdf", ignoreCase = true) && file.length() > 0) {
                val uri = storageHelper.getShareableUri(file)?.toString()
                val size = file.length()
                val mod = file.lastModified()
                val result = resolveMetaOrInspect(
                    file.absolutePath, size, mod, null, file.absolutePath, knownMetadata
                )
                val keyPath = uri ?: file.absolutePath
                out[file.absolutePath] = ScannedPdfInfo(
                    filePath = file.absolutePath,
                    contentUri = uri,
                    displayName = file.name,
                    fileSizeBytes = size,
                    pageCount = result.pageCount,
                    createdAt = mod,
                    modifiedAt = mod,
                    isCreatedByApp = isCreatedByApp,
                    isPasswordProtected = result.isPasswordProtected,
                    isCorrupted = result.isCorrupted,
                    thumbnailKey = PdfRenderCache.computeBaseThumbnailKey(keyPath, mod, size)
                )
            }
        }
    }

    private fun resolveMetaOrInspect(
        canonicalPath: String,
        size: Long,
        modifiedAt: Long,
        uri: Uri?,
        filePath: String?,
        knownMetadata: Map<String, CachedPdfMeta>
    ): PdfInspectionResult {
        val cached = knownMetadata[canonicalPath]
            ?: uri?.toString()?.let { knownMetadata[it] }
            ?: filePath?.let { knownMetadata[it] }
        if (cached != null &&
            cached.fileSizeBytes == size &&
            abs(cached.modifiedAt - modifiedAt) < 2000L &&
            (cached.pageCount > 0 || cached.isPasswordProtected || cached.isCorrupted)
        ) {
            return PdfInspectionResult(
                pageCount = cached.pageCount,
                isPasswordProtected = cached.isPasswordProtected,
                isCorrupted = cached.isCorrupted
            )
        }
        return inspectPdfDetailed(uri, filePath, size)
    }

    fun inspectUri(uri: Uri): ScannedPdfInfo? {
        var displayName = "Imported.pdf"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        val result = inspectPdfDetailed(uri, null, size)
        if (result.pageCount <= 0 && !result.isPasswordProtected) {
            if (!hasValidPdfHeader(uri, null)) return null
        }
        val now = System.currentTimeMillis()
        val uriStr = uri.toString()
        return ScannedPdfInfo(
            filePath = uriStr,
            contentUri = uriStr,
            displayName = displayName,
            fileSizeBytes = size.coerceAtLeast(0L),
            pageCount = result.pageCount,
            createdAt = now,
            modifiedAt = now,
            isCreatedByApp = false,
            isPasswordProtected = result.isPasswordProtected,
            isCorrupted = result.isCorrupted,
            thumbnailKey = PdfRenderCache.computeBaseThumbnailKey(uriStr, now, size.coerceAtLeast(0L))
        )
    }

    fun inspectPdf(uri: Uri?, filePath: String?): Pair<Int, Boolean> {
        val result = inspectPdfDetailed(uri, filePath, -1L)
        return result.pageCount.coerceAtLeast(0) to result.isPasswordProtected
    }

    fun inspectPdfDetailed(uri: Uri?, filePath: String?, knownSizeBytes: Long = -1L): PdfInspectionResult {
        if (knownSizeBytes == 0L) {
            return PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
        }
        // First try Android PdfRenderer for O(1) page count and instant lock detection
        var pfd: ParcelFileDescriptor? = null
        try {
            pfd = when {
                !filePath.isNullOrBlank() && !filePath.startsWith("content://") && File(filePath).canRead() ->
                    ParcelFileDescriptor.open(File(filePath), ParcelFileDescriptor.MODE_READ_ONLY)
                uri != null -> context.contentResolver.openFileDescriptor(uri, "r")
                else -> null
            }
            if (pfd != null) {
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    return if (count > 0) {
                        PdfInspectionResult(pageCount = count, isPasswordProtected = false, isCorrupted = false)
                    } else {
                        PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
                    }
                }
            } else {
                return PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: SecurityException) {
            // Password-protected PDFs throw SecurityException from PdfRenderer; store -1 & never retry
            return PdfInspectionResult(pageCount = -1, isPasswordProtected = true, isCorrupted = false)
        } catch (_: FileNotFoundException) {
            return PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
        } catch (_: OutOfMemoryError) {
            return PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
        } catch (_: IOException) {
            // Check header before paying for PDFBox stream fallback
        } catch (_: IllegalArgumentException) {
            // Check header before paying for PDFBox stream fallback
        } catch (_: LinkageError) {
            // Native PdfRenderer bridge unavailable (e.g., Robolectric JVM or stripped ROM); fall back to PDFBox
        } finally {
            runCatching { pfd?.close() }
        }

        // Fast 5-byte magic header check so renamed non-PDFs fail in O(1) without touching PDFBox
        if (!hasValidPdfHeader(uri, filePath)) {
            return PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
        }
        // Avoid pulling huge broken files through PDFBox on background indexing
        if (knownSizeBytes > MAX_PDFBOX_FALLBACK_BYTES) {
            return PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
        }

        val stream: InputStream? = runCatching {
            when {
                !filePath.isNullOrBlank() && !filePath.startsWith("content://") && File(filePath).canRead() ->
                    File(filePath).inputStream()
                uri != null -> context.contentResolver.openInputStream(uri)
                else -> null
            }
        }.getOrNull()

        if (stream != null) {
            try {
                stream.use { input ->
                    val tempMem = MemoryUsageSetting.setupTempFileOnly().setTempDir(storageHelper.tempDir)
                    PDDocument.load(input, tempMem).use { doc ->
                        return if (doc.isEncrypted) {
                            PdfInspectionResult(pageCount = -1, isPasswordProtected = true, isCorrupted = false)
                        } else {
                            PdfInspectionResult(
                                pageCount = doc.numberOfPages,
                                isPasswordProtected = false,
                                isCorrupted = doc.numberOfPages <= 0
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                if (msg.contains("decrypt", ignoreCase = true) ||
                    msg.contains("password", ignoreCase = true)
                ) {
                    return PdfInspectionResult(pageCount = -1, isPasswordProtected = true, isCorrupted = false)
                }
                Log.w(TAG, "PDFBox fallback failed for ${filePath ?: uri}", e)
            } catch (_: OutOfMemoryError) {
                return PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
            }
        }
        return PdfInspectionResult(pageCount = 0, isPasswordProtected = false, isCorrupted = true)
    }

    private fun hasValidPdfHeader(uri: Uri?, filePath: String?): Boolean {
        return try {
            val stream: InputStream? = when {
                !filePath.isNullOrBlank() && !filePath.startsWith("content://") && File(filePath).canRead() ->
                    File(filePath).inputStream()
                uri != null -> context.contentResolver.openInputStream(uri)
                else -> null
            }
            stream?.use { input ->
                val buf = ByteArray(5)
                var total = 0
                while (total < 5) {
                    val read = input.read(buf, total, 5 - total)
                    if (read <= 0) break
                    total += read
                }
                total == 5 && String(buf, Charsets.US_ASCII) == "%PDF-"
            } ?: false
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun exists(filePath: String, contentUri: String?): Boolean {
        if (!filePath.startsWith("content://")) {
            val file = File(filePath)
            if (file.exists()) return true
        }
        val uri = contentUri?.let { Uri.parse(it) }
            ?: if (filePath.startsWith("content://")) Uri.parse(filePath) else null
        if (uri != null) {
            return try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            } catch (_: FileNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalArgumentException) {
                false
            }
        }
        return false
    }
}
