package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

class StorageHelper(private val context: Context) {

    val tempDir: File
        get() = File(context.cacheDir, "delocraft_temp").apply { mkdirs() }

    val workspaceDraftsDir: File
        get() = File(context.filesDir, "workspace_drafts").apply { mkdirs() }

    val signaturesDir: File
        get() = File(context.filesDir, "signatures").apply { mkdirs() }

    val watermarkDir: File
        get() = File(context.filesDir, "watermark").apply { mkdirs() }

    val internalCreatedDir: File
        get() = File(context.filesDir, "DeloCraft").apply { mkdirs() }

    fun isTempMaterializedFile(file: File): Boolean =
        file.parentFile == tempDir && file.name.startsWith("mat_")

    /**
     * Best-effort public Documents/DeloCraft folder for direct access and display.
     * On Android 10+, PDFs are also published to MediaStore Documents/DeloCraft/.
     */
    fun getPublicDocumentsDeloCraftDir(): File {
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        return File(docs, "DeloCraft")
    }

    fun getDisplaySaveFolder(): String = "Documents/DeloCraft/"

    fun defaultPdfFileName(): String {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return "DeloCraft_${fmt.format(Date())}"
    }

    fun sanitizeFileName(raw: String): String {
        val trimmed = raw.trim()
        val withoutExt = if (trimmed.endsWith(".pdf", ignoreCase = true)) {
            trimmed.dropLast(4)
        } else {
            trimmed
        }
        val cleaned = withoutExt
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.', ' ')
            .take(110)
            .trimEnd('.', ' ')
        return cleaned.ifBlank { defaultPdfFileName() }
    }

    /**
     * Saves a generated temporary PDF file into Documents/DeloCraft/ (via MediaStore on Android 10+
     * and direct File/internal fallback), ensuring unique filename with (1), (2)... if needed.
     * Returns Pair(canonicalPathOrLocalCopyPath, contentUriString).
     */
    fun saveGeneratedPdf(tempPdfFile: File, desiredBaseName: String): Pair<String, String?> {
        val base = sanitizeFileName(desiredBaseName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val publicDir = getPublicDocumentsDeloCraftDir()
            val uniqueName = resolveUniqueNameMediaStore(base, "pdf", publicDir)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOCUMENTS}/DeloCraft"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val insertedUri = runCatching { resolver.insert(collection, values) }.getOrNull()
            if (insertedUri != null) {
                val copied = runCatching {
                    val outStream = resolver.openOutputStream(insertedUri)
                        ?: error("Unable to open MediaStore output stream")
                    outStream.use { out ->
                        FileInputStream(tempPdfFile).use { input ->
                            input.copyTo(out)
                        }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)

                if (copied) {
                    val expectedPublicFile = File(publicDir, uniqueName)
                    val path = if (expectedPublicFile.exists() && expectedPublicFile.canRead()) {
                        expectedPublicFile.absolutePath
                    } else {
                        insertedUri.toString()
                    }
                    return path to insertedUri.toString()
                } else {
                    runCatching { resolver.delete(insertedUri, null, null) }
                }
            }
        }

        // Fallback for API 24..28 or Robolectric/sandboxed environments
        val targetDir = try {
            val pub = getPublicDocumentsDeloCraftDir()
            if ((pub.exists() || pub.mkdirs()) && pub.canWrite()) pub else internalCreatedDir
        } catch (_: SecurityException) {
            internalCreatedDir
        }
        val destFile = resolveUniqueFile(targetDir, "$base.pdf")
        FileInputStream(tempPdfFile).use { input ->
            FileOutputStream(destFile).use { out ->
                input.copyTo(out)
            }
        }
        val uri = getShareableUri(destFile)
        return destFile.absolutePath to uri?.toString()
    }

    fun saveGeneratedDocument(
        tempFile: File,
        desiredBaseName: String,
        extension: String,
        mimeType: String
    ): Pair<String, String?> {
        val base = sanitizeFileName(desiredBaseName)
        val ext = extension.trimStart('.').lowercase()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val publicDir = getPublicDocumentsDeloCraftDir()
            val fileName = resolveUniqueNameMediaStore(base, ext, publicDir)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOCUMENTS}/DeloCraft"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val insertedUri = runCatching { resolver.insert(collection, values) }.getOrNull()
            if (insertedUri != null) {
                val copied = runCatching {
                    val outStream = resolver.openOutputStream(insertedUri)
                        ?: error("Unable to open MediaStore output stream")
                    outStream.use { out ->
                        FileInputStream(tempFile).use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)
                if (copied) {
                    val expected = File(publicDir, fileName)
                    val path = if (expected.exists() && expected.canRead()) {
                        expected.absolutePath
                    } else {
                        insertedUri.toString()
                    }
                    return path to insertedUri.toString()
                } else {
                    runCatching { resolver.delete(insertedUri, null, null) }
                }
            }
        }
        val fileName = "$base.$ext"
        val targetDir = try {
            val pub = getPublicDocumentsDeloCraftDir()
            if ((pub.exists() || pub.mkdirs()) && pub.canWrite()) pub else internalCreatedDir
        } catch (_: SecurityException) {
            internalCreatedDir
        }
        targetDir.mkdirs()
        var idx = 0
        var dest = File(targetDir, fileName)
        while (dest.exists()) {
            idx++
            dest = File(targetDir, "$base ($idx).$ext")
        }
        FileInputStream(tempFile).use { input ->
            FileOutputStream(dest).use { out -> input.copyTo(out) }
        }
        return dest.absolutePath to getShareableUri(dest)?.toString()
    }

    private fun resolveUniqueNameMediaStore(baseName: String, ext: String, publicDir: File): String {
        var index = 0
        while (true) {
            val candidate = if (index == 0) "$baseName.$ext" else "$baseName ($index).$ext"
            val existsInPublic = runCatching { File(publicDir, candidate).exists() }.getOrDefault(false)
            val existsInMediaStore = checkMediaStoreFileExists(candidate)
            if (!existsInPublic && !existsInMediaStore) {
                return candidate
            }
            index++
        }
    }

    private fun checkMediaStoreFileExists(displayName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection =
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND (${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} = ?)"
        val args = arrayOf(
            displayName,
            "${Environment.DIRECTORY_DOCUMENTS}/DeloCraft/",
            "${Environment.DIRECTORY_DOCUMENTS}/DeloCraft"
        )
        return runCatching {
            context.contentResolver.query(collection, projection, selection, args, null)?.use { c ->
                c.count > 0
            } ?: false
        }.getOrDefault(false)
    }

    fun resolveUniqueFile(dir: File, desiredFileName: String): File {
        dir.mkdirs()
        val base = desiredFileName.removeSuffix(".pdf").removeSuffix(".PDF")
        var idx = 0
        while (true) {
            val name = if (idx == 0) "$base.pdf" else "$base ($idx).pdf"
            val f = File(dir, name)
            if (!f.exists()) return f
            idx++
        }
    }

    fun getShareableUri(file: File): Uri? {
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    fun createTempFile(prefix: String, suffix: String): File {
        return File.createTempFile(prefix, suffix, tempDir)
    }

    private fun queryContentSizeBytes(uri: Uri): Long {
        if (uri.scheme != "content") {
            return uri.path?.let { runCatching { File(it).length() }.getOrDefault(-1L) } ?: -1L
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && c.moveToFirst() && !c.isNull(idx)) c.getLong(idx) else -1L
            } ?: -1L
        }.getOrDefault(-1L)
    }

    /**
     * Copies any content:// URI or file path into a local readable temp file for PDFBox/PdfRenderer.
     * Refuses to materialize sources that exceed available local storage to prevent ENOSPC crashes.
     */
    fun materializeToTempFile(pathOrUri: String, suffix: String = ".pdf"): File? {
        if (!pathOrUri.startsWith("content://") && !pathOrUri.startsWith("file://")) {
            val f = File(pathOrUri)
            if (f.exists() && f.canRead()) return f
        }
        val uri = if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
            Uri.parse(pathOrUri)
        } else {
            Uri.fromFile(File(pathOrUri))
        }
        val knownSize = queryContentSizeBytes(uri)
        if (knownSize > 0L && !hasSufficientStorage(knownSize)) {
            return null
        }
        val out = createTempFile("mat_", suffix)
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            if (out.exists() && out.length() > 0) out else {
                out.delete()
                null
            }
        }.onFailure {
            out.delete()
        }.getOrNull()
    }

    fun overwriteDestination(
        filePath: String,
        contentUri: String?,
        sourceTempFile: File
    ): Boolean {
        if (!sourceTempFile.exists() || sourceTempFile.length() <= 0L) return false

        val directFile = if (!filePath.startsWith("content://")) File(filePath) else null
        if (directFile != null && directFile.exists() && directFile.canWrite()) {
            val parent = directFile.parentFile
            if (parent != null && parent.canWrite()) {
                val staged = File(parent, ".${directFile.name}.delocraft.tmp")
                val backup = File(parent, ".${directFile.name}.delocraft.bak")
                var backupRestoreFailed = false
                val ok = runCatching {
                    FileInputStream(sourceTempFile).use { input ->
                        FileOutputStream(staged, false).use { out ->
                            input.copyTo(out)
                            out.flush()
                            runCatching { out.fd.sync() }
                        }
                    }
                    if (!staged.exists() || staged.length() <= 0L) {
                        error("Staged overwrite file is empty.")
                    }
                    if (backup.exists()) backup.delete()
                    val backedUp = directFile.renameTo(backup)
                    if (!backedUp) {
                        // Fallback: copy original into backup before direct replace
                        FileInputStream(directFile).use { input ->
                            FileOutputStream(backup, false).use { out ->
                                input.copyTo(out)
                                out.flush()
                            }
                        }
                    }
                    val replaced = staged.renameTo(directFile)
                    if (!replaced) {
                        // Copy staged bytes cleanly into original; restore backup if write fails
                        try {
                            FileInputStream(staged).use { input ->
                                FileOutputStream(directFile, false).use { out ->
                                    input.copyTo(out)
                                    out.flush()
                                    runCatching { out.fd.sync() }
                                }
                            }
                        } catch (writeErr: Throwable) {
                            if (backup.exists()) {
                                backupRestoreFailed = runCatching {
                                    FileInputStream(backup).use { input ->
                                        FileOutputStream(directFile, false).use { out ->
                                            input.copyTo(out)
                                            out.flush()
                                        }
                                    }
                                    false
                                }.getOrDefault(true)
                            }
                            throw writeErr
                        }
                    }
                    true
                }.onFailure {
                    if (!directFile.exists() && backup.exists()) {
                        runCatching { backup.renameTo(directFile) }
                    }
                }.getOrDefault(false)
                staged.delete()
                if (ok || (!backupRestoreFailed && directFile.exists() && directFile.length() > 0L)) {
                    backup.delete()
                }
                if (ok) return true
            }
        }

        val uri = contentUri?.let { Uri.parse(it) }
            ?: if (filePath.startsWith("content://")) Uri.parse(filePath) else null
        if (uri != null) {
            val backupFile = createTempFile("bak_uri_", ".pdf")
            val hasBackup = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(backupFile).use { out -> input.copyTo(out) }
                } != null && backupFile.length() > 0L
            }.getOrDefault(false)

            var restoredOk = false
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    FileInputStream(sourceTempFile).use { input ->
                        input.copyTo(out)
                        out.flush()
                    }
                } ?: error("Unable to open destination stream.")
                true
            }.onFailure {
                if (hasBackup && backupFile.exists() && backupFile.length() > 0L) {
                    restoredOk = runCatching {
                        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                            FileInputStream(backupFile).use { input ->
                                input.copyTo(out)
                                out.flush()
                            }
                        } != null
                    }.getOrDefault(false)
                }
            }.getOrDefault(false)
            if (ok || restoredOk || !hasBackup) {
                backupFile.delete()
            }
            return ok
        }
        return false
    }

    fun calculateTempCacheSizeBytes(): Long {
        return tempDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun clearTempCache(): Long {
        val freed = calculateTempCacheSizeBytes()
        tempDir.walkBottomUp().forEach { entry ->
            if (entry == tempDir) return@forEach
            if (entry.isFile && com.example.engine.SecurityCryptoEngine.isSensitiveTempPath(entry.absolutePath)) {
                com.example.engine.SecurityCryptoEngine.secureDelete(entry)
            } else if (entry.exists()) {
                entry.deleteRecursively()
            }
        }
        return freed
    }

    fun pruneStaleTempFiles(maxAgeMs: Long): Long {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        var freed = 0L
        tempDir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                val len = if (file.isFile) file.length() else file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                if (file.isFile && com.example.engine.SecurityCryptoEngine.isSensitiveTempPath(file.absolutePath)) {
                    com.example.engine.SecurityCryptoEngine.secureDelete(file)
                    if (!file.exists()) freed += len
                } else if (file.deleteRecursively()) {
                    freed += len
                }
            }
        }
        return freed
    }

    /**
     * Immediately zero-wipes and removes any leftover decrypted temporary PDFs (`unlocked_*.pdf`)
     * that may remain in cache if the app process was killed while viewing a locked file.
     */
    fun pruneUnlockedTempFiles(): Long {
        var freed = 0L
        tempDir.listFiles()?.forEach { file ->
            if (file.isFile && com.example.engine.SecurityCryptoEngine.isSensitiveTempPath(file.absolutePath)) {
                val len = file.length()
                com.example.engine.SecurityCryptoEngine.secureDelete(file)
                if (!file.exists()) freed += len
            }
        }
        return freed
    }

    fun hasSufficientStorage(estimatedBytes: Long): Boolean {
        if (estimatedBytes < 0L) return false
        val reserve = 10L * 1024L * 1024L
        val free = context.filesDir.usableSpace
        return free > reserve && (free - reserve) > estimatedBytes
    }

    companion object {
        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
            val value = bytes / 1024.0.pow(digitGroups.toDouble())
            return if (digitGroups == 0) {
                "$bytes B"
            } else {
                String.format(Locale.US, "%.1f %s", value, units[digitGroups])
            }
        }
    }
}
