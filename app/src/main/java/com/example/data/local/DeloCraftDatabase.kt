package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PdfDocumentEntity::class,
        SignatureEntity::class,
        DraftSessionEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class DeloCraftDatabase : RoomDatabase() {
    abstract fun pdfDocumentDao(): PdfDocumentDao
    abstract fun signatureDao(): SignatureDao
    abstract fun draftSessionDao(): DraftSessionDao

    companion object {
        @Volatile
        private var INSTANCE: DeloCraftDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN isCorrupted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN thumbnailKey TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): DeloCraftDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DeloCraftDatabase::class.java,
                    "delocraft_db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
