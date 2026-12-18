package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.editor.EditorLanguage
import com.niamo.nmanager.editor.EditorTabState
import com.niamo.nmanager.editor.SyntaxHighlighter
import com.niamo.nmanager.editor.TextEditorEngine
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun TextEditorScreen(viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    val tabs by viewModel.editorTabs.collectAsStateWithLifecycle()
    val activeId by viewModel.activeEditorTabId.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val semantic = LocalNManagerColors.current

    val activeTab = tabs.firstOrNull { it.id == activeId } ?: tabs.firstOrNull()

    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var activeMatchIdx by remember { mutableIntStateOf(0) }

    var showGoToLine by remember { mutableStateOf(false) }
    var showEncodingMenu by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var unsavedCloseTab by remember { mutableStateOf<EditorTabState?>(null) }

    BackHandler {
        if (activeTab?.isDirty == true) {
            unsavedCloseTab = activeTab
        } else {
            viewModel.closeViewer()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(semantic.codeBackground)) {
        // Top Editor Toolbar
        Surface(color = semantic.toolbarSurface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (activeTab?.isDirty == true) unsavedCloseTab = activeTab else viewModel.closeViewer()
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }

                if (activeTab != null) {
                    IconButton(
                        onClick = { viewModel.updateEditorTab(TextEditorEngine.undo(activeTab)) },
                        enabled = activeTab.undoStack.isNotEmpty()
                    ) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo") }

                    IconButton(
                        onClick = { viewModel.updateEditorTab(TextEditorEngine.redo(activeTab)) },
                        enabled = activeTab.redoStack.isNotEmpty()
                    ) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo") }

                    IconButton(onClick = { showFindBar = !showFindBar }) {
                        Icon(Icons.Default.FindReplace, contentDescription = "Find and Replace")
                    }

                    IconButton(
                        onClick = { viewModel.saveEditorTab(activeTab) },
                        enabled = !activeTab.isReadOnly,
                        modifier = Modifier.testTag("editor_save_btn")
                    ) { Icon(Icons.Default.Save, contentDescription = "Save") }

                    IconButton(onClick = { showSaveAsDialog = true }) {
                        Icon(Icons.Default.SaveAs, contentDescription = "Save As")
                    }

                    IconButton(onClick = {
                        viewModel.updateEditorTab(activeTab.copy(isReadOnly = !activeTab.isReadOnly))
                    }) {
                        Icon(
                            if (activeTab.isReadOnly) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = "Toggle Read-Only"
                        )
                    }

                    IconButton(onClick = {
                        scope.launch {
                            viewModel.settingsRepo.update { it.copy(editorWordWrap = !it.editorWordWrap) }
                        }
                    }) { Icon(Icons.AutoMirrored.Filled.WrapText, contentDescription = "Word Wrap") }

                    IconButton(onClick = {
                        scope.launch {
                            viewModel.settingsRepo.update { it.copy(editorFontSizeSp = (it.editorFontSizeSp - 1).coerceAtLeast(9)) }
                        }
                    }) { Icon(Icons.Default.ZoomOut, contentDescription = "Decrease font size") }

                    IconButton(onClick = {
                        scope.launch {
                            viewModel.settingsRepo.update { it.copy(editorFontSizeSp = (it.editorFontSizeSp + 1).coerceAtMost(24)) }
                        }
                    }) { Icon(Icons.Default.ZoomIn, contentDescription = "Increase font size") }

                    TextButton(onClick = { showGoToLine = true }) {
                        Text("Ln ${activeTab.activeLine}/${activeTab.totalLines}", fontFamily = JetBrainsMonoFamily)
                    }

                    Box {
                        TextButton(onClick = { showEncodingMenu = true }) {
                            Text(activeTab.encodingName, fontFamily = JetBrainsMonoFamily)
                        }
                        DropdownMenu(expanded = showEncodingMenu, onDismissRequest = { showEncodingMenu = false }) {
                            listOf("UTF-8", "UTF-16LE", "UTF-16BE", "ISO-8859-1", "US-ASCII").forEach { enc ->
                                DropdownMenuItem(
                                    text = { Text(enc) },
                                    onClick = {
                                        showEncodingMenu = false
                                        viewModel.updateEditorTab(activeTab.copy(encodingName = enc, isDirty = true))
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        TextButton(onClick = { showLangMenu = true }) {
                            Text(activeTab.language.label)
                        }
                        DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                            EditorLanguage.entries.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(lang.label) },
                                    onClick = {
                                        showLangMenu = false
                                        viewModel.updateEditorTab(activeTab.copy(language = lang))
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Open Tabs Strip
        if (tabs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(semantic.toolbarSurface.copy(alpha = 0.7f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEach { tab ->
                    val isCurrent = tab.id == activeTab?.id
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.clickable { viewModel.selectEditorTab(tab.id) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                        ) {
                            Text(
                                text = (if (tab.isDirty) "* " else "") + tab.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(onClick = {
                                if (tab.isDirty) unsavedCloseTab = tab else viewModel.closeEditorTab(tab.id)
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Close tab ${tab.title}", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        if (activeTab == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No file open in Code Editor", style = MaterialTheme.typography.titleMedium)
                    Text("Tap any text, XML, JSON, Smali, Kotlin, or script file in File Manager.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { viewModel.closeViewer() }) { Text("Browse Files") }
                }
            }
            return
        }

        // Find / Replace Bar
        var tfv by remember(activeTab.id) { mutableStateOf(TextFieldValue(activeTab.text)) }
        if (tfv.text != activeTab.text) {
            tfv = tfv.copy(text = activeTab.text)
        }

        if (showFindBar) {
            val matches = remember(activeTab.text, findQuery, useRegex) {
                TextEditorEngine.findMatches(activeTab.text, findQuery, useRegex)
            }
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = { findQuery = it; activeMatchIdx = 0 },
                            label = { Text("Find (${matches.size})") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = replaceQuery,
                            onValueChange = { replaceQuery = it },
                            label = { Text("Replace") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Checkbox(checked = useRegex, onCheckedChange = { useRegex = it })
                        Text("Regex", style = MaterialTheme.typography.labelMedium)
                        OutlinedButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    activeMatchIdx = (activeMatchIdx - 1 + matches.size) % matches.size
                                    val r = matches[activeMatchIdx]
                                    tfv = tfv.copy(selection = TextRange(r.first, r.last + 1))
                                }
                            },
                            enabled = matches.isNotEmpty()
                        ) { Text("Prev") }
                        OutlinedButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    activeMatchIdx = (activeMatchIdx + 1) % matches.size
                                    val r = matches[activeMatchIdx]
                                    tfv = tfv.copy(selection = TextRange(r.first, r.last + 1))
                                }
                            },
                            enabled = matches.isNotEmpty()
                        ) { Text("Next") }
                        Button(
                            onClick = {
                                TextEditorEngine.replaceAll(activeTab.text, findQuery, replaceQuery, useRegex)
                                    .onSuccess { (nextText, count) ->
                                        viewModel.updateEditorTab(TextEditorEngine.applyTextChange(activeTab, nextText))
                                        viewModel.showToast("Replaced $count occurrence(s)")
                                    }
                                    .onFailure { viewModel.showToast(it.message ?: "Regex error") }
                            },
                            enabled = !activeTab.isReadOnly && findQuery.isNotEmpty()
                        ) { Text("Replace All") }
                        IconButton(onClick = {
                            tfv = tfv.copy(selection = TextRange(0, tfv.text.length))
                        }) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Editor Surface with synchronized line-number gutter & live Syntax Highlighting VisualTransformation
        val vScroll = rememberScrollState()
        val hScroll = rememberScrollState()
        val fontSizeSp = settings.editorFontSizeSp.sp
        val lineHeightSp = (settings.editorFontSizeSp * 1.45f).sp
        val defaultCodeColor = MaterialTheme.colorScheme.onBackground

        val visualTransformation = remember(activeTab.language, semantic, defaultCodeColor) {
            VisualTransformation { text ->
                val raw = text.text
                val lines = raw.split('\n')
                val built = buildAnnotatedString {
                    lines.forEachIndexed { idx, line ->
                        append(SyntaxHighlighter.highlightLine(line, activeTab.language, semantic, defaultCodeColor))
                        if (idx < lines.lastIndex) append('\n')
                    }
                }
                TransformedText(built, OffsetMapping.Identity)
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(vScroll)
        ) {
            // Line Number Gutter
            val lineCount = activeTab.totalLines.coerceAtLeast(1)
            val gutterText = remember(lineCount) {
                (1..lineCount).joinToString("\n")
            }
            Box(
                modifier = Modifier
                    .background(semantic.codeGutter)
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text(
                    text = gutterText,
                    style = TextStyle(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = fontSizeSp,
                        lineHeight = lineHeightSp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                )
            }

            // Code Canvas
            val editorModifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(if (!settings.editorWordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
                .padding(10.dp)
                .testTag("code_editor_field")

            BasicTextField(
                value = tfv,
                onValueChange = { incoming ->
                    if (activeTab.isReadOnly) return@BasicTextField
                    var adjusted = incoming
                    // Auto-indentation when user inserts a single newline
                    if (incoming.text.length == tfv.text.length + 1 &&
                        incoming.selection.start > 0 &&
                        incoming.text[incoming.selection.start - 1] == '\n'
                    ) {
                        val cursor = incoming.selection.start
                        val prevStart = incoming.text.lastIndexOf('\n', cursor - 2).let { if (it < 0) 0 else it + 1 }
                        val prevLine = incoming.text.substring(prevStart, cursor - 1)
                        val indent = TextEditorEngine.computeAutoIndent(prevLine)
                        if (indent.isNotEmpty()) {
                            val newStr = incoming.text.substring(0, cursor) + indent + incoming.text.substring(cursor)
                            adjusted = TextFieldValue(newStr, TextRange(cursor + indent.length))
                        }
                    }
                    tfv = adjusted
                    val lineAtCursor = adjusted.text.substring(0, adjusted.selection.start.coerceIn(0, adjusted.text.length)).count { it == '\n' } + 1
                    val nextTab = TextEditorEngine.applyTextChange(activeTab, adjusted.text).copy(activeLine = lineAtCursor)
                    viewModel.updateEditorTab(nextTab)
                },
                readOnly = activeTab.isReadOnly,
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = fontSizeSp,
                    lineHeight = lineHeightSp,
                    color = defaultCodeColor
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = visualTransformation,
                modifier = editorModifier
            )
        }
    }

    if (showGoToLine && activeTab != null) {
        var lineInput by remember { mutableStateOf(activeTab.activeLine.toString()) }
        AlertDialog(
            onDismissRequest = { showGoToLine = false },
            title = { Text("Go to Line (1–${activeTab.totalLines})") },
            text = {
                OutlinedTextField(
                    value = lineInput,
                    onValueChange = { lineInput = it.filter(Char::isDigit) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val target = (lineInput.toIntOrNull() ?: 1).coerceIn(1, activeTab.totalLines)
                    viewModel.updateEditorTab(activeTab.copy(activeLine = target))
                    showGoToLine = false
                }) { Text("Jump") }
            },
            dismissButton = { TextButton(onClick = { showGoToLine = false }) { Text("Cancel") } }
        )
    }

    if (showSaveAsDialog && activeTab != null) {
        var targetName by remember { mutableStateOf("copy_${activeTab.title}") }
        AlertDialog(
            onDismissRequest = { showSaveAsDialog = false },
            title = { Text("Save As") },
            text = {
                OutlinedTextField(
                    value = targetName,
                    onValueChange = { targetName = it },
                    label = { Text("File Name in Same Folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val parent = File(activeTab.filePath).parentFile ?: viewModel.fileRepo.appWorkspaceDir
                    viewModel.saveEditorTab(activeTab, File(parent, targetName.trim()))
                    showSaveAsDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSaveAsDialog = false }) { Text("Cancel") } }
        )
    }

    unsavedCloseTab?.let { tab ->
        AlertDialog(
            onDismissRequest = { unsavedCloseTab = null },
            title = { Text("Unsaved Changes") },
            text = { Text("${tab.title} has unsaved edits. Save before closing?") },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveEditorTab(tab)
                    unsavedCloseTab = null
                    viewModel.closeEditorTab(tab.id)
                }) { Text("Save & Close") }
            },
            dismissButton = {
                TextButton(onClick = {
                    unsavedCloseTab = null
                    viewModel.closeEditorTab(tab.id)
                    if (tabs.size <= 1) viewModel.closeViewer()
                }) { Text("Discard") }
            }
        )
    }
}
