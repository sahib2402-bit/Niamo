package com.niamo.nmanager.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        RecentFileEntity::class,
        ApkProjectEntity::class,
        NetworkProfileEntity::class,
        SavedRegexEntity::class,
        SafMountEntity::class,
        TrashEntryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class NManagerDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun recentFileDao(): RecentFileDao
    abstract fun apkProjectDao(): ApkProjectDao
    abstract fun networkProfileDao(): NetworkProfileDao
    abstract fun savedRegexDao(): SavedRegexDao
    abstract fun safMountDao(): SafMountDao
    abstract fun trashDao(): TrashDao

    companion object {
        @Volatile
        private var INSTANCE: NManagerDatabase? = null

        fun getInstance(context: Context): NManagerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NManagerDatabase::class.java,
                    "nmanager_local.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
