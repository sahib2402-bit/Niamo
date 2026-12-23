package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.settings.NFontCatalog
import com.niamo.nmanager.settings.NFontCategory
import com.niamo.nmanager.ui.NManagerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class NFontFilterMode { ALL, FAVORITES, RECENT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NFontManagerScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(NFontCategory.ALL) }
    var filterMode by remember { mutableStateOf(NFontFilterMode.ALL) }

    val favoriteIds = remember(settings.favoriteFontIdsCsv) {
        settings.favoriteFontIdsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    val recentIds = remember(settings.recentFontIdsCsv) {
        settings.recentFontIdsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    BackHandler { viewModel.closeViewer() }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.filesDir, "custom_fonts").apply { mkdirs() }
                    val target = File(dir, "imported_font_${System.currentTimeMillis()}.ttf")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { out -> input.copyTo(out) }
                    } ?: throw IllegalStateException("Unable to read selected font file.")
                    if (target.length() < 128L) {
                        target.delete()
                        throw IllegalArgumentException("Font file is too small or corrupted.")
                    }
                    android.graphics.Typeface.createFromFile(target)
                        ?: run {
                            target.delete()
                            throw IllegalArgumentException("File is not a valid TTF/OTF font.")
                        }
                    target
                }
            }
            result.onSuccess { file ->
                viewModel.settingsRepo.update {
                    val updatedRecent = (listOf(NFontCatalog.CUSTOM_IMPORTED_ID) +
                        it.recentFontIdsCsv.split(',').map(String::trim).filter(String::isNotEmpty))
                        .distinct().take(12).joinToString(",")
                    it.copy(
                        selectedFontId = NFontCatalog.CUSTOM_IMPORTED_ID,
                        customFontPath = file.absolutePath,
                        recentFontIdsCsv = updatedRecent
                    )
                }
                viewModel.showToast("Custom font imported & applied!")
            }.onFailure { err ->
                viewModel.showToast("Font import failed: ${err.message}")
            }
        }
    }

    val filteredFonts = remember(query, selectedCategory, filterMode, favoriteIds, recentIds) {
        val base = when (filterMode) {
            NFontFilterMode.FAVORITES -> NFontCatalog.allFonts.filter { it.id in favoriteIds }
            NFontFilterMode.RECENT -> recentIds.mapNotNull { rid -> NFontCatalog.allFonts.firstOrNull { it.id == rid } }
            NFontFilterMode.ALL -> NFontCatalog.allFonts
        }
        base.filter { font ->
            val catOk = selectedCategory == NFontCategory.ALL || font.category == selectedCategory
            val qOk = query.isBlank() || font.name.contains(query, true) || font.category.label.contains(query, true)
            catOk && qOk
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("nfont_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("N Font", fontWeight = FontWeight.SemiBold)
                        Text(
                            "${NFontCatalog.allFonts.size} styles • ${favoriteIds.size} favorites • TTF/OTF import",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            scope.launch {
                                viewModel.settingsRepo.update {
                                    it.copy(selectedFontId = NFontCatalog.SYSTEM_DEFAULT_ID, customFontPath = "")
                                }
                                viewModel.showToast("Reset to System Default font")
                            }
                        },
                        modifier = Modifier.testTag("nfont_reset_btn")
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = "Reset font")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Applies instantly inside N Manager. Android does not permit apps to change fonts inside unrelated OS or third-party apps without system privileges.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Search ${NFontCatalog.allFonts.size} fonts...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("nfont_search_input")
                )
                Button(
                    onClick = { fontPicker.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "*/*")) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("nfont_import_btn")
                ) {
                    Icon(Icons.Default.FontDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Import")
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = filterMode == NFontFilterMode.ALL,
                    onClick = { filterMode = NFontFilterMode.ALL },
                    label = { Text("All (${NFontCatalog.allFonts.size})") },
                    modifier = Modifier.testTag("nfont_filter_all")
                )
                FilterChip(
                    selected = filterMode == NFontFilterMode.FAVORITES,
                    onClick = { filterMode = NFontFilterMode.FAVORITES },
                    label = { Text("Favorites (${favoriteIds.size})") },
                    modifier = Modifier.testTag("nfont_filter_favorites")
                )
                FilterChip(
                    selected = filterMode == NFontFilterMode.RECENT,
                    onClick = { filterMode = NFontFilterMode.RECENT },
                    label = { Text("Recent (${recentIds.size})") },
                    modifier = Modifier.testTag("nfont_filter_recent")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NFontCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                        modifier = Modifier.testTag("nfont_cat_${cat.name.lowercase()}")
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filteredFonts.isEmpty()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                        ) {
                            Text(
                                when (filterMode) {
                                    NFontFilterMode.FAVORITES -> "No favorite fonts yet. Tap the star icon on any font to pin it here."
                                    NFontFilterMode.RECENT -> "No recently applied fonts yet."
                                    NFontFilterMode.ALL -> "No fonts match your search."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
                items(filteredFonts, key = { it.id }) { font ->
                    val isSelected = settings.selectedFontId == font.id
                    val isFavorite = font.id in favoriteIds
                    val previewFamily = remember(font.id) {
                        when (font.baseFamily) {
                            "monospace" -> FontFamily.Monospace
                            "serif" -> FontFamily.Serif
                            "cursive" -> FontFamily.Cursive
                            else -> FontFamily.Default
                        }
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer
                        ),
                        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    viewModel.settingsRepo.update {
                                        val nextRecent = (listOf(font.id) +
                                            it.recentFontIdsCsv.split(',').map(String::trim).filter(String::isNotEmpty))
                                            .distinct().take(12).joinToString(",")
                                        it.copy(selectedFontId = font.id, recentFontIdsCsv = nextRecent)
                                    }
                                    viewModel.showToast("Applied font: ${font.name}")
                                }
                            }
                            .testTag("nfont_item_${font.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${font.name}  •  ${font.category.label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = previewFamily,
                                    fontWeight = if (isSelected) FontWeight.Bold else font.weightHint
                                )
                                Text(
                                    "The quick brown fox jumps over 0123456789",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = previewFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        viewModel.settingsRepo.update {
                                            val cur = it.favoriteFontIdsCsv.split(',').map(String::trim).filter(String::isNotEmpty).toMutableSet()
                                            if (!cur.add(font.id)) cur.remove(font.id)
                                            it.copy(favoriteFontIdsCsv = cur.joinToString(","))
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("nfont_fav_${font.id}")
                            ) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarOutline,
                                    contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
                            }
                        }
                    }
                }
                item {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                viewModel.settingsRepo.update {
                                    it.copy(selectedFontId = NFontCatalog.SYSTEM_DEFAULT_ID, customFontPath = "")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    ) { Text("Restore Default Typography") }
                }
            }
        }
    }
}
