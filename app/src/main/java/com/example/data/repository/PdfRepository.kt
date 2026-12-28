package com.example.data.repository

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.data.local.CachedPdfMeta
import com.example.data.local.DevicePdfScanner
import com.example.data.local.DraftSessionDao
import com.example.data.local.DraftSessionEntity
import com.example.data.local.PdfDocumentDao
import com.example.data.local.PdfDocumentEntity
import com.example.data.local.SignatureDao
import com.example.data.local.SignatureEntity
import com.example.data.local.StorageHelper
import com.example.domain.model.PdfDocument
import com.example.domain.model.SavedSignature
import com.example.domain.model.WorkspaceImage
import com.example.engine.PdfRenderCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException

class PdfRepository(
    private val context: Context,
    private val pdfDao: PdfDocumentDao,
    private val signatureDao: SignatureDao,
    private val draftDao: DraftSessionDao,
    private val scanner: DevicePdfScanner,
    private val storageHelper: StorageHelper
) {
    val allPdfs: Flow<List<PdfDocument>> = pdfDao.observeAll()
        .distinctUntilChanged()
        .map { list -> list.map { it.toDomain() } }
    val createdPdfs: Flow<List<PdfDocument>> = pdfDao.observeCreated()
        .distinctUntilChanged()
        .map { list -> list.map { it.toDomain() } }
    val recentPdfs: Flow<List<PdfDocument>> = pdfDao.observeRecent()
        .distinctUntilChanged()
        .map { list -> list.map { it.toDomain() } }
    val favoritePdfs: Flow<List<PdfDocument>> = pdfDao.observeFavorites()
        .distinctUntilChanged()
        .map { list -> list.map { it.toDomain() } }
    val savedSignatures: Flow<List<SavedSignature>> = signatureDao.observeAll()
        .distinctUntilChanged()
        .map { list -> list.map { it.toDomain() } }

    suspend fun syncWithDevice() = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        ctx.ensureActive()

        // 1. Validate existing DB entries for external deletions
        val existing = pdfDao.getAllSnapshot()
        val missingIds = ArrayList<Long>()
        for (doc in existing) {
            ctx.ensureActive()
            if (!scanner.exists(doc.filePath, doc.contentUri)) {
                missingIds.add(doc.id)
            }
        }

        // 2. Build metadata cache keyed by both filePath and contentUri (includes corrupted & locked!)
        val missingIdSet = if (missingIds.isEmpty()) emptySet() else missingIds.toHashSet()
        val aliveExisting = if (missingIdSet.isEmpty()) existing else existing.filter { it.id !in missingIdSet }
        val existingByPath = aliveExisting.associateBy { it.filePath }
        val existingByUri = aliveExisting.mapNotNull { doc -> doc.contentUri?.let { it to doc } }.toMap()
        val knownMetadata = buildMap<String, CachedPdfMeta>(aliveExisting.size * 2) {
            for (doc in aliveExisting) {
                val meta = CachedPdfMeta(
                    fileSizeBytes = doc.fileSizeBytes,
                    modifiedAt = doc.modifiedAt,
                    pageCount = doc.pageCount,
                    isPasswordProtected = doc.isPasswordProtected,
                    isCorrupted = doc.isCorrupted
                )
                put(doc.filePath, meta)
                doc.contentUri?.let { put(it, meta) }
            }
        }

        // 3. Scan device incrementally (skips re-reading unchanged files)
        val scanned = scanner.scanDevicePdfs(
            knownMetadata = knownMetadata,
            checkCanceled = { ctx.ensureActive() }
        )
        ctx.ensureActive()

        // 4. Diff and commit all inserts/updates/deletes in ONE atomic Room @Transaction
        val toInsert = ArrayList<PdfDocumentEntity>()
        val toUpdate = ArrayList<PdfDocumentEntity>()
        for (info in scanned) {
            val prev = existingByPath[info.filePath]
                ?: info.contentUri?.let { existingByUri[it] }
            if (prev == null) {
                toInsert.add(
                    PdfDocumentEntity(
                        filePath = info.filePath,
                        contentUri = info.contentUri,
                        displayName = info.displayName,
                        fileSizeBytes = info.fileSizeBytes,
                        pageCount = info.pageCount,
                        createdAt = info.createdAt,
                        modifiedAt = info.modifiedAt,
                        isCreatedByApp = info.isCreatedByApp,
                        isPasswordProtected = info.isPasswordProtected,
                        isCorrupted = info.isCorrupted,
                        thumbnailKey = info.thumbnailKey
                    )
                )
            } else if (
                prev.fileSizeBytes != info.fileSizeBytes ||
                prev.modifiedAt != info.modifiedAt ||
                prev.pageCount != info.pageCount ||
                prev.isPasswordProtected != info.isPasswordProtected ||
                prev.isCorrupted != info.isCorrupted ||
                prev.thumbnailKey != info.thumbnailKey ||
                (info.contentUri != null && prev.contentUri != info.contentUri) ||
                prev.displayName != info.displayName
            ) {
                toUpdate.add(
                    prev.copy(
                        displayName = info.displayName,
                        fileSizeBytes = info.fileSizeBytes,
                        pageCount = info.pageCount,
                        modifiedAt = info.modifiedAt,
                        isPasswordProtected = info.isPasswordProtected,
                        isCorrupted = info.isCorrupted,
                        thumbnailKey = info.thumbnailKey,
                        contentUri = info.contentUri ?: prev.contentUri
                    )
                )
            }
        }

        if (missingIds.isNotEmpty() || toInsert.isNotEmpty() || toUpdate.isNotEmpty()) {
            pdfDao.applyDeviceSyncBatch(
                deleteIds = missingIds,
                toInsert = toInsert,
                toUpdate = toUpdate
            )
        }
    }

    suspend fun getById(id: Long): PdfDocument? = withContext(Dispatchers.IO) {
        pdfDao.getById(id)?.toDomain()
    }

    suspend fun registerCreatedPdf(
        filePath: String,
        contentUri: String?,
        displayName: String,
        fileSizeBytes: Long,
        pageCount: Int,
        isPasswordProtected: Boolean,
        isCreatedByApp: Boolean = true
    ): PdfDocument = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val thumbKey = PdfRenderCache.computeBaseThumbnailKey(contentUri ?: filePath, now, fileSizeBytes)
        val existing = pdfDao.getByPath(filePath)
            ?: contentUri?.let { pdfDao.getByContentUri(it) }
        if (existing != null) {
            val updated = existing.copy(
                contentUri = contentUri ?: existing.contentUri,
                displayName = displayName,
                fileSizeBytes = fileSizeBytes,
                pageCount = pageCount,
                modifiedAt = now,
                lastOpenedAt = now,
                isCreatedByApp = isCreatedByApp || existing.isCreatedByApp,
                isPasswordProtected = isPasswordProtected,
                isCorrupted = false,
                thumbnailKey = thumbKey
            )
            pdfDao.update(updated)
            pdfDao.getById(existing.id)?.toDomain() ?: updated.toDomain()
        } else {
            val entity = PdfDocumentEntity(
                filePath = filePath,
                contentUri = contentUri,
                displayName = displayName,
                fileSizeBytes = fileSizeBytes,
                pageCount = pageCount,
                createdAt = now,
                modifiedAt = now,
                lastOpenedAt = now,
                isCreatedByApp = isCreatedByApp,
                isPasswordProtected = isPasswordProtected,
                isCorrupted = false,
                thumbnailKey = thumbKey
            )
            val rowId = pdfDao.insertIgnore(entity)
            val resolvedId = if (rowId != -1L) {
                rowId
            } else {
                pdfDao.getByPath(filePath)?.id
                    ?: contentUri?.let { pdfDao.getByContentUri(it)?.id }
                    ?: rowId
            }
            pdfDao.getById(resolvedId)?.toDomain() ?: entity.copy(id = resolvedId).toDomain()
        }
    }

    suspend fun importSafPdf(uri: Uri): PdfDocument? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val info = scanner.inspectUri(uri) ?: return@withContext null
        val existing = pdfDao.getByPath(info.filePath)
            ?: info.contentUri?.let { pdfDao.getByContentUri(it) }
        if (existing != null) {
            val updated = existing.copy(
                displayName = info.displayName,
                fileSizeBytes = info.fileSizeBytes,
                pageCount = info.pageCount,
                modifiedAt = info.modifiedAt,
                lastOpenedAt = System.currentTimeMillis(),
                isPasswordProtected = info.isPasswordProtected,
                isCorrupted = info.isCorrupted,
                thumbnailKey = info.thumbnailKey,
                contentUri = info.contentUri ?: existing.contentUri
            )
            pdfDao.update(updated)
            pdfDao.getById(existing.id)?.toDomain() ?: updated.toDomain()
        } else {
            val entity = PdfDocumentEntity(
                filePath = info.filePath,
                contentUri = info.contentUri,
                displayName = info.displayName,
                fileSizeBytes = info.fileSizeBytes,
                pageCount = info.pageCount,
                createdAt = info.createdAt,
                modifiedAt = info.modifiedAt,
                lastOpenedAt = System.currentTimeMillis(),
                isCreatedByApp = false,
                isPasswordProtected = info.isPasswordProtected,
                isCorrupted = info.isCorrupted,
                thumbnailKey = info.thumbnailKey
            )
            val id = pdfDao.insertIgnore(entity)
            val resolved = if (id != -1L) {
                id
            } else {
                pdfDao.getByPath(info.filePath)?.id
                    ?: info.contentUri?.let { pdfDao.getByContentUri(it)?.id }
                    ?: id
            }
            pdfDao.getById(resolved)?.toDomain()
        }
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) = withContext(Dispatchers.IO) {
        pdfDao.setFavorite(id, favorite)
    }

    suspend fun markOpened(id: Long) = withContext(Dispatchers.IO) {
        val doc = pdfDao.getById(id) ?: return@withContext
        pdfDao.updateReadProgress(id, System.currentTimeMillis(), doc.lastReadPage)
    }

    suspend fun updateLastReadPage(id: Long, page: Int) = withContext(Dispatchers.IO) {
        pdfDao.updateLastReadPage(id, page, System.currentTimeMillis())
    }

    suspend fun renameDocument(doc: PdfDocument, newBaseName: String): PdfDocument? = withContext(Dispatchers.IO) {
        val cleanBase = storageHelper.sanitizeFileName(newBaseName)
        val cleanName = "$cleanBase.pdf"
        if (cleanName == doc.displayName) return@withContext doc

        var finalDisplayName = cleanName
        var newPath = doc.filePath
        var newUri = doc.contentUri

        if (!doc.filePath.startsWith("content://")) {
            val file = File(doc.filePath)
            val parent = file.parentFile ?: return@withContext null
            if (!file.exists()) return@withContext null
            val target = storageHelper.resolveUniqueFile(parent, cleanName)
            if (!file.renameTo(target)) {
                return@withContext null
            }
            finalDisplayName = target.name
            newPath = target.absolutePath
            if (doc.contentUri != null && doc.contentUri.startsWith("content://media/") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val updated = runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, finalDisplayName)
                    }
                    context.contentResolver.update(Uri.parse(doc.contentUri), values, null, null)
                }.getOrDefault(0)
                if (updated <= 0) {
                    newUri = storageHelper.getShareableUri(target)?.toString()
                }
            } else {
                newUri = storageHelper.getShareableUri(target)?.toString()
            }
        } else if (doc.contentUri != null && doc.contentUri.startsWith("content://media/") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val updated = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                }
                context.contentResolver.update(Uri.parse(doc.contentUri), values, null, null)
            }.getOrDefault(0)
            if (updated <= 0) {
                return@withContext null
            }
        } else {
            return@withContext null
        }

        val now = System.currentTimeMillis()
        val thumbKey = PdfRenderCache.computeBaseThumbnailKey(newUri ?: newPath, now, doc.fileSizeBytes)
        pdfDao.updateRename(doc.id, finalDisplayName, newPath, newUri, now, thumbKey)
        pdfDao.getById(doc.id)?.toDomain()
    }

    suspend fun deleteDocuments(docs: List<PdfDocument>) = withContext(Dispatchers.IO) {
        for (doc in docs) {
            if (!doc.filePath.startsWith("content://")) {
                runCatching { File(doc.filePath).delete() }
            }
            if (doc.contentUri != null && doc.contentUri.startsWith("content://media/")) {
                runCatching { context.contentResolver.delete(Uri.parse(doc.contentUri), null, null) }
            }
        }
        pdfDao.deleteByIds(docs.map { it.id })
    }

    suspend fun updateAfterEdit(
        docId: Long,
        locked: Boolean,
        sizeBytes: Long,
        pageCount: Int
    ) = withContext(Dispatchers.IO) {
        pdfDao.updateMetadata(docId, locked, sizeBytes, pageCount, System.currentTimeMillis())
    }

    suspend fun saveSignatureBitmapFile(name: String, file: File): SavedSignature = withContext(Dispatchers.IO) {
        val id = signatureDao.insert(SignatureEntity(name = name, filePath = file.absolutePath))
        SavedSignature(id = id, name = name, filePath = file.absolutePath, createdAt = System.currentTimeMillis())
    }

    suspend fun deleteSignature(signature: SavedSignature) = withContext(Dispatchers.IO) {
        com.example.engine.SecurityCryptoEngine.secureDelete(File(signature.filePath))
        signatureDao.deleteById(signature.id)
    }

    suspend fun saveDraftWorkspace(images: List<WorkspaceImage>) = withContext(Dispatchers.IO) {
        if (images.isEmpty()) {
            draftDao.clearDraft()
        } else {
            val json = Json.encodeToString(images)
            draftDao.saveDraft(DraftSessionEntity(id = 1, workspaceJson = json, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun loadDraftWorkspace(): List<WorkspaceImage> = withContext(Dispatchers.IO) {
        val entity = draftDao.getDraft() ?: return@withContext emptyList()
        runCatching {
            Json.decodeFromString<List<WorkspaceImage>>(entity.workspaceJson)
                .filter { storageHelper.existsUriOrFile(it.sourcePath) }
        }.getOrDefault(emptyList())
    }

    suspend fun clearDraftWorkspace() = withContext(Dispatchers.IO) {
        draftDao.clearDraft()
    }

    private fun StorageHelper.existsUriOrFile(path: String): Boolean {
        return if (path.startsWith("content://")) {
            try {
                context.contentResolver.openFileDescriptor(Uri.parse(path), "r")?.use { true } ?: false
            } catch (_: FileNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalArgumentException) {
                false
            }
        } else {
            File(path).exists()
        }
    }
}
