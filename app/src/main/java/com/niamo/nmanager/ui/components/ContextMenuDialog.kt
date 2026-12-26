package com.niamo.nmanager.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.niamo.nmanager.settings.LocalNStrings

data class GridMenuAction(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val isDestructive: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/**
 * Clean 2-column 12-option long-press context menu matching the reference screenshot,
 * rendered with active MaterialTheme.colorScheme surfaces and accents.
 */
@Composable
fun TwoColumnActionMenuDialog(
    actions: List<GridMenuAction>,
    onDismiss: () -> Unit,
    headerTitle: String? = null,
    headerSubtitle: String? = null,
    testTag: String = "two_column_context_menu"
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(14.dp),
            tonalElevation = 8.dp,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                if (!headerTitle.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = headerTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!headerSubtitle.isNullOrBlank()) {
                            Text(
                                text = headerSubtitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                val rows = actions.chunked(2)
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        pair.forEach { action ->
                            val tint = when {
                                !action.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                action.isDestructive -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(enabled = action.enabled) {
                                        onDismiss()
                                        action.onClick()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("ctx_action_${action.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = action.label,
                                    tint = when {
                                        !action.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        action.isDestructive -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = action.label,
                                    color = tint,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OpenWithChooserDialog(
    title: String,
    options: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit
) {
    val strings = com.niamo.nmanager.settings.LocalNStrings.current
    var selectedTab by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var showSearch by remember { androidx.compose.runtime.mutableStateOf(false) }
    var query by remember { androidx.compose.runtime.mutableStateOf("") }

    val tabLabels = listOf(strings.tabBuiltIn, strings.tabText, strings.tabImage)

    val filtered = remember(options, selectedTab, query) {
        val byTab = when (selectedTab) {
            1 -> options.filter { (lbl, _) ->
                lbl.contains("text", true) || lbl.contains("hex", true) ||
                    lbl.contains("xml", true) || lbl.contains("script", true) ||
                    lbl.contains("web", true) || lbl.contains("manifest", true) ||
                    lbl.contains("dex", true) || lbl.contains("sql", true) ||
                    lbl.contains("system", true)
            }.ifEmpty { options }
            2 -> options.filter { (lbl, _) ->
                lbl.contains("image", true) || lbl.contains("svg", true) ||
                    lbl.contains("patch", true) || lbl.contains("video", true) ||
                    lbl.contains("media", true) || lbl.contains("font", true) ||
                    lbl.contains("system", true)
            }.ifEmpty { options }
            else -> options
        }
        if (query.isBlank()) byTab
        else byTab.filter { it.first.contains(query.trim(), ignoreCase = true) }
    }

    val badgePalette = remember {
        listOf(
            androidx.compose.ui.graphics.Color(0xFF3B82F6),
            androidx.compose.ui.graphics.Color(0xFF10B981),
            androidx.compose.ui.graphics.Color(0xFFF59E0B),
            androidx.compose.ui.graphics.Color(0xFF8B5CF6),
            androidx.compose.ui.graphics.Color(0xFFEC4899),
            androidx.compose.ui.graphics.Color(0xFF06B6D4),
            androidx.compose.ui.graphics.Color(0xFFEF4444),
            androidx.compose.ui.graphics.Color(0xFF6366F1),
            androidx.compose.ui.graphics.Color(0xFF14B8A6)
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("open_with_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.openWithTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = title,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    androidx.compose.material3.IconButton(
                        onClick = { showSearch = !showSearch },
                        modifier = Modifier.testTag("open_with_search_toggle")
                    ) {
                        androidx.compose.material3.Icon(
                            androidx.compose.material.icons.Icons.Default.Search,
                            contentDescription = strings.search
                        )
                    }
                }

                if (showSearch) {
                    androidx.compose.material3.OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(strings.searchHint, fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("open_with_search_input")
                    )
                }

                androidx.compose.material3.SecondaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                ) {
                    tabLabels.forEachIndexed { idx, lbl ->
                        androidx.compose.material3.Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(lbl, maxLines = 1, fontWeight = FontWeight.Medium) },
                            modifier = Modifier.testTag("open_with_tab_$idx")
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 3-column colorful rounded-square icon grid (MT Manager Screenshot 12 layout)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (filtered.isEmpty()) {
                        Text(
                            text = strings.noResults,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        filtered.chunked(3).forEachIndexed { rowIdx, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEachIndexed { colIdx, (label, handler) ->
                                    val idx = rowIdx * 3 + colIdx
                                    val badgeColor = badgePalette[idx % badgePalette.size]
                                    val monogram = remember(label) {
                                        label.split(' ', '-', '/')
                                            .filter { it.isNotBlank() }
                                            .take(2)
                                            .joinToString("") { it.first().uppercaseChar().toString() }
                                            .ifBlank { "OP" }
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 84.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onDismiss()
                                                handler()
                                            }
                                            .padding(vertical = 8.dp, horizontal = 4.dp)
                                            .testTag("open_with_item_${label.lowercase().replace(' ', '_')}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(badgeColor),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = monogram,
                                                color = androidx.compose.ui.graphics.Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = label,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 11.5.sp,
                                            lineHeight = 14.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(strings.cancel.uppercase(), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
