package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.database.SavedRegexEntity
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import com.niamo.nmanager.utilities.RegexToolkitEngine
import com.niamo.nmanager.utilities.TerminalEngine
import com.niamo.nmanager.utilities.TerminalLine
import kotlinx.coroutines.launch

@Composable
fun RegexToolkitScreen(viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    val saved by viewModel.savedRegexes.collectAsStateWithLifecycle()
    val semantic = LocalNManagerColors.current

    var pattern by remember { mutableStateOf("""L([^;]+);->([^(]+)\(""") }
    var replacement by remember { mutableStateOf("""$1.$2(""") }
    var testText by remember { mutableStateOf("Lcom/niamo/nmanager/MainActivity;->onCreate(Landroid/os/Bundle;)V\nLandroid/util/Log;->d(Ljava/lang/String;)I") }
    var ignoreCase by remember { mutableStateOf(false) }
    var multiline by remember { mutableStateOf(true) }
    var dotAll by remember { mutableStateOf(false) }

    val eval = remember(pattern, testText, replacement, ignoreCase, multiline, dotAll) {
        RegexToolkitEngine.evaluate(pattern, testText, replacement, ignoreCase, multiline, dotAll)
    }

    val highlighted = remember(testText, eval) {
        buildAnnotatedString {
            append(testText)
            eval.matches.forEach { m ->
                if (m.range.first >= 0 && m.range.last < testText.length) {
                    addStyle(
                        SpanStyle(
                            background = semantic.folderCyan.copy(alpha = 0.28f),
                            fontWeight = FontWeight.Bold
                        ),
                        m.range.first,
                        m.range.last + 1
                    )
                }
            }
        }
    }

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(modifier = Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Regex Toolkit", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    if (pattern.isNotBlank()) {
                        scope.launch {
                            viewModel.db.savedRegexDao().insert(
                                SavedRegexEntity(name = pattern.take(28), pattern = pattern, replacement = replacement)
                            )
                            viewModel.showToast("Saved custom regex")
                        }
                    }
                }) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = "Save regex pattern")
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RegexToolkitEngine.builtInPresets.forEach { p ->
                    AssistChip(
                        onClick = { pattern = p.pattern; replacement = p.sampleReplacement },
                        label = { Text(p.title) }
                    )
                }
            }

            OutlinedTextField(
                value = pattern,
                onValueChange = { pattern = it },
                label = { Text("Regular Expression") },
                isError = !eval.isValid,
                supportingText = eval.errorMessage?.let { msg -> { Text(msg) } },
                modifier = Modifier.fillMaxWidth().testTag("regex_pattern_input")
            )

            OutlinedTextField(
                value = replacement,
                onValueChange = { replacement = it },
                label = { Text("Replacement Template") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = ignoreCase, onCheckedChange = { ignoreCase = it })
                Text("IgnoreCase", style = MaterialTheme.typography.bodySmall)
                Checkbox(checked = multiline, onCheckedChange = { multiline = it })
                Text("Multiline", style = MaterialTheme.typography.bodySmall)
                Checkbox(checked = dotAll, onCheckedChange = { dotAll = it })
                Text("DotAll", style = MaterialTheme.typography.bodySmall)
            }

            OutlinedTextField(
                value = testText,
                onValueChange = { testText = it },
                label = { Text("Test Input") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Card {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Live Highlighted Matches (${eval.matches.size})", style = MaterialTheme.typography.titleSmall)
                    Text(highlighted, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                }
            }

            if (eval.matches.isNotEmpty()) {
                Card {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Capture Groups & Replace Preview", style = MaterialTheme.typography.titleSmall)
                        Text(eval.replacedText, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, color = semantic.syntaxString)
                        eval.matches.take(10).forEach { m ->
                            Text("#${m.matchIndex}: '${m.fullMatch}' groups=${m.groups}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (saved.isNotEmpty()) {
                Text("Saved Patterns", style = MaterialTheme.typography.titleSmall)
                saved.forEach { item ->
                    Card(onClick = { pattern = item.pattern; replacement = item.replacement }) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(item.pattern, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { scope.launch { viewModel.db.savedRegexDao().delete(item) } }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete saved regex")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LocalTerminalScreen(viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val semantic = LocalNManagerColors.current

    var cwd by remember { mutableStateOf(viewModel.fileRepo.appWorkspaceDir) }
    var commandInput by remember { mutableStateOf("") }
    val outputLines = remember {
        mutableStateListOf(
            TerminalLine("N Manager Local Terminal (User-space)"),
            TerminalLine("Working directory: ${viewModel.fileRepo.appWorkspaceDir.absolutePath}"),
            TerminalLine("Type 'help' for built-in commands.")
        )
    }
    val history = remember { mutableStateListOf<String>() }

    fun submitCommand() {
        val raw = commandInput.trim()
        if (raw.isEmpty()) return
        commandInput = ""
        history.add(0, raw)
        if (raw == "clear") {
            outputLines.clear()
            return
        }
        outputLines += TerminalLine("$ $raw", isCommand = true)
        scope.launch {
            val (nextDir, lines) = TerminalEngine.executeCommand(raw, cwd)
            cwd = nextDir
            outputLines.addAll(lines)
        }
    }

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize().background(semantic.codeBackground)) {
        Surface(color = semantic.toolbarSurface, tonalElevation = 2.dp) {
            Row(modifier = Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Local Terminal", style = MaterialTheme.typography.titleSmall)
                    Text(cwd.absolutePath, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, maxLines = 1)
                }
                IconButton(onClick = {
                    clipboard.setText(AnnotatedString(outputLines.joinToString("\n") { it.text }))
                    viewModel.showToast("Copied terminal output")
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy output")
                }
                IconButton(onClick = { outputLines.clear() }) {
                    Icon(Icons.Default.ClearAll, contentDescription = "Clear terminal")
                }
            }
        }

        if (history.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                history.take(8).forEach { cmd ->
                    OutlinedButton(onClick = { commandInput = cmd }) {
                        Text(cmd, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(outputLines) { line ->
                Text(
                    text = line.text,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        line.isError -> MaterialTheme.colorScheme.error
                        line.isCommand -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onBackground
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().background(semantic.toolbarSurface).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                placeholder = { Text("Enter command (e.g. ls -l, pwd, sha256 README.md)") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("terminal_input")
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { submitCommand() }, modifier = Modifier.testTag("terminal_run_btn")) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Run command")
            }
        }
    }
}
