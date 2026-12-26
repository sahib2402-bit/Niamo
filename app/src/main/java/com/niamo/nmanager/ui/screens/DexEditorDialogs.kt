package com.niamo.nmanager.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.niamo.nmanager.dex.DexClassInfo
import com.niamo.nmanager.dex.DexFieldItem
import com.niamo.nmanager.dex.DexFilterOptions
import com.niamo.nmanager.dex.DexMethodItem
import com.niamo.nmanager.dex.DexSearchOptions
import com.niamo.nmanager.dex.DexSearchType
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily

internal object DexEditorPalette {
    val TopBar: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainer
    val TabBar: Color
        @Composable get() = MaterialTheme.colorScheme.surface
    val ContentBg: Color
        @Composable get() = MaterialTheme.colorScheme.background
    val SectionHeaderBg: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceVariant
    val DialogBg: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
    val AccentBlue: Color
        @Composable get() = MaterialTheme.colorScheme.primary
    val TextPrimary: Color
        @Composable get() = MaterialTheme.colorScheme.onSurface
    val TextSecondary: Color
        @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val Divider: Color
        @Composable get() = MaterialTheme.colorScheme.outlineVariant
    val FolderBadge: Color
        @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val ClassBadge: Color
        @Composable get() = MaterialTheme.colorScheme.primary
    val MethodBadge: Color
        @Composable get() = MaterialTheme.colorScheme.tertiary
    val FieldBadge: Color
        @Composable get() = MaterialTheme.colorScheme.secondary
}

@Composable
private fun dexTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = DexEditorPalette.TextPrimary,
    unfocusedTextColor = DexEditorPalette.TextPrimary,
    focusedBorderColor = DexEditorPalette.AccentBlue,
    unfocusedBorderColor = DexEditorPalette.TextSecondary.copy(alpha = 0.5f),
    focusedLabelColor = DexEditorPalette.AccentBlue,
    unfocusedLabelColor = DexEditorPalette.TextSecondary,
    cursorColor = DexEditorPalette.AccentBlue
)

@Composable
fun DexSearchDialog(
    initialOptions: DexSearchOptions,
    searchHistory: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (DexSearchOptions) -> Unit
) {
    var query by remember { mutableStateOf(initialOptions.query) }
    var path by remember { mutableStateOf(initialOptions.path.ifBlank { "/" }) }
    var showExcludeList by remember { mutableStateOf(initialOptions.excludeList.isNotBlank()) }
    var excludeList by remember { mutableStateOf(initialOptions.excludeList) }
    var searchType by remember { mutableStateOf(initialOptions.type) }
    var subdirs by remember { mutableStateOf(initialOptions.searchSubdirectories) }
    var matchCase by remember { mutableStateOf(initialOptions.matchCase) }
    var regex by remember { mutableStateOf(initialOptions.regex) }
    var exactlyMatch by remember { mutableStateOf(initialOptions.exactlyMatch) }
    var isHex by remember { mutableStateOf(initialOptions.isHex) }

    var showTypeMenu by remember { mutableStateOf(false) }
    var showHistoryMenu by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DexEditorPalette.DialogBg,
            shape = RoundedCornerShape(10.dp),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth().testTag("dex_search_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Search",
                    color = DexEditorPalette.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium
                )
                Box {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Text to find") },
                        singleLine = true,
                        colors = dexTextFieldColors(),
                        trailingIcon = {
                            IconButton(
                                onClick = { if (searchHistory.isNotEmpty()) showHistoryMenu = true },
                                modifier = Modifier.testTag("dex_search_history_btn")
                            ) {
                                Icon(
                                    Icons.Default.History,
                                    contentDescription = "Search history",
                                    tint = DexEditorPalette.TextSecondary
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("dex_search_query_input")
                    )
                    DropdownMenu(
                        expanded = showHistoryMenu,
                        onDismissRequest = { showHistoryMenu = false },
                        containerColor = DexEditorPalette.DialogBg
                    ) {
                        searchHistory.forEach { past ->
                            DropdownMenuItem(
                                text = { Text(past, color = DexEditorPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    query = past
                                    showHistoryMenu = false
                                }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Path", color = DexEditorPalette.TextSecondary, fontSize = 12.sp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showExcludeList = !showExcludeList }
                            .padding(horizontal = 4.dp)
                            .testTag("dex_search_exclude_toggle")
                    ) {
                        Checkbox(
                            checked = showExcludeList,
                            onCheckedChange = { showExcludeList = it },
                            colors = CheckboxDefaults.colors(checkedColor = DexEditorPalette.AccentBlue)
                        )
                        Text("Exclude list", color = DexEditorPalette.AccentBlue, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    placeholder = { Text("/") },
                    singleLine = true,
                    colors = dexTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("dex_search_path_input")
                )
                if (showExcludeList) {
                    OutlinedTextField(
                        value = excludeList,
                        onValueChange = { excludeList = it },
                        label = { Text("Exclude list (comma separated)") },
                        singleLine = true,
                        colors = dexTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("dex_search_exclude_input")
                    )
                }
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { showTypeMenu = true }
                            .padding(horizontal = 4.dp)
                            .testTag("dex_search_type_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Search type", color = DexEditorPalette.TextSecondary, fontSize = 13.sp)
                            Text(searchType.label, color = DexEditorPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose search type", tint = DexEditorPalette.TextSecondary)
                    }
                    DropdownMenu(
                        expanded = showTypeMenu,
                        onDismissRequest = { showTypeMenu = false },
                        containerColor = DexEditorPalette.DialogBg
                    ) {
                        DexSearchType.entries.forEach { t ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        t.label,
                                        color = if (t == searchType) DexEditorPalette.AccentBlue else DexEditorPalette.TextPrimary
                                    )
                                },
                                onClick = {
                                    searchType = t
                                    showTypeMenu = false
                                }
                            )
                        }
                    }
                }
                HorizontalDivider(color = DexEditorPalette.Divider)
                DexDialogCheckbox("Search subdirectories", subdirs) { subdirs = it }
                if (searchType == DexSearchType.INTEGER) {
                    DexDialogCheckbox("Hex", isHex) { isHex = it }
                } else {
                    DexDialogCheckbox("Match case", matchCase) { matchCase = it }
                    DexDialogCheckbox("Regex", regex) { regex = it }
                    DexDialogCheckbox("Exactly match", exactlyMatch) { exactlyMatch = it }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            onConfirm(
                                DexSearchOptions(
                                    query = query,
                                    path = path.ifBlank { "/" },
                                    excludeList = if (showExcludeList) excludeList else "",
                                    type = searchType,
                                    searchSubdirectories = subdirs,
                                    matchCase = matchCase,
                                    regex = regex,
                                    exactlyMatch = exactlyMatch,
                                    isHex = isHex
                                )
                            )
                        },
                        modifier = Modifier.testTag("dex_search_ok_btn")
                    ) {
                        Text("OK", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun DexStringFilterDialog(
    initialFilter: DexFilterOptions,
    onDismiss: () -> Unit,
    onConfirm: (DexFilterOptions) -> Unit
) {
    var query by remember { mutableStateOf(initialFilter.query) }
    var matchCase by remember { mutableStateOf(initialFilter.matchCase) }
    var regex by remember { mutableStateOf(initialFilter.regex) }
    var exactlyMatch by remember { mutableStateOf(initialFilter.exactlyMatch) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DexEditorPalette.DialogBg,
            shape = RoundedCornerShape(6.dp),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth().testTag("dex_filter_dialog")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Filter", color = DexEditorPalette.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Filter text") },
                    singleLine = true,
                    colors = dexTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("dex_filter_query_input")
                )
                DexDialogCheckbox("Match case", matchCase) { matchCase = it }
                DexDialogCheckbox("Regex", regex) { regex = it }
                DexDialogCheckbox("Exactly match", exactlyMatch) { exactlyMatch = it }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { onConfirm(DexFilterOptions(query, matchCase, regex, exactlyMatch)) },
                        modifier = Modifier.testTag("dex_filter_ok_btn")
                    ) {
                        Text("OK", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun DexStringReplaceDialog(
    initialFind: String = "",
    hasProjectWorkspace: Boolean,
    onDismiss: () -> Unit,
    onSearchAndOpenClass: (String) -> Unit,
    onReplaceStrings: (find: String, replace: String, matchCase: Boolean) -> Unit
) {
    var findText by remember(initialFind) { mutableStateOf(initialFind) }
    var replaceText by remember { mutableStateOf("") }
    var matchCase by remember { mutableStateOf(true) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DexEditorPalette.DialogBg,
            shape = RoundedCornerShape(14.dp),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth().testTag("dex_replace_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Replace in current results", color = DexEditorPalette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (hasProjectWorkspace) {
                        "Replaces matching Smali string literals and re-assembles the affected DEX classes inside your project workspace."
                    } else {
                        "Viewing a read-only APK. Use Search to locate references, or import as a Project Workspace (hammer icon) to save replacements."
                    },
                    color = DexEditorPalette.TextSecondary,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = findText,
                    onValueChange = { findText = it },
                    label = { Text("Text to find") },
                    singleLine = true,
                    colors = dexTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("dex_replace_find_input")
                )
                OutlinedTextField(
                    value = replaceText,
                    onValueChange = { replaceText = it },
                    label = { Text("Replace with") },
                    singleLine = true,
                    colors = dexTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("dex_replace_new_input")
                )
                DexDialogCheckbox("Match case", matchCase) { matchCase = it }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        enabled = findText.isNotBlank(),
                        onClick = { onSearchAndOpenClass(findText) }
                    ) {
                        Text("SEARCH", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                    if (hasProjectWorkspace) {
                        TextButton(
                            enabled = findText.isNotBlank(),
                            onClick = { onReplaceStrings(findText, replaceText, matchCase) },
                            modifier = Modifier.testTag("dex_replace_apply_btn")
                        ) {
                            Text("OK", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DexEditStringDialog(
    originalValue: String,
    hasProjectWorkspace: Boolean,
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit,
    onSave: (String) -> Unit
) {
    var editedValue by remember(originalValue) { mutableStateOf(originalValue) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DexEditorPalette.DialogBg,
            shape = RoundedCornerShape(14.dp),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth().testTag("dex_edit_string_dialog")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Edit",
                    color = DexEditorPalette.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = editedValue,
                    onValueChange = { editedValue = it },
                    label = { Text("String value") },
                    minLines = 1,
                    maxLines = 6,
                    colors = dexTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("dex_edit_string_input")
                )
                if (!hasProjectWorkspace) {
                    Text(
                        "Read-only APK session: tap OK to open Import as Project instructions, or SEARCH to inspect every class using this string.",
                        color = DexEditorPalette.TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { onSearch(originalValue) },
                        modifier = Modifier.testTag("dex_edit_string_search_btn")
                    ) {
                        Text("SEARCH", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = { onSave(editedValue) },
                        modifier = Modifier.testTag("dex_edit_string_ok_btn")
                    ) {
                        Text("OK", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun SmaliNavigationDialog(
    classInfo: DexClassInfo,
    methods: List<DexMethodItem>,
    fields: List<DexFieldItem>,
    onDismiss: () -> Unit,
    onJumpToSymbol: (String) -> Unit,
    onOpenSwitchDex: () -> Unit,
    onOpenPreferences: () -> Unit
) {
    var filter by remember { mutableStateOf("") }
    val entries = remember(classInfo, methods, fields, filter) {
        val q = filter.trim()
        buildList {
            if (q.isEmpty() || classInfo.simpleName.contains(q, true)) {
                add(Triple("C", classInfo.simpleName, ".class"))
            }
            fields.filter { q.isEmpty() || it.name.contains(q, true) }.forEach { f ->
                add(Triple("F", "${f.name}: ${f.type}", ".field"))
            }
            methods.filter { q.isEmpty() || it.name.contains(q, true) }.forEach { m ->
                add(Triple("M", "${m.name}(${m.parameters.joinToString(", ")}): ${m.returnType}", ".method"))
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DexEditorPalette.DialogBg,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth().testTag("smali_nav_dialog")
        ) {
            Column(modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Navigation", color = DexEditorPalette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Default.Search, contentDescription = null, tint = DexEditorPalette.TextSecondary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text("Filter symbols…", color = DexEditorPalette.TextSecondary) },
                    singleLine = true,
                    colors = dexTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    items(entries) { (badge, title, token) ->
                        val badgeColor = when (badge) {
                            "C" -> DexEditorPalette.ClassBadge
                            "M" -> DexEditorPalette.MethodBadge
                            else -> DexEditorPalette.FieldBadge
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    onJumpToSymbol(
                                        when (badge) {
                                            "C" -> ".class"
                                            "F" -> title.substringBefore(':')
                                            else -> title.substringBefore('(') + "("
                                        }
                                    )
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(22.dp).clip(CircleShape).background(badgeColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(badge, color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                title,
                                color = DexEditorPalette.TextPrimary,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(token, color = DexEditorPalette.TextSecondary, fontSize = 10.sp)
                        }
                        HorizontalDivider(color = DexEditorPalette.Divider)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onOpenSwitchDex) {
                        Text("SWITCH", color = DexEditorPalette.AccentBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onOpenPreferences) {
                        Text("PREFERENCES", color = DexEditorPalette.AccentBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onDismiss) {
                        Text("CLOSE", color = DexEditorPalette.AccentBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

data class SmaliEditorPrefs(
    val fontSizeSp: Int = 12,
    val softWrap: Boolean = false,
    val readOnly: Boolean = false,
    val smoothMode: Boolean = true,
    val instructionCompletion: Boolean = true
)

@Composable
fun DexPreferencesDialog(
    prefs: SmaliEditorPrefs,
    onDismiss: () -> Unit,
    onUpdate: (SmaliEditorPrefs) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DexEditorPalette.DialogBg,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Editor Preferences", color = DexEditorPalette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Text("Font size: ${prefs.fontSizeSp} sp", color = DexEditorPalette.TextSecondary, fontSize = 13.sp)
                Slider(
                    value = prefs.fontSizeSp.toFloat(),
                    onValueChange = { onUpdate(prefs.copy(fontSizeSp = it.toInt())) },
                    valueRange = 9f..20f
                )
                DexPrefSwitch("Word wrap", prefs.softWrap) { onUpdate(prefs.copy(softWrap = it)) }
                DexPrefSwitch("Read-only mode", prefs.readOnly) { onUpdate(prefs.copy(readOnly = it)) }
                DexPrefSwitch("Smooth mode", prefs.smoothMode) { onUpdate(prefs.copy(smoothMode = it)) }
                DexPrefSwitch("Instruction completion", prefs.instructionCompletion) { onUpdate(prefs.copy(instructionCompletion = it)) }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("CLOSE", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun DexJumpToLineDialog(
    maxLine: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    var lineText by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = DexEditorPalette.DialogBg, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Jump to line (1–$maxLine)", color = DexEditorPalette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                OutlinedTextField(
                    value = lineText,
                    onValueChange = { lineText = it.filter(Char::isDigit) },
                    label = { Text("Line number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = dexTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("CANCEL", color = DexEditorPalette.AccentBlue) }
                    TextButton(onClick = {
                        val n = lineText.toIntOrNull()?.coerceIn(1, maxLine.coerceAtLeast(1)) ?: 1
                        onJump(n)
                    }) { Text("GO", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun DexDialogCheckbox(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = DexEditorPalette.AccentBlue,
                uncheckedColor = DexEditorPalette.TextSecondary,
                checkmarkColor = MaterialTheme.colorScheme.onPrimary
            )
        )
        Spacer(Modifier.width(4.dp))
        Text(label, color = DexEditorPalette.TextPrimary, fontSize = 14.sp)
    }
}

@Composable
private fun DexPrefSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = DexEditorPalette.TextPrimary, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
