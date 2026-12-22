package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PdfDocumentEntity::class,
        SignatureEntity::class,
        DraftSessionEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DeloCraftDatabase : RoomDatabase() {
    abstract fun pdfDocumentDao(): PdfDocumentDao
    abstract fun signatureDao(): SignatureDao
    abstract fun draftSessionDao(): DraftSessionDao

    companion object {
        @Volatile
        private var INSTANCE: DeloCraftDatabase? = null

        fun getInstance(context: Context): DeloCraftDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DeloCraftDatabase::class.java,
                    "delocraft_db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also {
                    INSTANCE = it
                }
            }
        }
    }
}
