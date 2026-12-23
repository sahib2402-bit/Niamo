package com.niamo.nmanager.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.niamo.nmanager.dex.DexClassInfo
import com.niamo.nmanager.dex.DexEditorTreeBuilder
import com.niamo.nmanager.dex.DexFieldItem
import com.niamo.nmanager.dex.DexMethodItem
import com.niamo.nmanager.dex.DexSmaliEngine
import com.niamo.nmanager.editor.EditorLanguage
import com.niamo.nmanager.editor.SyntaxHighlighter
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.launch

private val QUICK_SYMBOLS = listOf("->", "/", "+", "-", "*", "=", "<", ">", "\"", "'", ";", "|", "\\", "_")
private val SMALI_SNIPPETS = listOf(
    "True" to "const/4 v0, 0x1\nreturn v0",
    "False" to "const/4 v0, 0x0\nreturn v0",
    "Const Wide Time" to "const-wide/32 v0, 0x0",
    "Iput Boolean" to "const/4 v0, 0x1\niput-boolean v0, p0, Lpkg/Class;->flag:Z"
)
private val SMALI_COMPLETIONS = listOf(
    "const-string", "const/4", "const/16", "invoke-virtual", "invoke-direct",
    "invoke-static", "invoke-interface", "return-void", "return-object",
    "if-eqz", "if-nez", "iget-object", "iput-object", "sget-object", "sput-object",
    "new-instance", "check-cast", "move-result-object"
)

@Composable
fun SmaliEditorView(
    classInfo: DexClassInfo,
    initialSmali: String,
    methods: List<DexMethodItem>,
    fields: List<DexFieldItem>,
    canAssembleToProject: Boolean,
    assembling: Boolean,
    prefs: SmaliEditorPrefs,
    protectedDisplayMode: Boolean = false,
    onUpdatePrefs: (SmaliEditorPrefs) -> Unit,
    onOpenDrawer: () -> Unit,
    onClose: () -> Unit,
    onAssembleSave: (String) -> Unit,
    onExportSmali: (String) -> Unit,
    onOpenSwitchDex: () -> Unit,
    onToast: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var fieldValue by remember(classInfo.dexName, classInfo.descriptor, initialSmali) {
        mutableStateOf(TextFieldValue(initialSmali))
    }
    var editMode by remember { mutableStateOf(false) }
    var dirty by remember { mutableStateOf(false) }

    val undoStack = remember(classInfo.descriptor) { mutableStateListOf<String>() }
    val redoStack = remember(classInfo.descriptor) { mutableStateListOf<String>() }
    val posHistory = remember(classInfo.descriptor) { mutableStateListOf(0) }
    var posHistoryIndex by remember(classInfo.descriptor) { mutableIntStateOf(0) }

    var showOverflow by remember { mutableStateOf(false) }
    var showNavDialog by remember { mutableStateOf(false) }
    var showPrefsDialog by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var showInlineSearch by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var showJavaSummary by remember { mutableStateOf(false) }
    var showOpcodeQuery by remember { mutableStateOf(false) }
    var opcodeInput by remember { mutableStateOf("") }

    var showSymbolsInsteadOfSnippets by remember { mutableStateOf(false) }
    var maskRevealed by remember(classInfo.descriptor, protectedDisplayMode) { mutableStateOf(!protectedDisplayMode) }
    var showRevealConfirm by remember { mutableStateOf(false) }

    val readListState = rememberLazyListState()
    var cachedLines by remember(classInfo.dexName, classInfo.descriptor, initialSmali) {
        mutableStateOf(initialSmali.split('\n'))
    }
    val lineCount = remember(fieldValue.text) {
        com.niamo.nmanager.editor.AsyncSyntaxHighlighter.countLines(fieldValue.text)
    }
    val (cursorLine, cursorCol) = remember(fieldValue.text, fieldValue.selection.start) {
        com.niamo.nmanager.editor.AsyncSyntaxHighlighter.computeCursorLineCol(fieldValue.text, fieldValue.selection.start)
    }
    val selLen = (fieldValue.selection.end - fieldValue.selection.start).let { if (it < 0) -it else it }
    var methodRange by remember(classInfo.descriptor) {
        mutableStateOf(DexEditorTreeBuilder.detectCurrentMethod(cachedLines, cursorLine))
    }
    var lastEditTimestampMs by remember(classInfo.descriptor) { mutableStateOf(0L) }

    // Keep cachedLines and methodRange updated off the typing hot path
    LaunchedEffect(fieldValue.text, editMode) {
        if (!editMode) {
            cachedLines = fieldValue.text.split('\n')
        } else {
            kotlinx.coroutines.delay(260L)
            cachedLines = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                fieldValue.text.split('\n')
            }
        }
        methodRange = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            DexEditorTreeBuilder.detectCurrentMethod(cachedLines, cursorLine)
        }
    }
    LaunchedEffect(cursorLine) {
        if (cachedLines.isNotEmpty()) {
            methodRange = DexEditorTreeBuilder.detectCurrentMethod(cachedLines, cursorLine)
        }
    }

    val isDisassemblyError = initialSmali.startsWith("Disassembly error:")

    val currentWord = remember(fieldValue.text, fieldValue.selection.start, editMode, prefs.instructionCompletion) {
        if (!editMode || !prefs.instructionCompletion) ""
        else {
            val pos = fieldValue.selection.start.coerceIn(0, fieldValue.text.length)
            val start = (pos - 32).coerceAtLeast(0)
            var idx = pos - 1
            while (idx >= start) {
                val c = fieldValue.text[idx]
                if (!c.isLetterOrDigit() && c != '-' && c != '/') break
                idx--
            }
            fieldValue.text.substring(idx + 1, pos)
        }
    }
    val completionHints = remember(currentWord, editMode, prefs.instructionCompletion) {
        if (!editMode || !prefs.instructionCompletion || currentWord.length < 2) emptyList()
        else SMALI_COMPLETIONS.filter { it.startsWith(currentWord, true) && it != currentWord }.take(5)
    }

    val textPrimaryColor = DexEditorPalette.TextPrimary
    val highlightTransformation = com.niamo.nmanager.editor.rememberAsyncHighlightTransformation(
        text = fieldValue.text,
        language = EditorLanguage.SMALI,
        semantic = semantic,
        defaultColor = textPrimaryColor,
        focusOffset = fieldValue.selection.start,
        enabled = !prefs.smoothMode || fieldValue.text.length <= 24_000,
        debounceMs = 130L
    )

    fun applyTextChange(next: TextFieldValue) {
        if (next.text != fieldValue.text) {
            val now = System.currentTimeMillis()
            val lengthDelta = kotlin.math.abs(next.text.length - fieldValue.text.length)
            // Coalesce rapid single-character edits into one undo snapshot for instant typing & lower RAM
            if (undoStack.isEmpty() || now - lastEditTimestampMs > 600L || lengthDelta > 8 || next.text.endsWith('\n')) {
                if (undoStack.size >= 24) undoStack.removeAt(0)
                undoStack.add(fieldValue.text)
                redoStack.clear()
            }
            lastEditTimestampMs = now
            dirty = true
        }
        fieldValue = next
    }

    fun insertSnippet(snippet: String) {
        if (prefs.readOnly) {
            onToast("Read-only mode is enabled.")
            return
        }
        if (!editMode) editMode = true
        val start = fieldValue.selection.start.coerceIn(0, fieldValue.text.length)
        val end = fieldValue.selection.end.coerceIn(0, fieldValue.text.length)
        val updated = fieldValue.text.replaceRange(start, end, snippet)
        lastEditTimestampMs = 0L // Force snapshot before snippet insert
        applyTextChange(TextFieldValue(updated, TextRange(start + snippet.length)))
    }

    fun recordAndJumpToLine(lineZeroBased: Int) {
        val activeLines = if (cachedLines.isNotEmpty()) cachedLines else fieldValue.text.split('\n')
        val clamped = lineZeroBased.coerceIn(0, (activeLines.size - 1).coerceAtLeast(0))
        if (posHistoryIndex < posHistory.lastIndex) {
            posHistory.subList(posHistoryIndex + 1, posHistory.size).clear()
        }
        posHistory.add(clamped)
        posHistoryIndex = posHistory.lastIndex
        scope.launch { readListState.animateScrollToItem(clamped) }
        var offset = 0
        for (i in 0 until clamped) offset += activeLines[i].length + 1
        fieldValue = fieldValue.copy(selection = TextRange(offset.coerceIn(0, fieldValue.text.length)))
    }

    Column(modifier = Modifier.fillMaxSize().background(DexEditorPalette.ContentBg)) {
        // Top Smali Editor Toolbar
        Surface(color = DexEditorPalette.TopBar) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Default.Menu, contentDescription = "Open project drawer", tint = DexEditorPalette.TextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (dirty) "* ${classInfo.simpleName}" else classInfo.simpleName,
                        color = DexEditorPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$cursorLine:$cursorCol   # ${classInfo.dexName}",
                        color = DexEditorPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = JetBrainsMonoFamily,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = { showNavDialog = true },
                    modifier = Modifier.testTag("smali_nav_compass_btn")
                ) {
                    Icon(Icons.Default.Explore, contentDescription = "Symbol navigation", tint = DexEditorPalette.TextPrimary)
                }
                IconButton(
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        val prev = undoStack.removeAt(undoStack.lastIndex)
                        redoStack.add(fieldValue.text)
                        fieldValue = TextFieldValue(prev)
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (undoStack.isNotEmpty()) DexEditorPalette.TextPrimary else DexEditorPalette.TextSecondary.copy(alpha = 0.4f)
                    )
                }
                IconButton(
                    enabled = redoStack.isNotEmpty(),
                    onClick = {
                        val next = redoStack.removeAt(redoStack.lastIndex)
                        undoStack.add(fieldValue.text)
                        fieldValue = TextFieldValue(next)
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo",
                        tint = if (redoStack.isNotEmpty()) DexEditorPalette.TextPrimary else DexEditorPalette.TextSecondary.copy(alpha = 0.4f)
                    )
                }
                IconButton(
                    enabled = !assembling && !prefs.readOnly,
                    onClick = {
                        if (canAssembleToProject) {
                            onAssembleSave(fieldValue.text)
                            dirty = false
                        } else {
                            onExportSmali(fieldValue.text)
                            dirty = false
                        }
                    },
                    modifier = Modifier.testTag("smali_save_btn")
                ) {
                    Icon(Icons.Default.Save, contentDescription = "Save Smali", tint = if (dirty) DexEditorPalette.AccentBlue else DexEditorPalette.TextPrimary)
                }
                IconButton(
                    onClick = {
                        if (prefs.readOnly) onToast("Disable Read-only mode in menu to edit.")
                        else editMode = !editMode
                    },
                    modifier = Modifier.testTag("smali_toggle_edit_btn")
                ) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Toggle edit mode",
                        tint = if (editMode) DexEditorPalette.AccentBlue else DexEditorPalette.TextPrimary
                    )
                }
                Box {
                    IconButton(onClick = { showOverflow = true }, modifier = Modifier.testTag("smali_overflow_btn")) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More Smali actions", tint = DexEditorPalette.TextPrimary)
                    }
                    DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false },
                        containerColor = DexEditorPalette.DialogBg
                    ) {
                        val itemColor = DexEditorPalette.TextPrimary
                        DropdownMenuItem(text = { Text("Search", color = itemColor) }, onClick = { showOverflow = false; showInlineSearch = !showInlineSearch })
                        DropdownMenuItem(text = { Text("Smali to Java", color = itemColor) }, onClick = { showOverflow = false; showJavaSummary = true })
                        DropdownMenuItem(text = { Text("Instruction query", color = itemColor) }, onClick = { showOverflow = false; showOpcodeQuery = true })
                        DropdownMenuItem(
                            text = { Text("Previous position", color = itemColor) },
                            onClick = {
                                showOverflow = false
                                if (posHistoryIndex > 0) {
                                    posHistoryIndex--
                                    scope.launch { readListState.animateScrollToItem(posHistory[posHistoryIndex]) }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Next position", color = itemColor) },
                            onClick = {
                                showOverflow = false
                                if (posHistoryIndex < posHistory.lastIndex) {
                                    posHistoryIndex++
                                    scope.launch { readListState.animateScrollToItem(posHistory[posHistoryIndex]) }
                                }
                            }
                        )
                        DropdownMenuItem(text = { Text("Jump to line", color = itemColor) }, onClick = { showOverflow = false; showJumpDialog = true })
                        HorizontalDivider(color = DexEditorPalette.Divider)
                        DropdownMenuItem(
                            text = { Text("${if (prefs.softWrap) "✓ " else ""}Word wrap", color = itemColor) },
                            onClick = { showOverflow = false; onUpdatePrefs(prefs.copy(softWrap = !prefs.softWrap)) }
                        )
                        DropdownMenuItem(
                            text = { Text("${if (prefs.readOnly) "✓ " else ""}Read-only mode", color = itemColor) },
                            onClick = {
                                showOverflow = false
                                val next = !prefs.readOnly
                                onUpdatePrefs(prefs.copy(readOnly = next))
                                if (next) editMode = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("${if (prefs.smoothMode) "✓ " else ""}Smooth mode", color = itemColor) },
                            onClick = { showOverflow = false; onUpdatePrefs(prefs.copy(smoothMode = !prefs.smoothMode)) }
                        )
                        DropdownMenuItem(
                            text = { Text("${if (prefs.instructionCompletion) "✓ " else ""}Instruction completion", color = itemColor) },
                            onClick = { showOverflow = false; onUpdatePrefs(prefs.copy(instructionCompletion = !prefs.instructionCompletion)) }
                        )
                        HorizontalDivider(color = DexEditorPalette.Divider)
                        DropdownMenuItem(text = { Text("Export", color = itemColor) }, onClick = { showOverflow = false; onExportSmali(fieldValue.text) })
                        DropdownMenuItem(text = { Text("Preferences", color = itemColor) }, onClick = { showOverflow = false; showPrefsDialog = true })
                        DropdownMenuItem(text = { Text("Close", color = itemColor) }, onClick = { showOverflow = false; onClose() })
                    }
                }
            }
        }

        if (showInlineSearch) {
            Surface(color = DexEditorPalette.TabBar, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = DexEditorPalette.TextSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    BasicTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        singleLine = true,
                        textStyle = TextStyle(color = DexEditorPalette.TextPrimary, fontFamily = JetBrainsMonoFamily, fontSize = 13.sp),
                        cursorBrush = SolidColor(DexEditorPalette.AccentBlue),
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp)
                    )
                    TextButton(onClick = {
                        val active = if (cachedLines.isNotEmpty()) cachedLines else fieldValue.text.split('\n')
                        val idx = active.indexOfFirst { it.contains(searchText, ignoreCase = true) }
                        if (idx >= 0) recordAndJumpToLine(idx) else onToast("No match found in class.")
                    }) { Text("FIND", color = DexEditorPalette.AccentBlue, fontSize = 12.sp) }
                    IconButton(onClick = { showInlineSearch = false }) {
                        Icon(Icons.Default.Close, contentDescription = "Close search", tint = DexEditorPalette.TextSecondary)
                    }
                }
            }
        }

        // Sub-header bar matching reference screenshot: ClassName | line:col (sel) | [start - end] : method()
        Surface(color = DexEditorPalette.SectionHeaderBg, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = classInfo.simpleName,
                    color = DexEditorPalette.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(0.36f)
                )
                val rangeText = methodRange?.let { "[${it.startLine} - ${it.endLine}] : ${it.name}" } ?: classInfo.dexName
                Text(
                    text = "$cursorLine:$cursorCol ($selLen) | $rangeText",
                    color = DexEditorPalette.TextSecondary,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(color = DexEditorPalette.Divider)

        if (isDisassemblyError) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Error occurred while disassembling class",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Text(
                        initialSmali.removePrefix("Disassembly error:").trim(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Main Code Area
        val lineFont = prefs.fontSizeSp.sp
        if (!maskRevealed) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(DexEditorPalette.ContentBg)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                        Text(
                            "Code Content Protected",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Viewer-only display mask is enabled for this session. Note: this does NOT encrypt DEX bytecode files on disk.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { showRevealConfirm = true },
                            modifier = Modifier.testTag("smali_reveal_protected_btn")
                        ) {
                            Text("Reveal Smali Code")
                        }
                    }
                }
            }
            if (showRevealConfirm) {
                AlertDialog(
                    onDismissRequest = { showRevealConfirm = false },
                    title = { Text("Reveal Protected View?") },
                    text = {
                        Text("Temporarily unmask '${classInfo.simpleName}' in the viewer? This only changes the screen display and does not alter the file on disk.")
                    },
                    confirmButton = {
                        Button(onClick = {
                            maskRevealed = true
                            showRevealConfirm = false
                        }) { Text("Reveal") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showRevealConfirm = false }) { Text("Cancel") }
                    }
                )
            }
        } else if (editMode && !prefs.readOnly) {
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(DexEditorPalette.ContentBg)
                    .verticalScroll(vScroll)
                    .then(if (prefs.softWrap) Modifier else Modifier.horizontalScroll(hScroll))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { applyTextChange(it) },
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = lineFont,
                        lineHeight = (prefs.fontSizeSp + 5).sp,
                        color = DexEditorPalette.TextPrimary
                    ),
                    cursorBrush = SolidColor(DexEditorPalette.AccentBlue),
                    visualTransformation = highlightTransformation,
                    modifier = Modifier.fillMaxWidth().testTag("smali_code_editor")
                )
            }
        } else {
            val hScroll = rememberScrollState()
            LazyColumn(
                state = readListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(DexEditorPalette.ContentBg)
                    .then(if (prefs.softWrap) Modifier else Modifier.horizontalScroll(hScroll))
                    .padding(vertical = 6.dp)
            ) {
                itemsIndexed(cachedLines, key = { index, _ -> index }) { idx, lineText ->
                    val highlighted = remember(lineText, semantic, textPrimaryColor) {
                        SyntaxHighlighter.highlightLine(lineText, EditorLanguage.SMALI, semantic, textPrimaryColor)
                    }
                    val isActiveLine = idx + 1 == cursorLine
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isActiveLine) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else Color.Transparent
                            )
                            .clickable {
                                if (!prefs.readOnly) {
                                    editMode = true
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "${(idx + 1).toString().padStart(4)} ",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = (prefs.fontSizeSp - 1).coerceAtLeast(9).sp,
                            color = if (isActiveLine) DexEditorPalette.AccentBlue else DexEditorPalette.TextSecondary.copy(alpha = 0.65f)
                        )
                        Text(
                            text = if (prefs.softWrap && lineText.length > 72) AnnotatedString.Builder(highlighted).apply { append(" ↵") }.toAnnotatedString() else highlighted,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = lineFont,
                            lineHeight = (prefs.fontSizeSp + 5).sp,
                            softWrap = prefs.softWrap
                        )
                    }
                }
            }
        }

        // Optional Opcode Completion Suggestions
        if (completionHints.isNotEmpty()) {
            Surface(color = DexEditorPalette.TabBar, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    completionHints.forEach { hint ->
                        Surface(
                            color = DexEditorPalette.SectionHeaderBg,
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.clickable {
                                val remaining = hint.removePrefix(currentWord)
                                insertSnippet(remaining)
                            }
                        ) {
                            Text(
                                hint,
                                color = DexEditorPalette.AccentBlue,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = DexEditorPalette.Divider)
        // Bottom Smali Quick-Snippet / Symbol Bar (matching reference screenshot)
        Surface(color = DexEditorPalette.TopBar, modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable { showSymbolsInsteadOfSnippets = !showSymbolsInsteadOfSnippets }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (showSymbolsInsteadOfSnippets) "SNIP" else "SYM",
                        color = DexEditorPalette.AccentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (showSymbolsInsteadOfSnippets) {
                    QUICK_SYMBOLS.forEach { sym ->
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable { insertSnippet(sym) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = sym,
                                color = DexEditorPalette.TextPrimary,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    SMALI_SNIPPETS.forEach { (label, snippet) ->
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { insertSnippet(snippet) }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = DexEditorPalette.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNavDialog) {
        SmaliNavigationDialog(
            classInfo = classInfo,
            methods = methods,
            fields = fields,
            onDismiss = { showNavDialog = false },
            onJumpToSymbol = { token ->
                showNavDialog = false
                val active = if (cachedLines.isNotEmpty()) cachedLines else fieldValue.text.split('\n')
                val idx = active.indexOfFirst { it.contains(token) }
                if (idx >= 0) recordAndJumpToLine(idx)
            },
            onOpenSwitchDex = {
                showNavDialog = false
                onOpenSwitchDex()
            },
            onOpenPreferences = {
                showNavDialog = false
                showPrefsDialog = true
            }
        )
    }

    if (showPrefsDialog) {
        DexPreferencesDialog(
            prefs = prefs,
            onDismiss = { showPrefsDialog = false },
            onUpdate = onUpdatePrefs
        )
    }

    if (showJumpDialog) {
        DexJumpToLineDialog(
            maxLine = lineCount.coerceAtLeast(1),
            onDismiss = { showJumpDialog = false },
            onJump = { lineNum ->
                showJumpDialog = false
                recordAndJumpToLine(lineNum - 1)
            }
        )
    }

    if (showJavaSummary) {
        val summary = remember(classInfo, methods, fields) {
            DexSmaliEngine.buildSmaliToJavaSummary(classInfo, methods, fields)
        }
        Dialog(onDismissRequest = { showJavaSummary = false }) {
            Surface(color = DexEditorPalette.DialogBg, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Smali to Java (Summary)", color = DexEditorPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .background(DexEditorPalette.ContentBg, RoundedCornerShape(4.dp))
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(summary, color = DexEditorPalette.TextPrimary, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showJavaSummary = false }) {
                            Text("CLOSE", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (showOpcodeQuery) {
        val refText = remember(opcodeInput) { DexSmaliEngine.lookupOpcodeReference(opcodeInput) }
        Dialog(onDismissRequest = { showOpcodeQuery = false }) {
            Surface(color = DexEditorPalette.DialogBg, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Instruction Query", color = DexEditorPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    OutlinedTextField(
                        value = opcodeInput,
                        onValueChange = { opcodeInput = it },
                        label = { Text("Dalvik opcode (e.g. invoke-virtual)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                            .background(DexEditorPalette.ContentBg, RoundedCornerShape(4.dp))
                            .padding(10.dp)
                    ) {
                        Text(refText, color = DexEditorPalette.TextPrimary, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showOpcodeQuery = false }) {
                            Text("CLOSE", color = DexEditorPalette.AccentBlue, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
