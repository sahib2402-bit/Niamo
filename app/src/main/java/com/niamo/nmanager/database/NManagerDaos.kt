package com.niamo.nmanager.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY isFavorite DESC, createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BookmarkEntity): Long

    @Update
    suspend fun update(entity: BookmarkEntity)

    @Delete
    suspend fun delete(entity: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE path = :path")
    suspend fun deleteByPath(path: String)
}

@Dao
interface RecentFileDao {
    @Query("SELECT * FROM recent_files ORDER BY lastAccessedAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<RecentFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RecentFileEntity)

    @Query("DELETE FROM recent_files WHERE path = :path")
    suspend fun deleteByPath(path: String)

    @Query("DELETE FROM recent_files")
    suspend fun clearAll()
}

@Dao
interface ApkProjectDao {
    @Query("SELECT * FROM apk_projects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ApkProjectEntity>>

    @Query("SELECT * FROM apk_projects WHERE id = :id")
    suspend fun getById(id: Long): ApkProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ApkProjectEntity): Long

    @Update
    suspend fun update(entity: ApkProjectEntity)

    @Delete
    suspend fun delete(entity: ApkProjectEntity)
}

@Dao
interface NetworkProfileDao {
    @Query("SELECT * FROM network_profiles ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<NetworkProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: NetworkProfileEntity): Long

    @Update
    suspend fun update(entity: NetworkProfileEntity)

    @Delete
    suspend fun delete(entity: NetworkProfileEntity)
}

@Dao
interface SavedRegexDao {
    @Query("SELECT * FROM saved_regexes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedRegexEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SavedRegexEntity): Long

    @Delete
    suspend fun delete(entity: SavedRegexEntity)
}

@Dao
interface SafMountDao {
    @Query("SELECT * FROM saf_mounts ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<SafMountEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SafMountEntity)

    @Query("DELETE FROM saf_mounts WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)
}

@Dao
interface TrashDao {
    @Query("SELECT * FROM trash_entries ORDER BY deletedAt DESC")
    fun observeAll(): Flow<List<TrashEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TrashEntryEntity): Long

    @Delete
    suspend fun delete(entity: TrashEntryEntity)

    @Query("DELETE FROM trash_entries")
    suspend fun clearAll()
}
