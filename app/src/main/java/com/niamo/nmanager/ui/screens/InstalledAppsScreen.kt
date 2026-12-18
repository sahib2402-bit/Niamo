package com.niamo.nmanager.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.apk.AppFilterMode
import com.niamo.nmanager.apk.AppSortMode
import com.niamo.nmanager.apk.InstalledAppInfo
import com.niamo.nmanager.apk.InstalledAppsEngine
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.MtApkMetadataDialog
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun InstalledAppsScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var filterMode by remember { mutableStateOf(AppFilterMode.USER) }
    var sortMode by remember { mutableStateOf(AppSortMode.NAME) }
    var sortAscending by remember { mutableStateOf(true) }
    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            apps = InstalledAppsEngine.loadInstalledApps(context)
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }
    BackHandler { viewModel.closeViewer() }

    val displayed = remember(apps, filterMode, sortMode, sortAscending, query) {
        InstalledAppsEngine.filterAndSort(apps, filterMode, sortMode, sortAscending, query)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(semantic.paneBackground)
    ) {
        // MT-style Top Toolbar: <- Installed Apps  🔍  ⋮
        Surface(color = semantic.toolbarSurface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    "Installed Apps",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f).padding(start = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(
                    onClick = { showSearch = !showSearch },
                    modifier = Modifier.testTag("installed_apps_search_btn")
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Search installed apps")
                }
                Box {
                    IconButton(onClick = { showOverflowMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "App list options")
                    }
                    DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Refresh List") },
                            onClick = { showOverflowMenu = false; reload() }
                        )
                        DropdownMenuItem(
                            text = { Text("Show All Apps (${apps.size})") },
                            onClick = { showOverflowMenu = false; filterMode = AppFilterMode.ALL }
                        )
                        HorizontalDivider()
                        AppSortMode.entries.forEach { m ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Sort: ${m.label} (${if (sortMode == m && sortAscending) "Asc" else "Desc"})",
                                        fontWeight = if (sortMode == m) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    if (sortMode == m) sortAscending = !sortAscending else {
                                        sortMode = m
                                        sortAscending = m == AppSortMode.NAME || m == AppSortMode.PACKAGE
                                    }
                                    showOverflowMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showSearch) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(semantic.toolbarSurface)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search app name or package ID…") },
                    singleLine = true,
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("installed_apps_search_input")
                )
            }
        }

        // Two-tab USER APP | SYSTEM APP bar matching MT Manager reference
        val userCount = remember(apps) { apps.count { !it.isSystemApp || it.isUpdatedSystemApp } }
        val systemCount = remember(apps) { apps.count { it.isSystemApp } }
        val tabIndex = if (filterMode == AppFilterMode.SYSTEM) 1 else 0

        TabRow(
            selectedTabIndex = tabIndex,
            containerColor = semantic.toolbarSurface,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = { positions ->
                if (filterMode != AppFilterMode.ALL) {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(positions[tabIndex]),
                        color = Color(0xFF4BA3FF)
                    )
                }
            }
        ) {
            Tab(
                selected = filterMode == AppFilterMode.USER,
                onClick = { filterMode = AppFilterMode.USER },
                text = {
                    Text(
                        "USER APP ($userCount)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (filterMode == AppFilterMode.USER) Color(0xFF4BA3FF) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier.testTag("app_filter_user")
            )
            Tab(
                selected = filterMode == AppFilterMode.SYSTEM,
                onClick = { filterMode = AppFilterMode.SYSTEM },
                text = {
                    Text(
                        "SYSTEM APP ($systemCount)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (filterMode == AppFilterMode.SYSTEM) Color(0xFF4BA3FF) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier.testTag("app_filter_system")
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator()
                    Text("Loading installed applications…", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else if (displayed.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No matching installed packages visible in this filter.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(displayed, key = { it.packageName }) { app ->
                    MtInstalledAppRow(
                        app = app,
                        onClick = { selectedApp = app }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }
        }
    }

    selectedApp?.let { chosen ->
        MtApkMetadataDialog(
            apkFile = chosen.baseApkFile,
            installedApp = chosen,
            isInstalledMode = true,
            viewModel = viewModel,
            onDismiss = { selectedApp = null }
        )
    }
}

@Composable
private fun MtInstalledAppRow(app: InstalledAppInfo, onClick: () -> Unit) {
    val context = LocalContext.current
    val iconBitmap by produceState<Bitmap?>(initialValue = null, app.packageName) {
        value = withContext(Dispatchers.IO) {
            InstalledAppsEngine.loadAppIconBitmap(context, app.packageName)
        }
    }

    val splitBytes = app.splitApks.sumOf { it.sizeBytes }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("installed_app_${app.packageName}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap!!.asImageBitmap(),
                contentDescription = app.appName,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Color(0xFF1F3D34), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Android, contentDescription = app.appName, tint = Color(0xFF4ADE80))
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = app.appName,
                    fontSize = 14.5.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (app.splitApks.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "SPLIT +${formatAppCompactSize(splitBytes)}",
                        fontSize = 11.sp,
                        color = Color(0xFF4BA3FF),
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${app.versionName}  ${formatAppCompactSize(app.baseSizeBytes)}",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = app.packageName,
                    fontSize = 11.5.sp,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun formatAppCompactSize(bytes: Long): String {
    if (bytes < 1024L) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.2fK", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2fM", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2fG", gb)
}
