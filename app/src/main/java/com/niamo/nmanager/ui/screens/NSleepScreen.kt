package com.niamo.nmanager.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.sleep.AchievementItem
import com.niamo.nmanager.sleep.AppTimerRule
import com.niamo.nmanager.sleep.BedtimeSchedule
import com.niamo.nmanager.sleep.DailyUsagePoint
import com.niamo.nmanager.sleep.FocusSchedule
import com.niamo.nmanager.sleep.NSleepEngine
import com.niamo.nmanager.sleep.NSleepPermissionState
import com.niamo.nmanager.sleep.NSleepReminderWorker
import com.niamo.nmanager.sleep.NSleepStore
import com.niamo.nmanager.sleep.NSleepUsageSnapshot
import com.niamo.nmanager.sleep.NotificationAppCount
import com.niamo.nmanager.sleep.SleepGoalConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class NSleepTab(val label: String) {
    DASHBOARD("Dashboard"),
    USAGE("Usage"),
    TIMERS("Timers"),
    FOCUS("Focus"),
    BEDTIME("Bedtime"),
    ALERTS("Alerts"),
    GOALS("Goals"),
    REPORTS("Reports"),
    SETTINGS("Settings"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NSleepScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember(context) { NSleepEngine(context.applicationContext) }

    var activeTab by remember { mutableStateOf(NSleepTab.DASHBOARD) }
    var permissions by remember { mutableStateOf(engine.permissionState()) }
    var store by remember { mutableStateOf(NSleepStore()) }
    var snapshot by remember { mutableStateOf(NSleepUsageSnapshot(hasUsageAccess = false)) }
    var notifSummary by remember { mutableStateOf<List<NotificationAppCount>>(emptyList()) }
    var launchableApps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Focus countdown state (in-session real clock)
    var focusRunning by remember { mutableStateOf(false) }
    var focusLabel by remember { mutableStateOf("Deep Focus") }
    var focusTargetMinutes by remember { mutableIntStateOf(25) }
    var focusRemainingSec by remember { mutableIntStateOf(25 * 60) }

    // Add timer dialog state
    var showAddTimerDialog by remember { mutableStateOf(false) }
    var showAddScheduleDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissions = engine.permissionState()
        onMessage(if (granted) "Notification permission granted." else "Notification permission denied. Reminders won't appear.")
    }

    suspend fun refreshAll() {
        isRefreshing = true
        val p = engine.permissionState()
        val loadedStore = withContext(Dispatchers.IO) { engine.loadStore() }
        val snap = withContext(Dispatchers.IO) { engine.queryUsageSnapshot() }
        val notifs = withContext(Dispatchers.IO) { engine.todayNotificationSummary(loadedStore) }
        permissions = p
        store = loadedStore
        snapshot = snap
        notifSummary = notifs
        isRefreshing = false
    }

    LaunchedEffect(Unit) {
        refreshAll()
        launchableApps = withContext(Dispatchers.IO) { engine.listLaunchableApps() }
    }

    LaunchedEffect(focusRunning) {
        if (!focusRunning) return@LaunchedEffect
        while (focusRunning && focusRemainingSec > 0) {
            delay(1000L)
            focusRemainingSec -= 1
        }
        if (focusRunning && focusRemainingSec <= 0) {
            focusRunning = false
            val updated = withContext(Dispatchers.IO) {
                engine.recordFocusSession(focusLabel, focusTargetMinutes, completed = true)
            }
            store = updated
            NSleepReminderWorker.postNotificationIfAllowed(
                context,
                9104,
                "Focus Session Complete",
                "$focusLabel ($focusTargetMinutes min) finished."
            )
            onMessage("Focus session completed and logged!")
        }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("n_sleep_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("N Sleep", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Local Digital Wellbeing • Zero cloud",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { scope.launch { refreshAll() } },
                        modifier = Modifier.testTag("n_sleep_refresh_btn")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh real usage stats")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NSleepTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.label, maxLines = 1) },
                        modifier = Modifier.testTag("n_sleep_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            if (isRefreshing) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            when (activeTab) {
                NSleepTab.DASHBOARD -> DashboardTab(
                    permissions = permissions,
                    snapshot = snapshot,
                    store = store,
                    notifSummary = notifSummary,
                    onGrantUsageAccess = {
                        runCatching { context.startActivity(engine.openUsageAccessSettingsIntent()) }
                            .onFailure { onMessage("Could not open Usage Access settings.") }
                    },
                    onOpenTab = { activeTab = it },
                )

                NSleepTab.USAGE -> UsageTab(
                    permissions = permissions,
                    snapshot = snapshot,
                    onGrantUsageAccess = {
                        runCatching { context.startActivity(engine.openUsageAccessSettingsIntent()) }
                            .onFailure { onMessage("Could not open Usage Access settings.") }
                    },
                )

                NSleepTab.TIMERS -> TimersTab(
                    timers = store.timers,
                    snapshot = snapshot,
                    onAddClick = { showAddTimerDialog = true },
                    onTogglePause = { id ->
                        scope.launch {
                            store = withContext(Dispatchers.IO) { engine.toggleTimerPaused(id) }
                        }
                    },
                    onRemove = { id ->
                        scope.launch {
                            store = withContext(Dispatchers.IO) { engine.removeTimer(id) }
                            onMessage("Timer removed.")
                        }
                    },
                )

                NSleepTab.FOCUS -> FocusTab(
                    focusLabel = focusLabel,
                    onLabelChange = { focusLabel = it },
                    targetMinutes = focusTargetMinutes,
                    onTargetMinutesChange = {
                        focusTargetMinutes = it
                        if (!focusRunning) focusRemainingSec = it * 60
                    },
                    remainingSec = focusRemainingSec,
                    running = focusRunning,
                    onStart = {
                        focusRemainingSec = focusRemainingSec.takeIf { it > 0 } ?: (focusTargetMinutes * 60)
                        focusRunning = true
                    },
                    onPause = { focusRunning = false },
                    onReset = {
                        focusRunning = false
                        focusRemainingSec = focusTargetMinutes * 60
                    },
                    onFinishEarly = {
                        val elapsedMin = ((focusTargetMinutes * 60 - focusRemainingSec) / 60).coerceAtLeast(1)
                        focusRunning = false
                        focusRemainingSec = focusTargetMinutes * 60
                        scope.launch {
                            store = withContext(Dispatchers.IO) {
                                engine.recordFocusSession(focusLabel, elapsedMin, completed = false)
                            }
                            onMessage("Partial session logged ($elapsedMin min).")
                        }
                    },
                    store = store,
                    onAddSchedule = { showAddScheduleDialog = true },
                    onToggleSchedule = { sched ->
                        scope.launch {
                            store = withContext(Dispatchers.IO) {
                                engine.upsertFocusSchedule(sched.copy(enabled = !sched.enabled))
                            }
                        }
                    },
                    onDeleteSchedule = { id ->
                        scope.launch {
                            store = withContext(Dispatchers.IO) { engine.removeFocusSchedule(id) }
                        }
                    },
                )

                NSleepTab.BEDTIME -> BedtimeTab(
                    bedtime = store.bedtime,
                    hasPostNotif = permissions.hasPostNotifications,
                    onRequestPostNotif = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            runCatching { context.startActivity(engine.openAppNotificationSettingsIntent()) }
                        }
                    },
                    onSave = { next ->
                        scope.launch {
                            store = withContext(Dispatchers.IO) { engine.updateBedtime(next) }
                            onMessage(if (next.enabled) "Bedtime schedule saved & reminders updated." else "Bedtime schedule disabled.")
                        }
                    },
                    onSendTest = {
                        NSleepReminderWorker.sendTestReminder(
                            context,
                            "N Sleep Test Reminder",
                            "Your scheduled reminders are configured cleanly."
                        )
                        onMessage("Test reminder queued.")
                    }
                )

                NSleepTab.ALERTS -> AlertsTab(
                    hasNotificationAccess = permissions.hasNotificationAccess,
                    notifSummary = notifSummary,
                    trackingEnabled = store.settings.trackNotificationCounts,
                    onToggleTracking = { enabled ->
                        scope.launch {
                            store = withContext(Dispatchers.IO) {
                                engine.updateSettings(store.settings.copy(trackNotificationCounts = enabled))
                            }
                        }
                    },
                    onOpenAccessSettings = {
                        runCatching { context.startActivity(engine.openNotificationListenerSettingsIntent()) }
                            .onFailure { onMessage("Could not open Notification Access settings.") }
                    }
                )

                NSleepTab.GOALS -> GoalsTab(
                    goals = store.goals,
                    achievements = remember(store, snapshot) { engine.computeAchievements(store, snapshot) },
                    onSaveGoals = { g ->
                        scope.launch {
                            store = withContext(Dispatchers.IO) { engine.updateGoals(g) }
                            onMessage("Goals updated.")
                        }
                    }
                )

                NSleepTab.REPORTS -> ReportsTab(
                    snapshot = snapshot,
                    store = store,
                    onExportCsv = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { engine.exportReportCsv(snapshot, store) }
                            res.onSuccess { f -> onMessage("CSV saved: ${f.name}") }
                                .onFailure { e -> onMessage("Export failed: ${e.message}") }
                        }
                    },
                    onExportJson = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { engine.exportReportJson(snapshot, store) }
                            res.onSuccess { f -> onMessage("JSON saved: ${f.name}") }
                                .onFailure { e -> onMessage("Export failed: ${e.message}") }
                        }
                    }
                )

                NSleepTab.SETTINGS -> NSleepSettingsTab(
                    permissions = permissions,
                    settings = store.settings,
                    onOpenUsageAccess = {
                        runCatching { context.startActivity(engine.openUsageAccessSettingsIntent()) }
                    },
                    onOpenNotifAccess = {
                        runCatching { context.startActivity(engine.openNotificationListenerSettingsIntent()) }
                    },
                    onRequestPostNotif = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            runCatching { context.startActivity(engine.openAppNotificationSettingsIntent()) }
                        }
                    },
                    onUpdateSettings = { next ->
                        scope.launch {
                            store = withContext(Dispatchers.IO) { engine.updateSettings(next) }
                        }
                    },
                    onResetClick = { showResetConfirm = true },
                )
            }
        }
    }

    if (showAddTimerDialog) {
        AddTimerDialog(
            apps = launchableApps,
            onDismiss = { showAddTimerDialog = false },
            onSave = { pkg, name, mins, warn ->
                showAddTimerDialog = false
                scope.launch {
                    store = withContext(Dispatchers.IO) { engine.upsertTimer(pkg, name, mins, warn) }
                    onMessage("Timer saved for $name ($mins min/day).")
                }
            }
        )
    }

    if (showAddScheduleDialog) {
        AddFocusScheduleDialog(
            onDismiss = { showAddScheduleDialog = false },
            onSave = { sched ->
                showAddScheduleDialog = false
                scope.launch {
                    store = withContext(Dispatchers.IO) { engine.upsertFocusSchedule(sched) }
                    onMessage("Focus schedule '${sched.name}' added.")
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset N Sleep Data?") },
            text = { Text("This clears local timers, focus history, bedtime schedules, goals, and notification counts. It does not affect Android system usage logs or other N Manager files.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        scope.launch {
                            store = withContext(Dispatchers.IO) { engine.resetAllData() }
                            notifSummary = emptyList()
                            onMessage("N Sleep local data reset.")
                        }
                    }
                ) { Text("Reset", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DashboardTab(
    permissions: NSleepPermissionState,
    snapshot: NSleepUsageSnapshot,
    store: NSleepStore,
    notifSummary: List<NotificationAppCount>,
    onGrantUsageAccess: () -> Unit,
    onOpenTab: (NSleepTab) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (!permissions.hasUsageAccess) {
            item {
                PermissionCalloutCard(
                    title = "Usage Access Needed for Real Screen Time",
                    body = "N Sleep never shows fake usage numbers. Grant Android Usage Access to display real daily/weekly screen time, unlocks, and top apps.",
                    actionLabel = "Grant Usage Access",
                    testTag = "n_sleep_grant_usage_btn",
                    onAction = onGrantUsageAccess,
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    label = "Today",
                    value = if (snapshot.hasUsageAccess) NSleepEngine.formatDuration(snapshot.totalTodayMs) else "—",
                    sub = if (snapshot.hasUsageAccess) "Goal: ${store.goals.dailyScreenLimitMinutes}m" else "Permission off",
                    modifier = Modifier.weight(1f),
                )
                MetricCard(
                    label = "Unlocks",
                    value = if (snapshot.hasUsageAccess) snapshot.todayUnlocks.toString() else "—",
                    sub = "Goal ≤ ${store.goals.maxUnlocksPerDay}",
                    modifier = Modifier.weight(1f),
                )
                MetricCard(
                    label = "Alerts",
                    value = if (permissions.hasNotificationAccess) notifSummary.sumOf { it.countToday }.toString() else "—",
                    sub = if (permissions.hasNotificationAccess) "Today" else "Optional",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Last 7 Days Screen Time", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (!snapshot.hasUsageAccess || snapshot.weeklyPoints.isEmpty()) {
                        Text(
                            "Grant Usage Access to render your real 7-day chart.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        WeeklyUsageBarChart(points = snapshot.weeklyPoints)
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickShortcutCard("App Timers", "${store.timers.size} active", Icons.Filled.Timer, Modifier.weight(1f)) {
                    onOpenTab(NSleepTab.TIMERS)
                }
                QuickShortcutCard(
                    "Bedtime",
                    if (store.bedtime.enabled) NSleepEngine.formatTimeOfDay(store.bedtime.bedtimeHour, store.bedtime.bedtimeMinute) else "Off",
                    Icons.Filled.Bedtime,
                    Modifier.weight(1f)
                ) {
                    onOpenTab(NSleepTab.BEDTIME)
                }
            }
        }

        if (snapshot.hasUsageAccess && snapshot.apps.isNotEmpty()) {
            item {
                Text("Top Apps Today", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            items(snapshot.apps.take(5), key = { it.packageName }) { app ->
                AppUsageRowCard(app.appName, app.packageName, app.totalTimeMs, app.launchCount, snapshot.totalTodayMs)
            }
        }

        item {
            InfoBannerCard(NSleepEngine.ANDROID_LIMITATION_NOTE)
        }
    }
}

@Composable
private fun UsageTab(
    permissions: NSleepPermissionState,
    snapshot: NSleepUsageSnapshot,
    onGrantUsageAccess: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (!permissions.hasUsageAccess) {
            item {
                PermissionCalloutCard(
                    title = "Usage Access Disabled",
                    body = "Enable Usage Access in Android Settings so N Sleep can read real foreground app durations and launch counts.",
                    actionLabel = "Open System Settings",
                    testTag = "n_sleep_usage_settings_btn",
                    onAction = onGrantUsageAccess,
                )
            }
        } else {
            item {
                MetricCard(
                    label = "30-Day Cumulative Usage",
                    value = NSleepEngine.formatDuration(snapshot.monthlyTotalMs),
                    sub = "${snapshot.apps.size} active apps recorded today",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (snapshot.apps.isEmpty()) {
                item {
                    InfoBannerCard(snapshot.diagnosticMessage ?: "No foreground app usage recorded yet today.")
                }
            } else {
                items(snapshot.apps, key = { it.packageName }) { app ->
                    AppUsageRowCard(app.appName, app.packageName, app.totalTimeMs, app.launchCount, snapshot.totalTodayMs)
                }
            }
        }
    }
}

@Composable
private fun TimersTab(
    timers: List<AppTimerRule>,
    snapshot: NSleepUsageSnapshot,
    onAddClick: () -> Unit,
    onTogglePause: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val usageByPkg = remember(snapshot) { snapshot.apps.associateBy { it.packageName } }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            InfoBannerCard(
                "Honest notice: Standard Android apps cannot force-stop other apps. Timers track usage against your daily limit and show clear warnings when reached."
            )
        }
        item {
            Button(
                onClick = onAddClick,
                modifier = Modifier.fillMaxWidth().testTag("n_sleep_add_timer_btn")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add App Timer")
            }
        }
        if (timers.isEmpty()) {
            item {
                Text(
                    "No app timers configured yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        } else {
            items(timers, key = { it.id }) { timer ->
                val usedMs = usageByPkg[timer.packageName]?.totalTimeMs ?: 0L
                val limitMs = timer.dailyLimitMinutes * 60_000L
                val ratio = if (limitMs > 0) (usedMs.toFloat() / limitMs.toFloat()).coerceIn(0f, 1f) else 0f
                val overLimit = usedMs >= limitMs && !timer.isPaused
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (overLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(timer.appName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (snapshot.hasUsageAccess) {
                                        "${NSleepEngine.formatDuration(usedMs)} / ${timer.dailyLimitMinutes}m • warn at ${timer.warningPercent}%"
                                    } else {
                                        "Limit: ${timer.dailyLimitMinutes}m/day • grant Usage Access to measure"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (overLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onTogglePause(timer.id) }) {
                                Icon(
                                    if (timer.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = if (timer.isPaused) "Resume timer" else "Pause timer",
                                )
                            }
                            IconButton(onClick = { onRemove(timer.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove timer", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                            color = if (overLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusTab(
    focusLabel: String,
    onLabelChange: (String) -> Unit,
    targetMinutes: Int,
    onTargetMinutesChange: (Int) -> Unit,
    remainingSec: Int,
    running: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit,
    onFinishEarly: () -> Unit,
    store: NSleepStore,
    onAddSchedule: () -> Unit,
    onToggleSchedule: (FocusSchedule) -> Unit,
    onDeleteSchedule: (String) -> Unit,
) {
    val mm = remainingSec / 60
    val ss = remainingSec % 60
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        String.format(java.util.Locale.US, "%02d:%02d", mm, ss),
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = focusLabel,
                        onValueChange = onLabelChange,
                        label = { Text("Session Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 25, 45, 60).forEach { m ->
                            FilterChip(
                                selected = targetMinutes == m,
                                onClick = { onTargetMinutesChange(m) },
                                enabled = !running,
                                label = { Text("${m}m") },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = if (running) onPause else onStart,
                            modifier = Modifier.testTag("n_sleep_focus_toggle_btn")
                        ) {
                            Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (running) "Pause" else "Start Focus")
                        }
                        OutlinedButton(onClick = onReset) { Text("Reset") }
                        if (running) {
                            OutlinedButton(onClick = onFinishEarly) { Text("Log") }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Focus Schedules", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = onAddSchedule) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }
        items(store.focusSchedules, key = { it.id }) { sched ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sched.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${NSleepEngine.formatTimeOfDay(sched.startHour, sched.startMinute)} – ${NSleepEngine.formatTimeOfDay(sched.endHour, sched.endMinute)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = sched.enabled, onCheckedChange = { onToggleSchedule(sched) })
                    IconButton(onClick = { onDeleteSchedule(sched.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete schedule")
                    }
                }
            }
        }

        item {
            Text("Session History (${store.focusSessions.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        if (store.focusSessions.isEmpty()) {
            item {
                Text("No sessions logged yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(store.focusSessions.take(15), key = { it.id }) { rec ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = if (rec.completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rec.label, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${rec.durationMinutes} min • ${if (rec.completed) "Completed" else "Partial"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BedtimeTab(
    bedtime: BedtimeSchedule,
    hasPostNotif: Boolean,
    onRequestPostNotif: () -> Unit,
    onSave: (BedtimeSchedule) -> Unit,
    onSendTest: () -> Unit,
) {
    var enabled by remember(bedtime) { mutableStateOf(bedtime.enabled) }
    var bHour by remember(bedtime) { mutableIntStateOf(bedtime.bedtimeHour) }
    var bMin by remember(bedtime) { mutableIntStateOf(bedtime.bedtimeMinute) }
    var wHour by remember(bedtime) { mutableIntStateOf(bedtime.wakeHour) }
    var wMin by remember(bedtime) { mutableIntStateOf(bedtime.wakeMinute) }
    var windDown by remember(bedtime) { mutableIntStateOf(bedtime.windDownMinutes) }
    var reminders by remember(bedtime) { mutableStateOf(bedtime.reminderEnabled) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            InfoBannerCard("Bedtime manages schedules & WorkManager reminders only. N Sleep does not estimate or fabricate sleep quality scores without dedicated sleep sensors.")
        }
        if (!hasPostNotif) {
            item {
                PermissionCalloutCard(
                    title = "Enable Notifications for Bedtime Alerts",
                    body = "Allow notifications so WorkManager can deliver wind-down and bedtime reminders.",
                    actionLabel = "Allow Notifications",
                    testTag = "n_sleep_notif_perm_btn",
                    onAction = onRequestPostNotif,
                )
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Bedtime Schedule", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Daily wind-down & rest reminder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = enabled, onCheckedChange = { enabled = it })
                    }
                    TimeStepperRow("Bedtime", bHour, bMin) { h, m -> bHour = h; bMin = m }
                    TimeStepperRow("Wake Target", wHour, wMin) { h, m -> wHour = h; wMin = m }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Wind-down alert")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0, 15, 30, 60).forEach { w ->
                                FilterChip(selected = windDown == w, onClick = { windDown = w }, label = { Text(if (w == 0) "Off" else "${w}m") })
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Schedule Reminders (WorkManager)", modifier = Modifier.weight(1f))
                        Switch(checked = reminders, onCheckedChange = { reminders = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSave(
                                    bedtime.copy(
                                        enabled = enabled,
                                        bedtimeHour = bHour,
                                        bedtimeMinute = bMin,
                                        wakeHour = wHour,
                                        wakeMinute = wMin,
                                        windDownMinutes = windDown,
                                        reminderEnabled = reminders,
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f).testTag("n_sleep_save_bedtime_btn")
                        ) { Text("Save Schedule") }
                        OutlinedButton(onClick = onSendTest) { Text("Test") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertsTab(
    hasNotificationAccess: Boolean,
    notifSummary: List<NotificationAppCount>,
    trackingEnabled: Boolean,
    onToggleTracking: (Boolean) -> Unit,
    onOpenAccessSettings: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            InfoBannerCard("Privacy guarantee: Optional Notification Access counts notifications per app locally ONLY. Message titles, bodies, and content are never read or stored.")
        }
        if (!hasNotificationAccess) {
            item {
                PermissionCalloutCard(
                    title = "Notification Access Not Enabled",
                    body = "Enable N Sleep Notification Listener in Android Settings if you want real per-app notification counts.",
                    actionLabel = "Open Notification Access",
                    testTag = "n_sleep_open_listener_btn",
                    onAction = onOpenAccessSettings,
                )
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Count Notifications Locally", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Switch(checked = trackingEnabled, onCheckedChange = onToggleTracking)
                }
            }
        }
        if (notifSummary.isEmpty()) {
            item {
                Text(
                    if (hasNotificationAccess) "No notifications counted yet today." else "Waiting for optional Notification Access.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(notifSummary, key = { it.packageName }) { item ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.appName, fontWeight = FontWeight.SemiBold)
                            Text(item.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("${item.countToday}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalsTab(
    goals: SleepGoalConfig,
    achievements: List<AchievementItem>,
    onSaveGoals: (SleepGoalConfig) -> Unit,
) {
    var dailyMin by remember(goals) { mutableStateOf(goals.dailyScreenLimitMinutes.toString()) }
    var weeklyFocus by remember(goals) { mutableStateOf(goals.targetFocusSessionsPerWeek.toString()) }
    var maxUnlocks by remember(goals) { mutableStateOf(goals.maxUnlocksPerDay.toString()) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Daily & Weekly Goals", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = dailyMin,
                        onValueChange = { dailyMin = it.filter(Char::isDigit) },
                        label = { Text("Daily screen limit (minutes)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = weeklyFocus,
                        onValueChange = { weeklyFocus = it.filter(Char::isDigit) },
                        label = { Text("Focus sessions per week") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = maxUnlocks,
                        onValueChange = { maxUnlocks = it.filter(Char::isDigit) },
                        label = { Text("Max screen unlocks per day") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onSaveGoals(
                                SleepGoalConfig(
                                    dailyScreenLimitMinutes = dailyMin.toIntOrNull()?.coerceIn(15, 1440) ?: 180,
                                    targetFocusSessionsPerWeek = weeklyFocus.toIntOrNull()?.coerceIn(1, 50) ?: 5,
                                    maxUnlocksPerDay = maxUnlocks.toIntOrNull()?.coerceIn(5, 500) ?: 60,
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save Goals") }
                }
            }
        }
        item {
            Text("Achievements", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        items(achievements, key = { it.id }) { a ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (a.unlocked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, if (a.unlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        tint = if (a.unlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(a.title, fontWeight = FontWeight.Bold)
                        Text(a.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(a.progressLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsTab(
    snapshot: NSleepUsageSnapshot,
    store: NSleepStore,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Local Report Snapshot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Usage Access: ${if (snapshot.hasUsageAccess) "Granted" else "Not granted"}", style = MaterialTheme.typography.bodySmall)
                    Text("Today screen time: ${if (snapshot.hasUsageAccess) NSleepEngine.formatDuration(snapshot.totalTodayMs) else "—"}", style = MaterialTheme.typography.bodySmall)
                    Text("Active app timers: ${store.timers.size}", style = MaterialTheme.typography.bodySmall)
                    Text("Logged focus sessions: ${store.focusSessions.size}", style = MaterialTheme.typography.bodySmall)
                    Text("Exports are saved inside your local N Manager Exports directory.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onExportCsv, modifier = Modifier.weight(1f).testTag("n_sleep_export_csv_btn")) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export CSV")
                }
                OutlinedButton(onClick = onExportJson, modifier = Modifier.weight(1f).testTag("n_sleep_export_json_btn")) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON")
                }
            }
        }
    }
}

@Composable
private fun NSleepSettingsTab(
    permissions: NSleepPermissionState,
    settings: com.niamo.nmanager.sleep.NSleepSettings,
    onOpenUsageAccess: () -> Unit,
    onOpenNotifAccess: () -> Unit,
    onRequestPostNotif: () -> Unit,
    onUpdateSettings: (com.niamo.nmanager.sleep.NSleepSettings) -> Unit,
    onResetClick: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("Permissions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        item {
            PermissionStatusRow("Usage Access (UsageStatsManager)", permissions.hasUsageAccess, onOpenUsageAccess)
        }
        item {
            PermissionStatusRow("Notification Access (count only)", permissions.hasNotificationAccess, onOpenNotifAccess)
        }
        item {
            PermissionStatusRow("Post Notifications (reminders)", permissions.hasPostNotifications, onRequestPostNotif)
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Timer warning alerts", modifier = Modifier.weight(1f))
                        Switch(checked = settings.timerWarningsEnabled, onCheckedChange = { onUpdateSettings(settings.copy(timerWarningsEnabled = it)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Daily goal alerts", modifier = Modifier.weight(1f))
                        Switch(checked = settings.dailyGoalAlertsEnabled, onCheckedChange = { onUpdateSettings(settings.copy(dailyGoalAlertsEnabled = it)) })
                    }
                }
            }
        }
        item {
            InfoBannerCard(NSleepEngine.ANDROID_LIMITATION_NOTE)
        }
        item {
            OutlinedButton(
                onClick = onResetClick,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().testTag("n_sleep_reset_btn")
            ) {
                Text("Reset Local N Sleep Data", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun WeeklyUsageBarChart(points: List<DailyUsagePoint>) {
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val maxMs = (points.maxOfOrNull { it.totalTimeMs } ?: 0L).coerceAtLeast(1L)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(120.dp)) {
            val count = points.size.coerceAtLeast(1)
            val gap = size.width * 0.04f
            val barWidth = (size.width - gap * (count + 1)) / count
            points.forEachIndexed { i, pt ->
                val x = gap + i * (barWidth + gap)
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = CornerRadius(10f, 10f),
                )
                val h = ((pt.totalTimeMs.toFloat() / maxMs.toFloat()) * size.height).coerceIn(if (pt.totalTimeMs > 0) 6f else 0f, size.height)
                if (h > 0f) {
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, size.height - h),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(10f, 10f),
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            points.forEach { pt ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(pt.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    Text(NSleepEngine.formatDuration(pt.totalTimeMs), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun QuickShortcutCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AppUsageRowCard(name: String, pkg: String, timeMs: Long, launches: Int, totalTodayMs: Long) {
    val pct = if (totalTodayMs > 0L) (timeMs.toFloat() / totalTodayMs.toFloat()).coerceIn(0f, 1f) else 0f
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$pkg • $launches launch(es)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(NSleepEngine.formatDuration(timeMs), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            LinearProgressIndicator(
                progress = { pct },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun PermissionCalloutCard(title: String, body: String, actionLabel: String, testTag: String, onAction: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Button(onClick = onAction, modifier = Modifier.testTag(testTag)) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(label: String, granted: Boolean, onConfigure: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (granted) "Granted" else "Not granted",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onConfigure) {
                Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (granted) "Manage" else "Grant")
            }
        }
    }
}

@Composable
private fun InfoBannerCard(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TimeStepperRow(label: String, hour: Int, minute: Int, onChange: (Int, Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onChange((hour + 23) % 24, minute) }) { Text("-1h") }
            Text(NSleepEngine.formatTimeOfDay(hour, minute), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { onChange((hour + 1) % 24, minute) }) { Text("+1h") }
            TextButton(onClick = { onChange(hour, (minute + 15) % 60) }) { Text("+15m") }
        }
    }
}

@Composable
private fun AddTimerDialog(
    apps: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (pkg: String, name: String, minutes: Int, warningPct: Int) -> Unit,
) {
    var selectedPkg by remember { mutableStateOf(apps.firstOrNull()?.first.orEmpty()) }
    var selectedName by remember { mutableStateOf(apps.firstOrNull()?.second.orEmpty()) }
    var pkgInput by remember { mutableStateOf(selectedPkg) }
    var nameInput by remember { mutableStateOf(selectedName) }
    var limitMin by remember { mutableStateOf("30") }
    var warnPct by remember { mutableStateOf("80") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add App Timer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (apps.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        apps.take(12).forEach { (p, n) ->
                            FilterChip(
                                selected = pkgInput == p,
                                onClick = {
                                    selectedPkg = p; selectedName = n
                                    pkgInput = p; nameInput = n
                                },
                                label = { Text(n.take(14)) },
                            )
                        }
                    }
                }
                OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("App Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = pkgInput, onValueChange = { pkgInput = it }, label = { Text("Package Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = limitMin, onValueChange = { limitMin = it.filter(Char::isDigit) }, label = { Text("Daily limit (minutes)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = warnPct, onValueChange = { warnPct = it.filter(Char::isDigit) }, label = { Text("Warning threshold (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = pkgInput.isNotBlank(),
                onClick = {
                    onSave(
                        pkgInput.trim(),
                        nameInput.trim().ifBlank { pkgInput.trim() },
                        limitMin.toIntOrNull()?.coerceAtLeast(1) ?: 30,
                        warnPct.toIntOrNull()?.coerceIn(50, 99) ?: 80,
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddFocusScheduleDialog(
    onDismiss: () -> Unit,
    onSave: (FocusSchedule) -> Unit,
) {
    var name by remember { mutableStateOf("Work Focus") }
    var startHour by remember { mutableIntStateOf(9) }
    var endHour by remember { mutableIntStateOf(12) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Focus Schedule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Schedule Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                TimeStepperRow("Start", startHour, 0) { h, _ -> startHour = h }
                TimeStepperRow("End", endHour, 0) { h, _ -> endHour = h }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        FocusSchedule(
                            id = UUID.randomUUID().toString(),
                            name = name.trim().ifBlank { "Focus Schedule" },
                            startHour = startHour,
                            startMinute = 0,
                            endHour = endHour,
                            endMinute = 0,
                            daysOfWeek = setOf(1, 2, 3, 4, 5),
                            enabled = true,
                        )
                    )
                }
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
