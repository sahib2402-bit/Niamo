package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.database.SqliteDatabaseSummary
import com.niamo.nmanager.database.SqliteEditorEngine
import com.niamo.nmanager.database.SqliteQueryResult
import com.niamo.nmanager.database.SqliteTableInfo
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SqliteEditorScreen(dbFile: File, viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<SqliteDatabaseSummary?>(null) }
    var selectedTable by remember { mutableStateOf<SqliteTableInfo?>(null) }
    var queryResult by remember { mutableStateOf<SqliteQueryResult?>(null) }
    var readOnly by remember { mutableStateOf(true) }
    var tabIndex by remember { mutableIntStateOf(0) }
    var searchFilter by remember { mutableStateOf("") }
    var sqlText by remember { mutableStateOf("SELECT name, type FROM sqlite_master;") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var showInsertDialog by remember { mutableStateOf(false) }
    var confirmDestructiveSql by remember { mutableStateOf<String?>(null) }
    var confirmDeleteRowId by remember { mutableStateOf<Long?>(null) }

    fun loadSummary() {
        scope.launch {
            SqliteEditorEngine.inspectDatabase(dbFile, readOnly)
                .onSuccess { s ->
                    summary = s
                    errorMsg = null
                    if (selectedTable == null && s.tables.isNotEmpty()) {
                        selectedTable = s.tables.first()
                    }
                }
                .onFailure { errorMsg = it.message }
        }
    }

    fun loadTableRows(table: SqliteTableInfo, filter: String = searchFilter) {
        scope.launch {
            SqliteEditorEngine.queryTableRows(dbFile, table.name, filter)
                .onSuccess { queryResult = it }
                .onFailure { viewModel.showToast(it.message ?: "Query failed") }
        }
    }

    LaunchedEffect(dbFile.absolutePath, readOnly) { loadSummary() }
    LaunchedEffect(selectedTable?.name, searchFilter) {
        selectedTable?.let { loadTableRows(it, searchFilter) }
    }

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(dbFile.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    summary?.let {
                        Text(
                            "SQLite v${it.version} • ${it.tables.size} tables • ${FileManagerRepository.formatSize(it.fileSizeBytes)}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                IconButton(onClick = {
                    readOnly = !readOnly
                    viewModel.showToast(if (readOnly) "Read-Only enabled" else "Write mode enabled")
                }) {
                    Icon(if (readOnly) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = "Toggle read-only")
                }
                IconButton(onClick = {
                    scope.launch {
                        val backup = File(viewModel.fileRepo.appWorkspaceDir, "${dbFile.nameWithoutExtension}_backup_${System.currentTimeMillis()}.db")
                        SqliteEditorEngine.backupDatabase(dbFile, backup)
                            .onSuccess { viewModel.showToast("Backup saved: ${it.name}") }
                            .onFailure { viewModel.showToast("Backup failed: ${it.message}") }
                    }
                }) {
                    Icon(Icons.Default.Backup, contentDescription = "Backup database")
                }
                IconButton(onClick = {
                    queryResult?.let { res ->
                        val csv = SqliteEditorEngine.exportToCsv(res)
                        val out = File(viewModel.fileRepo.appWorkspaceDir, "${dbFile.nameWithoutExtension}_export.csv")
                        out.writeText(csv)
                        viewModel.showToast("Exported CSV to Workspace: ${out.name}")
                    }
                }) {
                    Icon(Icons.Default.Download, contentDescription = "Export CSV")
                }
            }
        }

        errorMsg?.let { err ->
            Text(err, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }

        val tables = summary?.tables ?: emptyList()
        if (tables.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tables.forEach { t ->
                    FilterChip(
                        selected = selectedTable?.name == t.name,
                        onClick = { selectedTable = t },
                        label = { Text("${t.name} (${t.rowCount})") }
                    )
                }
            }
        }

        TabRow(selectedTabIndex = tabIndex) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Rows") }, modifier = Modifier.testTag("sqlite_rows_tab"))
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Schema") }, modifier = Modifier.testTag("sqlite_schema_tab"))
            Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("SQL Query") }, modifier = Modifier.testTag("sqlite_sql_tab"))
        }

        when (tabIndex) {
            0 -> {
                Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = searchFilter,
                            onValueChange = { searchFilter = it },
                            label = { Text("Filter rows…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        if (!readOnly && selectedTable != null) {
                            IconButton(onClick = { showInsertDialog = true }) {
                                Icon(Icons.Default.Add, contentDescription = "Insert row")
                            }
                        }
                    }

                    val res = queryResult
                    if (res != null) {
                        LazyColumn(
                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant).padding(6.dp)
                                ) {
                                    res.columns.forEach { col ->
                                        Text(
                                            col,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.width(130.dp).padding(horizontal = 4.dp)
                                        )
                                    }
                                    if (!readOnly) Text("Action", modifier = Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            items(res.rows) { row ->
                                Row(
                                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    row.forEach { cell ->
                                        Text(
                                            cell ?: "NULL",
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            modifier = Modifier.width(130.dp).padding(horizontal = 4.dp)
                                        )
                                    }
                                    if (!readOnly && res.columns.firstOrNull() == "_rowid_") {
                                        val rowId = row.firstOrNull()?.toLongOrNull()
                                        if (rowId != null) {
                                            IconButton(onClick = { confirmDeleteRowId = rowId }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete row $rowId", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }
            }

            1 -> {
                val tbl = selectedTable
                if (tbl != null) {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Card {
                                Text(
                                    tbl.sql.ifBlank { "No DDL SQL available" },
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.fillMaxWidth().padding(12.dp)
                                )
                            }
                        }
                        items(tbl.columns) { col ->
                            Card {
                                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column {
                                        Text(col.name, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                        Text("${col.type} ${if (col.notNull) "NOT NULL" else ""} ${if (col.isPrimaryKey) "PRIMARY KEY" else ""}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    col.defaultValue?.let { Text("DEFAULT $it", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sqlText,
                        onValueChange = { sqlText = it },
                        label = { Text("SQL Statement") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("sql_query_input")
                    )
                    Button(
                        onClick = {
                            val upper = sqlText.trim().uppercase()
                            val isDestructive = upper.startsWith("DELETE") || upper.startsWith("DROP") || upper.startsWith("UPDATE") || upper.startsWith("ALTER")
                            if (isDestructive) {
                                confirmDestructiveSql = sqlText
                            } else {
                                scope.launch {
                                    SqliteEditorEngine.executeSql(dbFile, sqlText, readOnly)
                                        .onSuccess {
                                            queryResult = it
                                            viewModel.showToast(it.message)
                                            if (it.columns.isNotEmpty()) tabIndex = 0
                                            loadSummary()
                                        }
                                        .onFailure { viewModel.showToast(it.message ?: "SQL error") }
                                }
                            }
                        },
                        modifier = Modifier.testTag("execute_sql_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Run SQL")
                    }
                }
            }
        }
    }

    if (showInsertDialog && selectedTable != null) {
        val cols = selectedTable!!.columns.filterNot { it.isPrimaryKey && it.type.equals("INTEGER", true) }
        val inputs = remember(selectedTable!!.name) { mutableStateMapOf<String, String>() }
        AlertDialog(
            onDismissRequest = { showInsertDialog = false },
            title = { Text("Insert into ${selectedTable!!.name}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cols.forEach { c ->
                        OutlinedTextField(
                            value = inputs[c.name] ?: "",
                            onValueChange = { inputs[c.name] = it },
                            label = { Text("${c.name} (${c.type})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        SqliteEditorEngine.insertRow(dbFile, selectedTable!!.name, inputs.toMap())
                            .onSuccess {
                                viewModel.showToast("Inserted rowid=$it")
                                showInsertDialog = false
                                loadSummary()
                                loadTableRows(selectedTable!!)
                            }
                            .onFailure { viewModel.showToast(it.message ?: "Insert failed") }
                    }
                }) { Text("Insert") }
            },
            dismissButton = { TextButton(onClick = { showInsertDialog = false }) { Text("Cancel") } }
        )
    }

    confirmDestructiveSql?.let { sql ->
        AlertDialog(
            onDismissRequest = { confirmDestructiveSql = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Confirm Destructive SQL") },
            text = { Text("You are about to modify or delete database records:\n\n$sql") },
            confirmButton = {
                Button(onClick = {
                    confirmDestructiveSql = null
                    scope.launch {
                        SqliteEditorEngine.executeSql(dbFile, sql, readOnly)
                            .onSuccess {
                                viewModel.showToast(it.message)
                                loadSummary()
                                selectedTable?.let { tbl -> loadTableRows(tbl) }
                            }
                            .onFailure { viewModel.showToast(it.message ?: "SQL failed") }
                    }
                }) { Text("Execute") }
            },
            dismissButton = { TextButton(onClick = { confirmDestructiveSql = null }) { Text("Cancel") } }
        )
    }

    confirmDeleteRowId?.let { rowId ->
        AlertDialog(
            onDismissRequest = { confirmDeleteRowId = null },
            title = { Text("Delete Row #$rowId?") },
            text = { Text("Remove this record from ${selectedTable?.name}?") },
            confirmButton = {
                Button(onClick = {
                    val tbl = selectedTable
                    confirmDeleteRowId = null
                    if (tbl != null) {
                        scope.launch {
                            SqliteEditorEngine.deleteRowByRowId(dbFile, tbl.name, rowId)
                                .onSuccess {
                                    viewModel.showToast("Deleted row")
                                    loadSummary()
                                    loadTableRows(tbl)
                                }
                                .onFailure { viewModel.showToast(it.message ?: "Delete failed") }
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteRowId = null }) { Text("Cancel") } }
        )
    }
}
