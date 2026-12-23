package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.PdfDocument
import com.example.domain.model.SavedSignature

@Entity(
    tableName = "pdf_documents",
    indices = [Index(value = ["filePath"], unique = true)]
)
data class PdfDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,
    val contentUri: String? = null,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val createdAt: Long,
    val modifiedAt: Long,
    val lastOpenedAt: Long = 0L,
    val lastReadPage: Int = 0,
    val isFavorite: Boolean = false,
    val isCreatedByApp: Boolean = false,
    val isPasswordProtected: Boolean = false,
    val isCorrupted: Boolean = false,
    val thumbnailKey: String = ""
) {
    fun toDomain() = PdfDocument(
        id = id,
        filePath = filePath,
        contentUri = contentUri,
        displayName = displayName,
        fileSizeBytes = fileSizeBytes,
        pageCount = pageCount,
        createdAt = createdAt,
        modifiedAt = modifiedAt,
        lastOpenedAt = lastOpenedAt,
        lastReadPage = lastReadPage,
        isFavorite = isFavorite,
        isCreatedByApp = isCreatedByApp,
        isPasswordProtected = isPasswordProtected,
        isCorrupted = isCorrupted,
        thumbnailKey = thumbnailKey
    )
}

fun PdfDocument.toEntity() = PdfDocumentEntity(
    id = id,
    filePath = filePath,
    contentUri = contentUri,
    displayName = displayName,
    fileSizeBytes = fileSizeBytes,
    pageCount = pageCount,
    createdAt = createdAt,
    modifiedAt = modifiedAt,
    lastOpenedAt = lastOpenedAt,
    lastReadPage = lastReadPage,
    isFavorite = isFavorite,
    isCreatedByApp = isCreatedByApp,
    isPasswordProtected = isPasswordProtected,
    isCorrupted = isCorrupted,
    thumbnailKey = thumbnailKey
)

@Entity(tableName = "saved_signatures")
data class SignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val filePath: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain() = SavedSignature(
        id = id,
        name = name,
        filePath = filePath,
        createdAt = createdAt
    )
}

@Entity(tableName = "draft_sessions")
data class DraftSessionEntity(
    @PrimaryKey val id: Int = 1,
    val workspaceJson: String,
    val updatedAt: Long = System.currentTimeMillis()
)
