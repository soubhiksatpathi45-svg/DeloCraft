package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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

    val signaturesDir: File
        get() = File(context.filesDir, "signatures").apply { mkdirs() }

    val internalCreatedDir: File
        get() = File(context.filesDir, "DeloCraft").apply { mkdirs() }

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
        val withoutExt = raw.trim().removeSuffix(".pdf").removeSuffix(".PDF")
        val cleaned = withoutExt
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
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
            val uniqueName = resolveUniquePdfNameMediaStore(base, publicDir)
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
                    resolver.openOutputStream(insertedUri)?.use { out ->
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
                        // Also keep an internal fast-access mirror or use contentUri as key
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
        val fileName = "$base.$ext"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
                    resolver.openOutputStream(insertedUri)?.use { out ->
                        FileInputStream(tempFile).use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)
                if (copied) {
                    val expected = File(getPublicDocumentsDeloCraftDir(), fileName)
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

    private fun resolveUniquePdfNameMediaStore(baseName: String, publicDir: File): String {
        var index = 0
        while (true) {
            val candidate = if (index == 0) "$baseName.pdf" else "$baseName ($index).pdf"
            val existsInPublic = runCatching { File(publicDir, candidate).exists() }.getOrDefault(false)
            val existsInMediaStore = checkMediaStorePdfExists(candidate)
            if (!existsInPublic && !existsInMediaStore) {
                return candidate
            }
            index++
        }
    }

    private fun checkMediaStorePdfExists(displayName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection =
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf(displayName, "%Documents/DeloCraft%")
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

    /**
     * Copies any content:// URI or file path into a local readable temp file for PDFBox/PdfRenderer.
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
        val out = createTempFile("mat_", suffix)
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { output ->
                    input.copyTo(output)
                }
            }
            if (out.exists() && out.length() > 0) out else {
                out.delete()
                null
            }
        }.getOrNull()
    }

    fun overwriteDestination(
        filePath: String,
        contentUri: String?,
        sourceTempFile: File
    ): Boolean {
        val directFile = if (!filePath.startsWith("content://")) File(filePath) else null
        if (directFile != null && directFile.exists() && directFile.canWrite()) {
            val ok = runCatching {
                FileInputStream(sourceTempFile).use { input ->
                    FileOutputStream(directFile, false).use { out ->
                        input.copyTo(out)
                    }
                }
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        val uri = contentUri?.let { Uri.parse(it) }
            ?: if (filePath.startsWith("content://")) Uri.parse(filePath) else null
        if (uri != null) {
            return runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    FileInputStream(sourceTempFile).use { input ->
                        input.copyTo(out)
                    }
                } ?: return false
                true
            }.getOrDefault(false)
        }
        return false
    }

    fun calculateTempCacheSizeBytes(): Long {
        return tempDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun clearTempCache(): Long {
        val freed = calculateTempCacheSizeBytes()
        tempDir.listFiles()?.forEach { it.deleteRecursively() }
        return freed
    }

    fun pruneStaleTempFiles(maxAgeMs: Long): Long {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        var freed = 0L
        tempDir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                val len = if (file.isFile) file.length() else file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                if (file.deleteRecursively()) {
                    freed += len
                }
            }
        }
        return freed
    }

    fun hasSufficientStorage(estimatedBytes: Long): Boolean {
        val free = context.filesDir.usableSpace
        return free > (estimatedBytes + 10L * 1024L * 1024L)
    }

    companion object {
        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB")
            val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, 3)
            val value = bytes / 1024.0.pow(digitGroups.toDouble())
            return if (digitGroups == 0) {
                "$bytes B"
            } else {
                String.format(Locale.US, "%.1f %s", value, units[digitGroups])
            }
        }
    }
}
