package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        DocumentPageEntity::class,
        TagEntity::class,
        DocumentTagCrossRef::class,
        SignatureEntity::class,
        DocumentFtsEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class ScanForgeDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao

    companion object {
        @Volatile
        private var INSTANCE: ScanForgeDatabase? = null

        fun getInstance(context: Context): ScanForgeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ScanForgeDatabase::class.java,
                    "scanforge_vault.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
