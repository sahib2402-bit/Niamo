package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.tools.KeywordCategory
import com.niamo.nmanager.tools.ModdingKeywordEntry
import com.niamo.nmanager.tools.ModdingKeywordsData
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModdingKeywordsScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    BackHandler { viewModel.closeViewer() }

    val customKeywords = remember(settings.customModdingKeywordsJson) {
        ModdingKeywordsData.decodeCustomKeywords(settings.customModdingKeywordsJson)
    }
    val favoriteIds = remember(settings.favoriteModdingKeywordsJson) {
        ModdingKeywordsData.decodeIds(settings.favoriteModdingKeywordsJson).toSet()
    }
    val recentIds = remember(settings.recentModdingKeywordsJson) {
        ModdingKeywordsData.decodeIds(settings.recentModdingKeywordsJson)
    }

    val allWithNumbers = remember(customKeywords) {
        (ModdingKeywordsData.BUILT_IN_KEYWORDS + customKeywords).mapIndexed { idx, entry -> (idx + 1) to entry }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=All, 1=Favorites, 2=Recent, 3=Custom
    var selectedCategory by remember { mutableStateOf<KeywordCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<ModdingKeywordEntry?>(null) }
    var draftWord by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }

    val filtered = remember(allWithNumbers, selectedTab, selectedCategory, searchQuery, favoriteIds, recentIds) {
        val base = when (selectedTab) {
            1 -> allWithNumbers.filter { it.second.id in favoriteIds }
            2 -> {
                val map = allWithNumbers.associateBy { it.second.id }
                recentIds.mapNotNull { map[it] }
            }
            3 -> allWithNumbers.filter { it.second.isCustom }
            else -> allWithNumbers
        }
        base.filter { (_, e) ->
            (selectedCategory == null || e.category == selectedCategory) &&
                (searchQuery.isBlank() || e.keyword.contains(searchQuery.trim(), ignoreCase = true))
        }
    }

    fun copyToClipboard(label: String, text: String, toastMsg: String, recordId: String? = null) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
        if (recordId != null) {
            scope.launch {
                val nextRecent = (listOf(recordId) + recentIds.filter { it != recordId }).take(50)
                viewModel.settingsRepo.update {
                    it.copy(recentModdingKeywordsJson = ModdingKeywordsData.encodeIds(nextRecent))
                }
            }
        }
    }

    val allFilteredSelected = filtered.isNotEmpty() && filtered.all { it.second.id in selectedIds }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("keywords_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Modding Keywords", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${allWithNumbers.size} fictional display-only entries • (Fake)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    editingEntry = null
                    draftWord = ""
                    showAddEditDialog = true
                }, modifier = Modifier.testTag("keywords_add_custom")) {
                    Icon(Icons.Default.Add, contentDescription = "Add custom keyword", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { showResetConfirm = true }, modifier = Modifier.testTag("keywords_reset")) {
                    Icon(Icons.Default.Restore, contentDescription = "Reset library")
                }
            }
        }

        // Tabs
        val tabs = listOf("All", "Favorites", "Recent", "Custom")
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title, maxLines = 1) }
                )
            }
        }

        // Search & Action Toolbar
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search keywords (e.g. isVip, premium)…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("keywords_search")
            )

            // Category chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All Categories") }
                )
                KeywordCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text(cat.title) }
                    )
                }
            }

            // Select All + Counter + Copy All + Copy Selected
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = {
                        selectedIds = if (allFilteredSelected) {
                            selectedIds - filtered.map { it.second.id }.toSet()
                        } else {
                            selectedIds + filtered.map { it.second.id }.toSet()
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.testTag("keywords_select_all")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = allFilteredSelected,
                            onCheckedChange = { checked ->
                                selectedIds = if (checked) {
                                    selectedIds + filtered.map { it.second.id }.toSet()
                                } else {
                                    selectedIds - filtered.map { it.second.id }.toSet()
                                }
                            }
                        )
                        Text(
                            if (selectedIds.isNotEmpty()) "${selectedIds.size} Selected" else "Select All",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Button(
                    onClick = {
                        val txt = ModdingKeywordsData.formatNumberedList(allWithNumbers)
                        copyToClipboard("Modding Keywords (All)", txt, "Copied all ${allWithNumbers.size} (Fake) keywords")
                    },
                    modifier = Modifier.testTag("keywords_copy_all")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy All")
                }

                if (selectedIds.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            val chosen = allWithNumbers.filter { it.second.id in selectedIds }
                            val txt = ModdingKeywordsData.formatNumberedList(chosen)
                            copyToClipboard("Modding Keywords (Selected)", txt, "Copied ${chosen.size} selected (Fake) keywords")
                        },
                        modifier = Modifier.testTag("keywords_copy_selected")
                    ) {
                        Icon(Icons.Default.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Selected (${selectedIds.size})")
                    }
                }
            }
        }

        // Fictional notice banner
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(
                "Fictional display-only dummy identifiers (Fake). Does not execute code or modify APKs.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        // Keyword List
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No matching keywords found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.second.id }) { (number, entry) ->
                    val isSelected = entry.id in selectedIds
                    val isFav = entry.id in favoriteIds
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { checked ->
                                    selectedIds = if (checked) selectedIds + entry.id else selectedIds - entry.id
                                }
                            )
                            Text(
                                "$number.",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(34.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = entry.keyword,
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            "(Fake)",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    entry.category.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (entry.isCustom) {
                                IconButton(onClick = {
                                    editingEntry = entry
                                    draftWord = entry.keyword
                                    showAddEditDialog = true
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit custom keyword", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        val updated = customKeywords.filter { it.id != entry.id }
                                        selectedIds = selectedIds - entry.id
                                        viewModel.settingsRepo.update {
                                            it.copy(customModdingKeywordsJson = ModdingKeywordsData.encodeCustomKeywords(updated))
                                        }
                                    }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete custom keyword", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    val nextFav = if (isFav) favoriteIds - entry.id else favoriteIds + entry.id
                                    viewModel.settingsRepo.update {
                                        it.copy(favoriteModdingKeywordsJson = ModdingKeywordsData.encodeIds(nextFav.toList()))
                                    }
                                }
                            }) {
                                Icon(
                                    if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = if (isFav) "Remove favorite" else "Add favorite",
                                    tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    val txt = ModdingKeywordsData.formatSingleCopy(entry)
                                    copyToClipboard("Keyword", txt, "Copied: $txt", recordId = entry.id)
                                },
                                modifier = Modifier.testTag("keyword_copy_$number")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy ${entry.displayWithFake}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (showAddEditDialog) {
        AlertDialog(
            onDismissRequest = { showAddEditDialog = false },
            title = { Text(if (editingEntry == null) "Add Custom Keyword" else "Edit Custom Keyword") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftWord,
                        onValueChange = { draftWord = it },
                        label = { Text("Identifier name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Saved offline with a visible (Fake) label.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(
                    enabled = draftWord.trim().isNotEmpty(),
                    onClick = {
                        val word = draftWord.trim()
                        val editing = editingEntry
                        scope.launch {
                            val next = if (editing == null) {
                                customKeywords + ModdingKeywordEntry(
                                    id = "custom_${System.currentTimeMillis()}",
                                    keyword = word,
                                    category = KeywordCategory.CUSTOM,
                                    isCustom = true
                                )
                            } else {
                                customKeywords.map { if (it.id == editing.id) it.copy(keyword = word) else it }
                            }
                            viewModel.settingsRepo.update {
                                it.copy(customModdingKeywordsJson = ModdingKeywordsData.encodeCustomKeywords(next))
                            }
                        }
                        showAddEditDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddEditDialog = false }) { Text("Cancel") } }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset Keyword Library?") },
            text = { Text("This removes all custom keywords, favorites, and recently copied history while keeping the built-in 300+ library intact.") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        selectedIds = emptySet()
                        viewModel.settingsRepo.update {
                            it.copy(
                                customModdingKeywordsJson = "[]",
                                favoriteModdingKeywordsJson = "[]",
                                recentModdingKeywordsJson = "[]"
                            )
                        }
                    }
                    showResetConfirm = false
                    viewModel.showToast("Modding Keywords library reset")
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") } }
        )
    }
}
