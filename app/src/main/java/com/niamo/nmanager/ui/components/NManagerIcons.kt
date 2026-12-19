package com.niamo.nmanager.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.niamo.nmanager.settings.IconStyle
import com.niamo.nmanager.ui.theme.LocalNManagerColors

enum class FolderCategory(
    @DrawableRes val badgeIcon: Int,
    val label: String
) {
    INTERNAL(R.drawable.ic_n_internal_storage, "Internal Storage"),
    DOWNLOADS(R.drawable.ic_n_downloads, "Downloads"),
    DOCUMENTS(R.drawable.ic_n_documents, "Documents"),
    PICTURES(R.drawable.ic_n_pictures, "Pictures"),
    VIDEOS(R.drawable.ic_n_videos, "Videos"),
    MUSIC(R.drawable.ic_n_music, "Music"),
    ANDROID(R.drawable.ic_n_android, "Android"),
    APK(R.drawable.ic_n_apk, "APK"),
    ARCHIVES(R.drawable.ic_n_archive, "Archives"),
    DATABASE(R.drawable.ic_n_database, "Database"),
    CODE(R.drawable.ic_n_code, "Code"),
    SCRIPTS(R.drawable.ic_n_script, "Scripts"),
    FONTS(R.drawable.ic_n_font, "Fonts"),
    SYSTEM(R.drawable.ic_n_system, "System"),
    HIDDEN(R.drawable.ic_n_hidden, "Hidden Files"),
    RECENT(R.drawable.ic_n_recent, "Recent Files"),
    BOOKMARKS(R.drawable.ic_n_bookmark, "Bookmarks"),
    TRASH(R.drawable.ic_n_trash, "Trash"),
    GENERAL(R.drawable.ic_n_folder_base, "Folder")
}

fun detectFolderCategory(name: String, isHidden: Boolean = false): FolderCategory {
    val lower = name.lowercase()
    return when {
        isHidden || lower.startsWith(".") -> FolderCategory.HIDDEN
        lower == "download" || lower == "downloads" -> FolderCategory.DOWNLOADS
        lower == "documents" || lower == "docs" -> FolderCategory.DOCUMENTS
        lower == "pictures" || lower == "dcim" || lower == "screenshots" || lower == "images" -> FolderCategory.PICTURES
        lower == "movies" || lower == "videos" || lower == "video" -> FolderCategory.VIDEOS
        lower == "music" || lower == "audio" || lower == "podcasts" || lower == "ringtones" -> FolderCategory.MUSIC
        lower == "android" -> FolderCategory.ANDROID
        lower == "apk" || lower == "apks" || lower == "apk_projects" -> FolderCategory.APK
        lower == "archives" || lower == "zip" || lower == "backups" -> FolderCategory.ARCHIVES
        lower == "database" || lower == "databases" || lower == "db" -> FolderCategory.DATABASE
        lower == "code" || lower == "src" || lower == "projects" || lower == "git" -> FolderCategory.CODE
        lower == "scripts" || lower == "bin" -> FolderCategory.SCRIPTS
        lower == "fonts" || lower == "font" -> FolderCategory.FONTS
        lower == "system" || lower == "etc" || lower == "vendor" -> FolderCategory.SYSTEM
        lower == "trash" || lower == ".trash" -> FolderCategory.TRASH
        else -> FolderCategory.GENERAL
    }
}

fun detectFileCategory(extension: String, isHidden: Boolean = false): FolderCategory {
    val ext = extension.lowercase()
    return when (ext) {
        "apk", "apks", "xapk", "aab" -> FolderCategory.APK
        "zip", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "lz4", "rar" -> FolderCategory.ARCHIVES
        "db", "sqlite", "sqlite3", "db3" -> FolderCategory.DATABASE
        "kt", "java", "smali", "xml", "json", "html", "htm", "css", "js", "ts", "py", "c", "cpp", "h", "rs", "go", "gradle", "kts", "properties", "yaml", "yml", "ini", "toml" -> FolderCategory.CODE
        "sh", "bash", "bat", "cmd", "ps1" -> FolderCategory.SCRIPTS
        "ttf", "otf", "woff", "woff2" -> FolderCategory.FONTS
        "png", "jpg", "jpeg", "webp", "gif", "svg", "bmp", "heic" -> FolderCategory.PICTURES
        "mp4", "mkv", "webm", "avi", "mov", "3gp" -> FolderCategory.VIDEOS
        "mp3", "wav", "aac", "flac", "ogg", "m4a", "opus" -> FolderCategory.MUSIC
        "txt", "md", "log", "csv", "pdf", "doc", "docx" -> FolderCategory.DOCUMENTS
        "dex", "so", "arsc", "bin", "img", "dat" -> FolderCategory.SYSTEM
        else -> if (isHidden) FolderCategory.HIDDEN else FolderCategory.DOCUMENTS
    }
}

@Composable
fun categoryTint(category: FolderCategory, colorful: Boolean): Color {
    val semantic = LocalNManagerColors.current
    if (!colorful) return MaterialTheme.colorScheme.primary
    return when (category) {
        FolderCategory.INTERNAL -> semantic.folderCyan
        FolderCategory.DOWNLOADS -> semantic.folderBlue
        FolderCategory.DOCUMENTS -> semantic.folderTeal
        FolderCategory.PICTURES -> semantic.folderViolet
        FolderCategory.VIDEOS -> semantic.folderRose
        FolderCategory.MUSIC -> semantic.folderEmerald
        FolderCategory.ANDROID -> semantic.folderEmerald
        FolderCategory.APK -> semantic.folderEmerald
        FolderCategory.ARCHIVES -> semantic.folderAmber
        FolderCategory.DATABASE -> semantic.folderCyan
        FolderCategory.CODE -> semantic.folderBlue
        FolderCategory.SCRIPTS -> semantic.folderAmber
        FolderCategory.FONTS -> semantic.folderViolet
        FolderCategory.SYSTEM -> semantic.folderRose
        FolderCategory.HIDDEN -> semantic.folderSlate
        FolderCategory.RECENT -> semantic.folderCyan
        FolderCategory.BOOKMARKS -> semantic.folderAmber
        FolderCategory.TRASH -> semantic.folderRose
        FolderCategory.GENERAL -> semantic.folderAmber
    }
}

@Composable
fun NEntryIcon(
    name: String,
    isDirectory: Boolean,
    extension: String,
    isHidden: Boolean,
    colorful: Boolean,
    iconStyle: IconStyle,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val category = if (isDirectory) {
        detectFolderCategory(name, isHidden)
    } else {
        detectFileCategory(extension, isHidden)
    }
    val tint = if (iconStyle == IconStyle.MINIMAL_MONO) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        categoryTint(category, colorful)
    }

    if (isDirectory) {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = if (iconStyle == IconStyle.OUTLINED_TECH) 0.08f else 0.14f))
                .then(
                    if (iconStyle == IconStyle.OUTLINED_TECH) {
                        Modifier.border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_n_folder_base),
                contentDescription = category.label,
                tint = tint,
                modifier = Modifier.size(size * 0.68f)
            )
            if (category != FolderCategory.GENERAL) {
                Icon(
                    painter = painterResource(category.badgeIcon),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(size * 0.34f)
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.12f))
                .border(1.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(category.badgeIcon),
                contentDescription = category.label,
                tint = tint,
                modifier = Modifier.size(size * 0.54f)
            )
        }
    }
}

@Composable
fun MtEntryIcon(
    name: String,
    isDirectory: Boolean,
    extension: String,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val lower = name.lowercase()
    val ext = extension.lowercase()
    when {
        isDirectory -> {
            Icon(
                painter = painterResource(R.drawable.ic_n_folder_base),
                contentDescription = "Folder",
                tint = Color(0xFF9E9E9E),
                modifier = modifier.size(size)
            )
        }
        lower == "androidmanifest.xml" || ext == "xml" -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF3F6AE0)),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Text(
                    "<>",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
        }
        ext == "dex" -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF00897B)),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Text(
                    "01",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
        }
        lower == "resources.arsc" || ext == "arsc" -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFFD98200)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_n_database),
                    contentDescription = "Resources Table",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.6f)
                )
            }
        }
        ext == "apk" -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_n_android),
                    contentDescription = "APK",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.66f)
                )
            }
        }
        else -> {
            val cat = detectFileCategory(ext, name.startsWith("."))
            val bg = when (cat) {
                FolderCategory.ARCHIVES -> Color(0xFFB45309)
                FolderCategory.CODE -> Color(0xFF2563EB)
                FolderCategory.PICTURES -> Color(0xFF7C3AED)
                FolderCategory.DATABASE -> Color(0xFF0891B2)
                else -> Color(0xFF3E4C63)
            }
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(6.dp))
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(cat.badgeIcon),
                    contentDescription = cat.label,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.56f)
                )
            }
        }
    }
}
