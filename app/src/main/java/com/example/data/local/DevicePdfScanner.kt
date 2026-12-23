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
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.InputStream

data class CachedPdfMeta(
    val fileSizeBytes: Long,
    val modifiedAt: Long,
    val pageCount: Int,
    val isPasswordProtected: Boolean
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
    val isPasswordProtected: Boolean
)

class DevicePdfScanner(
    private val context: Context,
    private val storageHelper: StorageHelper
) {

    fun scanDevicePdfs(
        knownMetadata: Map<String, CachedPdfMeta> = emptyMap()
    ): List<ScannedPdfInfo> {
        val discovered = linkedMapOf<String, ScannedPdfInfo>()

        // 1. Scan MediaStore PDF files (zero-permission for DeloCraft/accessible media)
        scanMediaStore(discovered, knownMetadata)

        // 2. Scan public Documents/DeloCraft if directly readable
        val publicDeloDir = storageHelper.getPublicDocumentsDeloCraftDir()
        if (publicDeloDir.exists() && publicDeloDir.isDirectory) {
            scanDirectory(publicDeloDir, isCreatedByApp = true, discovered, knownMetadata)
        }

        // 3. Scan internal DeloCraft directory
        val internalDir = storageHelper.internalCreatedDir
        if (internalDir.exists() && internalDir.isDirectory) {
            scanDirectory(internalDir, isCreatedByApp = true, discovered, knownMetadata)
        }

        // 4. Full recursive external storage scan when All Files Access / storage permission is granted
        if (StoragePermissionHelper.hasFileManagerPermission(context)) {
            @Suppress("DEPRECATION")
            val externalRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            if (externalRoot != null && externalRoot.exists() && externalRoot.canRead()) {
                scanDirectoryRecursive(externalRoot, discovered, knownMetadata)
            }
        }

        return discovered.values.toList()
    }

    fun scanDirectoryRecursive(
        root: File,
        out: MutableMap<String, ScannedPdfInfo>,
        knownMetadata: Map<String, CachedPdfMeta> = emptyMap()
    ) {
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.addLast(root to 0)
        val delocraftPathSegment = "/DeloCraft/"

        while (stack.isNotEmpty()) {
            val (dir, depth) = stack.removeLast()
            if (depth > 8) continue
            val children = dir.listFiles() ?: continue
            for (child in children) {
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
                    val (pages, locked) = resolveMetaOrInspect(absPath, size, mod, null, absPath, knownMetadata)
                    out[absPath] = ScannedPdfInfo(
                        filePath = absPath,
                        contentUri = uri,
                        displayName = child.name,
                        fileSizeBytes = size,
                        pageCount = pages,
                        createdAt = mod,
                        modifiedAt = mod,
                        isCreatedByApp = isDelo,
                        isPasswordProtected = locked
                    )
                }
            }
        }
    }

    private fun scanMediaStore(
        out: MutableMap<String, ScannedPdfInfo>,
        knownMetadata: Map<String, CachedPdfMeta>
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

        runCatching {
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

                    val modMs = if (modSec > 0) modSec * 1000L else System.currentTimeMillis()
                    val (pages, locked) = resolveMetaOrInspect(
                        canonicalPath, size, modMs, contentUri, dataPath, knownMetadata
                    )
                    val name = (displayName ?: dataPath?.substringAfterLast('/') ?: "Document.pdf")
                    out[canonicalPath] = ScannedPdfInfo(
                        filePath = canonicalPath,
                        contentUri = contentUri.toString(),
                        displayName = name,
                        fileSizeBytes = size.coerceAtLeast(0L),
                        pageCount = pages,
                        createdAt = if (addedSec > 0) addedSec * 1000L else modMs,
                        modifiedAt = modMs,
                        isCreatedByApp = isDelo,
                        isPasswordProtected = locked
                    )
                }
            }
        }
    }

    private fun scanDirectory(
        dir: File,
        isCreatedByApp: Boolean,
        out: MutableMap<String, ScannedPdfInfo>,
        knownMetadata: Map<String, CachedPdfMeta>
    ) {
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.extension.equals("pdf", ignoreCase = true) && file.length() > 0) {
                val uri = storageHelper.getShareableUri(file)?.toString()
                val size = file.length()
                val mod = file.lastModified()
                val (pages, locked) = resolveMetaOrInspect(
                    file.absolutePath, size, mod, null, file.absolutePath, knownMetadata
                )
                out[file.absolutePath] = ScannedPdfInfo(
                    filePath = file.absolutePath,
                    contentUri = uri,
                    displayName = file.name,
                    fileSizeBytes = size,
                    pageCount = pages,
                    createdAt = mod,
                    modifiedAt = mod,
                    isCreatedByApp = isCreatedByApp,
                    isPasswordProtected = locked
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
    ): Pair<Int, Boolean> {
        val cached = knownMetadata[canonicalPath]
            ?: uri?.toString()?.let { knownMetadata[it] }
            ?: filePath?.let { knownMetadata[it] }
        if (cached != null &&
            cached.fileSizeBytes == size &&
            kotlin.math.abs(cached.modifiedAt - modifiedAt) < 2000L &&
            (cached.pageCount > 0 || cached.isPasswordProtected)
        ) {
            return cached.pageCount to cached.isPasswordProtected
        }
        return inspectPdf(uri, filePath)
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
        val (pages, locked) = inspectPdf(uri, null)
        if (pages == 0 && !locked) {
            // Confirm it's readable or valid PDF header
            val validHeader = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val buf = ByteArray(5)
                    var total = 0
                    while (total < 5) {
                        val read = stream.read(buf, total, 5 - total)
                        if (read <= 0) break
                        total += read
                    }
                    total == 5 && String(buf, Charsets.US_ASCII) == "%PDF-"
                } ?: false
            }.getOrDefault(false)
            if (!validHeader) return null
        }
        val now = System.currentTimeMillis()
        return ScannedPdfInfo(
            filePath = uri.toString(),
            contentUri = uri.toString(),
            displayName = displayName,
            fileSizeBytes = size,
            pageCount = pages,
            createdAt = now,
            modifiedAt = now,
            isCreatedByApp = false,
            isPasswordProtected = locked
        )
    }

    fun inspectPdf(uri: Uri?, filePath: String?): Pair<Int, Boolean> {
        // First try Android PdfRenderer for fast page count and lock detection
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
                    return renderer.pageCount to false
                }
            }
        } catch (_: SecurityException) {
            return 0 to true
        } catch (_: Throwable) {
            // Fall through to PDFBox check
        } finally {
            runCatching { pfd?.close() }
        }

        // Fallback via PDFBox stream check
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
                        return doc.numberOfPages to doc.isEncrypted
                    }
                }
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                if (msg.contains("decrypt", ignoreCase = true) ||
                    msg.contains("password", ignoreCase = true)
                ) {
                    return 0 to true
                }
            }
        }
        return 0 to false
    }

    fun exists(filePath: String, contentUri: String?): Boolean {
        if (!filePath.startsWith("content://") && File(filePath).exists()) {
            return true
        }
        val uri = contentUri?.let { Uri.parse(it) }
            ?: if (filePath.startsWith("content://")) Uri.parse(filePath) else null
        if (uri != null) {
            return runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)
        }
        return false
    }
}
