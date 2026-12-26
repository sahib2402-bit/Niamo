package com.niamo.nmanager.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.resources.ArscResourceEntry
import com.niamo.nmanager.resources.ArscTableResult
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily

private sealed class ArscLevel {
    data object Root : ArscLevel()
    data object StringPool : ArscLevel()
    data object SearchValue : ArscLevel()
    data object SearchId : ArscLevel()
    data class PackageTypes(val packageName: String) : ArscLevel()
    data class TypeConfigs(val packageName: String, val typePrefixHex: String, val typeName: String) : ArscLevel()
    data class Entries(val packageName: String, val typePrefixHex: String, val typeName: String, val config: String) : ArscLevel()
}

/**
 * 4-level MT Manager-inspired ARSC Hierarchy Browser powered by real [ArscTableResult] data:
 *   0. Top menu: String pool, Search resource value, Search by ID, <packageName>
 *   1. Resource types: 7F01 anim, 7F02 animator, ..., 7F12 string, 7F13 style, 7F15 xml
 *   2. Locale/config folders: string, string-ar, string-bn, ...
 *   3. Indexed hex-ID entries: 0000 abc_action_bar_home_description / Navigate home
 */
@Composable
fun ArscHierarchyBrowser(
    arscTable: ArscTableResult,
    onEntrySelected: (ArscResourceEntry) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var level by remember { mutableStateOf<ArscLevel>(ArscLevel.Root) }
    var searchQuery by remember { mutableStateOf("") }

    val primaryPkg = arscTable.packageNames.firstOrNull().orEmpty().ifBlank { "resources" }

    val typeGroups = remember(arscTable) {
        arscTable.entries
            .groupBy { entry ->
                val prefix = entry.idHex.removePrefix("0x").uppercase().padStart(8, '0').take(4)
                Triple(entry.packageName, prefix, entry.typeName)
            }
            .toList()
            .sortedBy { it.first.second }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Breadcrumb Header Bar
        Surface(tonalElevation = 1.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (level !is ArscLevel.Root) {
                    IconButton(
                        onClick = {
                            searchQuery = ""
                            level = when (val cur = level) {
                                is ArscLevel.Root -> ArscLevel.Root
                                is ArscLevel.StringPool,
                                is ArscLevel.SearchValue,
                                is ArscLevel.SearchId,
                                is ArscLevel.PackageTypes -> ArscLevel.Root
                                is ArscLevel.TypeConfigs -> ArscLevel.PackageTypes(cur.packageName)
                                is ArscLevel.Entries -> ArscLevel.TypeConfigs(cur.packageName, cur.typePrefixHex, cur.typeName)
                            }
                        },
                        modifier = Modifier.testTag("arsc_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up one level")
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }
                val title = when (val cur = level) {
                    is ArscLevel.Root -> "resources.arsc"
                    is ArscLevel.StringPool -> "String pool"
                    is ArscLevel.SearchValue -> "Search resource value"
                    is ArscLevel.SearchId -> "Search by ID"
                    is ArscLevel.PackageTypes -> cur.packageName
                    is ArscLevel.TypeConfigs -> "${cur.typePrefixHex}  ${cur.typeName}"
                    is ArscLevel.Entries -> if (cur.config == "default") cur.typeName else "${cur.typeName}-${cur.config}"
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (level is ArscLevel.SearchValue || level is ArscLevel.SearchId || level is ArscLevel.StringPool || level is ArscLevel.Entries) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        when (level) {
                            is ArscLevel.SearchId -> "Enter hex ID e.g. 7f120000"
                            is ArscLevel.SearchValue -> "Search resource value or name…"
                            else -> "Filter…"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("arsc_filter_input")
            )
        }

        when (val cur = level) {
            is ArscLevel.Root -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        ArscMenuRow("String pool", "${arscTable.entries.count { it.typeName == "string" }} string entries", "arsc_menu_string_pool") {
                            level = ArscLevel.StringPool
                        }
                    }
                    item {
                        ArscMenuRow("Search resource value", "Find by text value or resource key", "arsc_menu_search_value") {
                            level = ArscLevel.SearchValue
                        }
                    }
                    item {
                        ArscMenuRow("Search by ID", "Lookup hex resource ID (e.g. 0x7F120000)", "arsc_menu_search_id") {
                            level = ArscLevel.SearchId
                        }
                    }
                    items(arscTable.packageNames.ifEmpty { listOf(primaryPkg) }) { pkg ->
                        val count = arscTable.entries.count { it.packageName == pkg }
                        ArscMenuRow(pkg, "$count resource entries", "arsc_menu_pkg_$pkg") {
                            level = ArscLevel.PackageTypes(pkg)
                        }
                    }
                }
            }

            is ArscLevel.PackageTypes -> {
                val pkgTypes = remember(typeGroups, cur.packageName) {
                    typeGroups.filter { it.first.first == cur.packageName }
                }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(pkgTypes) { (key, list) ->
                        val (_, prefixHex, typeName) = key
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 50.dp)
                                .clickable { level = ArscLevel.TypeConfigs(cur.packageName, prefixHex, typeName) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("arsc_type_$typeName"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = prefixHex,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = typeName,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${list.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            is ArscLevel.TypeConfigs -> {
                val configs = remember(arscTable, cur) {
                    arscTable.entries
                        .filter { it.packageName == cur.packageName && it.typeName == cur.typeName }
                        .groupBy { it.configQualifier }
                        .toList()
                        .sortedBy { if (it.first == "default") "" else it.first }
                }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(configs) { (qualifier, list) ->
                        val folderLabel = if (qualifier == "default") cur.typeName else "${cur.typeName}-$qualifier"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 50.dp)
                                .clickable { level = ArscLevel.Entries(cur.packageName, cur.typePrefixHex, cur.typeName, qualifier) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("arsc_cfg_$folderLabel"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(folderLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text("${list.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            is ArscLevel.Entries -> {
                val filtered = remember(arscTable, cur, searchQuery) {
                    arscTable.entries.filter { e ->
                        e.packageName == cur.packageName &&
                            e.typeName == cur.typeName &&
                            e.configQualifier == cur.config &&
                            (searchQuery.isBlank() ||
                                e.entryName.contains(searchQuery, true) ||
                                e.valueText.contains(searchQuery, true) ||
                                e.idHex.contains(searchQuery, true))
                    }
                }
                ArscEntryList(filtered, onEntrySelected)
            }

            is ArscLevel.StringPool -> {
                val stringsOnly = remember(arscTable, searchQuery) {
                    arscTable.entries.filter { e ->
                        e.typeName == "string" &&
                            (searchQuery.isBlank() ||
                                e.entryName.contains(searchQuery, true) ||
                                e.valueText.contains(searchQuery, true))
                    }.take(1000)
                }
                ArscEntryList(stringsOnly, onEntrySelected)
            }

            is ArscLevel.SearchValue -> {
                val results = remember(arscTable, searchQuery) {
                    if (searchQuery.isBlank()) arscTable.entries.take(150)
                    else arscTable.entries.filter {
                        it.valueText.contains(searchQuery, true) || it.entryName.contains(searchQuery, true)
                    }.take(500)
                }
                ArscEntryList(results, onEntrySelected)
            }

            is ArscLevel.SearchId -> {
                val norm = searchQuery.trim().removePrefix("0x").removePrefix("0X").lowercase()
                val results = remember(arscTable, norm) {
                    if (norm.isBlank()) arscTable.entries.take(150)
                    else arscTable.entries.filter { it.idHex.removePrefix("0x").lowercase().contains(norm) }.take(300)
                }
                ArscEntryList(results, onEntrySelected)
            }
        }
    }
}

@Composable
private fun ArscMenuRow(title: String, subtitle: String, tag: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Tag, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun ArscEntryList(
    entries: List<ArscResourceEntry>,
    onEntrySelected: (ArscResourceEntry) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(entries, key = { "${it.id}_${it.configQualifier}_${it.entryName}" }) { entry ->
            val shortIndex = entry.idHex.removePrefix("0x").uppercase().padStart(8, '0').takeLast(4)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEntrySelected(entry) }
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = shortIndex,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = entry.entryName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = entry.configQualifier,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = entry.valueText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, start = 44.dp)
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
