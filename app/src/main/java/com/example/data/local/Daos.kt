package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDocumentDao {
    @Query("SELECT * FROM pdf_documents ORDER BY modifiedAt DESC")
    fun observeAll(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isCreatedByApp = 1 ORDER BY modifiedAt DESC")
    fun observeCreated(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE lastOpenedAt > 0 ORDER BY lastOpenedAt DESC")
    fun observeRecent(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isFavorite = 1 ORDER BY modifiedAt DESC")
    fun observeFavorites(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE id = :id")
    suspend fun getById(id: Long): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents WHERE filePath = :filePath LIMIT 1")
    suspend fun getByPath(filePath: String): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents WHERE contentUri = :contentUri LIMIT 1")
    suspend fun getByContentUri(contentUri: String): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents")
    suspend fun getAllSnapshot(): List<PdfDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PdfDocumentEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: PdfDocumentEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<PdfDocumentEntity>)

    @Update
    suspend fun update(entity: PdfDocumentEntity)

    @Update
    suspend fun updateAll(entities: List<PdfDocumentEntity>)

    @Transaction
    suspend fun applyDeviceSyncBatch(
        deleteIds: List<Long>,
        toInsert: List<PdfDocumentEntity>,
        toUpdate: List<PdfDocumentEntity>
    ) {
        if (deleteIds.isNotEmpty()) {
            deleteIds.chunked(500).forEach { chunk ->
                deleteByIds(chunk)
            }
        }
        if (toInsert.isNotEmpty()) {
            insertAllIgnore(toInsert)
        }
        if (toUpdate.isNotEmpty()) {
            updateAll(toUpdate)
        }
    }

    @Query("UPDATE pdf_documents SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE pdf_documents SET lastOpenedAt = :timestamp, lastReadPage = :page WHERE id = :id")
    suspend fun updateReadProgress(id: Long, timestamp: Long, page: Int)

    @Query("UPDATE pdf_documents SET lastReadPage = :page, lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun updateLastReadPage(id: Long, page: Int, timestamp: Long)

    @Query("UPDATE pdf_documents SET displayName = :newName, filePath = :newPath, contentUri = :newUri, modifiedAt = :modifiedAt, thumbnailKey = :thumbnailKey WHERE id = :id")
    suspend fun updateRename(id: Long, newName: String, newPath: String, newUri: String?, modifiedAt: Long, thumbnailKey: String = "")

    @Query("UPDATE pdf_documents SET isPasswordProtected = :locked, fileSizeBytes = :sizeBytes, pageCount = :pageCount, modifiedAt = :modifiedAt, isCorrupted = 0, thumbnailKey = '' WHERE id = :id")
    suspend fun updateMetadata(id: Long, locked: Boolean, sizeBytes: Long, pageCount: Int, modifiedAt: Long)

    @Query("DELETE FROM pdf_documents WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pdf_documents WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}

@Dao
interface SignatureDao {
    @Query("SELECT * FROM saved_signatures ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SignatureEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SignatureEntity): Long

    @Query("DELETE FROM saved_signatures WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface DraftSessionDao {
    @Query("SELECT * FROM draft_sessions WHERE id = 1")
    suspend fun getDraft(): DraftSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDraft(draft: DraftSessionEntity)

    @Query("DELETE FROM draft_sessions WHERE id = 1")
    suspend fun clearDraft()
}
