package com.niamo.nmanager.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.settings.LocalNStrings
import com.niamo.nmanager.settings.NLanguageOption
import com.niamo.nmanager.settings.NLocalization
import com.niamo.nmanager.settings.TranslationCoverage

@Composable
fun LanguageManagerDialog(
    currentLanguageCode: String,
    onDismiss: () -> Unit,
    onSelect: (NLanguageOption) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(0) } // 0=All, 1=Complete/Core, 2=RTL
    var previewCode by remember { mutableStateOf(currentLanguageCode) }

    val filtered = remember(query, filterMode) {
        NLocalization.supportedLanguages.filter { lang ->
            val modeOk = when (filterMode) {
                1 -> lang.coverage != TranslationCoverage.ENGLISH_FALLBACK
                2 -> lang.isRtl
                else -> true
            }
            val qOk = query.isBlank() ||
                lang.englishName.contains(query, true) ||
                lang.nativeName.contains(query, true) ||
                lang.code.contains(query, true)
            modeOk && qOk
        }
    }

    val strings = LocalNStrings.current
    val previewStrings = remember(previewCode) { NLocalization.stringsFor(previewCode) }
    val previewOpt = remember(previewCode) { NLocalization.optionFor(previewCode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.languageManagerTitle} (${NLocalization.supportedLanguages.size})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text(strings.searchLanguageHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("lang_manager_search")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = filterMode == 0, onClick = { filterMode = 0 }, label = { Text("${strings.all} (${NLocalization.supportedLanguages.size})", fontSize = 11.sp) })
                    FilterChip(selected = filterMode == 1, onClick = { filterMode = 1 }, label = { Text(strings.translated, fontSize = 11.sp) })
                    FilterChip(selected = filterMode == 2, onClick = { filterMode = 2 }, label = { Text("RTL", fontSize = 11.sp) })
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Preview: ${previewOpt.nativeName} (${previewOpt.code.uppercase()})${if (previewOpt.isRtl) " • RTL" else ""} • ${previewOpt.coverage.badge}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${previewStrings.files}  •  ${previewStrings.tools}  •  ${previewStrings.settings}  •  ${previewStrings.search}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.code }) { lang ->
                        val selected = lang.code.equals(currentLanguageCode, ignoreCase = true)
                        val previewing = lang.code.equals(previewCode, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (previewing || selected) 1.5.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    previewCode = lang.code
                                    onSelect(lang)
                                }
                                .testTag("lang_opt_${lang.code}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${lang.nativeName}  (${lang.code.uppercase()})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        "${lang.englishName}${if (lang.isRtl) " • RTL" else ""} • ${lang.coverage.badge}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.done) }
        }
    )
}
