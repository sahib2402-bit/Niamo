package com.niamo.nmanager.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val path: String,
    val isSafUri: Boolean = false,
    val category: String = "folder",
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "recent_files")
data class RecentFileEntity(
    @PrimaryKey val path: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isSafUri: Boolean = false,
    val lastAccessedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "apk_projects")
data class ApkProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val originalApkPath: String,
    val backupApkPath: String,
    val workspaceDir: String,
    val notes: String = "",
    val buildStatus: String = "Imported",
    val signingStatus: String = "Original Signature",
    val validationStatus: String = "Pending",
    val lastLog: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "network_profiles")
data class NetworkProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val protocol: String, // FTP, FTPS, SFTP, SMB, WEBDAV
    val host: String,
    val port: Int,
    val username: String,
    val secret: String,
    val remoteBasePath: String = "/",
    val smbShare: String = "",
    val useHttps: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_regexes")
data class SavedRegexEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pattern: String,
    val replacement: String = "",
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saf_mounts")
data class SafMountEntity(
    @PrimaryKey val uriString: String,
    val displayName: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "trash_entries")
data class TrashEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalPath: String,
    val trashedPath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAt: Long = System.currentTimeMillis()
)
