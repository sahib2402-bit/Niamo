package com.niamo.nmanager.sleep

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.niamo.nmanager.filesystem.NManagerStorage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Real, offline-only Digital Wellbeing engine for N Sleep.
 *
 * - Uses Android UsageStatsManager for real usage time, launches, and unlock counts.
 * - Never fabricates usage statistics, notification counts, or sleep-quality scores.
 * - Persists timers, focus sessions/schedules, bedtime schedule, goals, and settings
 *   locally in JSON via org.json (zero Firebase / zero cloud).
 * - Does not use Accessibility Services or claim unsupported app-blocking capabilities.
 */
class NSleepEngine(private val context: Context) {

    private val storeFile: File
        get() = File(context.filesDir, "n_sleep_store.json")

    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val weekdayFmt = SimpleDateFormat("EEE", Locale.US)

    fun permissionState(): NSleepPermissionState = NSleepPermissionState(
        hasUsageAccess = hasUsageAccess(),
        hasNotificationAccess = NSleepNotificationListener.isAccessGranted(context),
        hasPostNotifications = NSleepReminderWorker.hasPostNotificationPermission(context),
    )

    fun hasUsageAccess(): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return@runCatching false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            if (mode == AppOpsManager.MODE_DEFAULT) {
                context.checkCallingOrSelfPermission("android.permission.PACKAGE_USAGE_STATS") == PackageManager.PERMISSION_GRANTED
            } else {
                mode == AppOpsManager.MODE_ALLOWED
            }
        }.getOrDefault(false)
    }

    fun openUsageAccessSettingsIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openNotificationListenerSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openAppNotificationSettingsIntent(): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun queryUsageSnapshot(nowMs: Long = System.currentTimeMillis()): NSleepUsageSnapshot {
        if (!hasUsageAccess()) {
            return NSleepUsageSnapshot(
                hasUsageAccess = false,
                lastUpdatedMs = nowMs,
                diagnosticMessage = "Usage Access permission is required to read real app usage from Android."
            )
        }
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return NSleepUsageSnapshot(
                hasUsageAccess = true,
                lastUpdatedMs = nowMs,
                diagnosticMessage = "UsageStatsManager is unavailable on this device."
            )

        return runCatching {
            val todayStart = startOfDayMs(nowMs)
            val statsToday = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, todayStart, nowMs)
                .orEmpty()
                .filter { it.totalTimeInForeground > 0L && !it.packageName.isNullOrBlank() }

            val launchesByPkg = mutableMapOf<String, Int>()
            var todayUnlocks = 0
            val eventsToday = usm.queryEvents(todayStart, nowMs)
            if (eventsToday != null) {
                val ev = UsageEvents.Event()
                while (eventsToday.hasNextEvent()) {
                    eventsToday.getNextEvent(ev)
                    @Suppress("DEPRECATION")
                    if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                        ev.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                    ) {
                        val p = ev.packageName ?: continue
                        launchesByPkg[p] = (launchesByPkg[p] ?: 0) + 1
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        ev.eventType == UsageEvents.Event.KEYGUARD_HIDDEN
                    ) {
                        todayUnlocks++
                    }
                }
            }

            val mergedByPkg = LinkedHashMap<String, AppUsageEntry>()
            val pm = context.packageManager
            statsToday.forEach { st ->
                val pkg = st.packageName
                val prev = mergedByPkg[pkg]
                val total = (prev?.totalTimeMs ?: 0L) + st.totalTimeInForeground
                val lastUsed = maxOf(prev?.lastTimeUsedMs ?: 0L, st.lastTimeUsed)
                val label = prev?.appName ?: resolveAppLabel(pm, pkg)
                mergedByPkg[pkg] = AppUsageEntry(
                    packageName = pkg,
                    appName = label,
                    totalTimeMs = total,
                    launchCount = launchesByPkg[pkg] ?: 0,
                    lastTimeUsedMs = lastUsed,
                )
            }
            val apps = mergedByPkg.values.sortedByDescending { it.totalTimeMs }
            val totalTodayMs = apps.sumOf { it.totalTimeMs }

            // Last 7 days daily summary
            val weeklyPoints = mutableListOf<DailyUsagePoint>()
            for (daysAgo in 6 downTo 0) {
                val dayStart = startOfDaysAgoMs(nowMs, daysAgo)
                val dayEnd = if (daysAgo == 0) nowMs else dayStart + DAY_MS - 1L
                val dayStats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, dayStart, dayEnd)
                    .orEmpty()
                val dayTotal = dayStats.sumOf { it.totalTimeInForeground.coerceAtLeast(0L) }
                var unlocks = 0
                if (daysAgo == 0) {
                    unlocks = todayUnlocks
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val evs = usm.queryEvents(dayStart, dayEnd)
                    if (evs != null) {
                        val e = UsageEvents.Event()
                        while (evs.hasNextEvent()) {
                            evs.getNextEvent(e)
                            if (e.eventType == UsageEvents.Event.KEYGUARD_HIDDEN) unlocks++
                        }
                    }
                }
                val date = Date(dayStart)
                weeklyPoints += DailyUsagePoint(
                    dayKey = dayFmt.format(date),
                    label = weekdayFmt.format(date),
                    totalTimeMs = dayTotal,
                    unlockCount = unlocks,
                )
            }

            // 30-day total
            val monthStart = startOfDaysAgoMs(nowMs, 29)
            val monthlyStats = usm.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, monthStart, nowMs)
                .orEmpty()
            val monthlyTotalMs = monthlyStats.sumOf { it.totalTimeInForeground.coerceAtLeast(0L) }

            NSleepUsageSnapshot(
                hasUsageAccess = true,
                totalTodayMs = totalTodayMs,
                todayUnlocks = todayUnlocks,
                apps = apps,
                weeklyPoints = weeklyPoints,
                monthlyTotalMs = monthlyTotalMs,
                lastUpdatedMs = nowMs,
            )
        }.getOrElse { err ->
            NSleepUsageSnapshot(
                hasUsageAccess = true,
                lastUpdatedMs = nowMs,
                diagnosticMessage = "Unable to query Android usage stats: ${err.message ?: err::class.java.simpleName}"
            )
        }
    }

    fun listLaunchableApps(): List<Pair<String, String>> {
        return runCatching {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, 0)
            resolved
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
                    pkg to label
                }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase(Locale.US) }
        }.getOrDefault(emptyList())
    }

    fun resolveAppLabel(pm: PackageManager = context.packageManager, pkg: String): String {
        return runCatching {
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString().ifBlank { pkg }
        }.getOrDefault(pkg)
    }

    // -------------------------------------------------------------------------
    // Local Persistence (org.json)
    // -------------------------------------------------------------------------

    @Synchronized
    fun loadStore(): NSleepStore {
        val file = storeFile
        if (!file.exists()) return NSleepStore()
        return runCatching {
            val root = JSONObject(file.readText())
            val timers = root.optJSONArray("timers")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    AppTimerRule(
                        id = o.optString("id"),
                        packageName = o.optString("packageName"),
                        appName = o.optString("appName"),
                        dailyLimitMinutes = o.optInt("dailyLimitMinutes", 30).coerceAtLeast(1),
                        warningPercent = o.optInt("warningPercent", 80).coerceIn(50, 99),
                        isPaused = o.optBoolean("isPaused", false),
                        createdAtMs = o.optLong("createdAtMs", 0L),
                    ).takeIf { it.id.isNotBlank() && it.packageName.isNotBlank() }
                }
            }.orEmpty()

            val focusSessions = root.optJSONArray("focusSessions")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val blocked = o.optJSONArray("blockedPackages")?.let { b ->
                        (0 until b.length()).mapNotNull { idx -> b.optString(idx).takeIf { it.isNotBlank() } }
                    }.orEmpty()
                    FocusSessionRecord(
                        id = o.optString("id"),
                        label = o.optString("label", "Focus Session"),
                        durationMinutes = o.optInt("durationMinutes", 25).coerceAtLeast(1),
                        completedAtMs = o.optLong("completedAtMs", 0L),
                        completed = o.optBoolean("completed", true),
                        blockedPackages = blocked,
                    ).takeIf { it.id.isNotBlank() }
                }
            }.orEmpty()

            val focusSchedules = root.optJSONArray("focusSchedules")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val days = o.optJSONArray("daysOfWeek")?.let { d ->
                        (0 until d.length()).map { idx -> d.optInt(idx) }.toSet()
                    } ?: setOf(1, 2, 3, 4, 5)
                    FocusSchedule(
                        id = o.optString("id"),
                        name = o.optString("name", "Schedule"),
                        startHour = o.optInt("startHour", 9).coerceIn(0, 23),
                        startMinute = o.optInt("startMinute", 0).coerceIn(0, 59),
                        endHour = o.optInt("endHour", 12).coerceIn(0, 23),
                        endMinute = o.optInt("endMinute", 0).coerceIn(0, 59),
                        daysOfWeek = days,
                        enabled = o.optBoolean("enabled", true),
                    ).takeIf { it.id.isNotBlank() }
                }
            }.orEmpty()

            val bObj = root.optJSONObject("bedtime")
            val bedtime = if (bObj != null) {
                val days = bObj.optJSONArray("activeDays")?.let { d ->
                    (0 until d.length()).map { idx -> d.optInt(idx) }.toSet()
                } ?: setOf(1, 2, 3, 4, 5, 6, 7)
                BedtimeSchedule(
                    enabled = bObj.optBoolean("enabled", false),
                    bedtimeHour = bObj.optInt("bedtimeHour", 22).coerceIn(0, 23),
                    bedtimeMinute = bObj.optInt("bedtimeMinute", 30).coerceIn(0, 59),
                    wakeHour = bObj.optInt("wakeHour", 6).coerceIn(0, 23),
                    wakeMinute = bObj.optInt("wakeMinute", 30).coerceIn(0, 59),
                    windDownMinutes = bObj.optInt("windDownMinutes", 30).coerceIn(0, 120),
                    activeDays = days,
                    reminderEnabled = bObj.optBoolean("reminderEnabled", true),
                )
            } else BedtimeSchedule()

            val gObj = root.optJSONObject("goals")
            val goals = if (gObj != null) {
                SleepGoalConfig(
                    dailyScreenLimitMinutes = gObj.optInt("dailyScreenLimitMinutes", 180).coerceIn(15, 1440),
                    targetFocusSessionsPerWeek = gObj.optInt("targetFocusSessionsPerWeek", 5).coerceIn(1, 50),
                    maxUnlocksPerDay = gObj.optInt("maxUnlocksPerDay", 60).coerceIn(5, 500),
                )
            } else SleepGoalConfig()

            val notifCounts = mutableMapOf<String, Map<String, Int>>()
            root.optJSONObject("notificationCounts")?.let { ncObj ->
                ncObj.keys().forEach { dayKey ->
                    val inner = ncObj.optJSONObject(dayKey) ?: return@forEach
                    val m = mutableMapOf<String, Int>()
                    inner.keys().forEach { pkg -> m[pkg] = inner.optInt(pkg, 0) }
                    notifCounts[dayKey] = m
                }
            }

            val notifLastTs = mutableMapOf<String, Long>()
            root.optJSONObject("notificationLastTs")?.let { tsObj ->
                tsObj.keys().forEach { pkg -> notifLastTs[pkg] = tsObj.optLong(pkg, 0L) }
            }

            val sObj = root.optJSONObject("settings")
            val settings = if (sObj != null) {
                NSleepSettings(
                    trackNotificationCounts = sObj.optBoolean("trackNotificationCounts", true),
                    timerWarningsEnabled = sObj.optBoolean("timerWarningsEnabled", true),
                    dailyGoalAlertsEnabled = sObj.optBoolean("dailyGoalAlertsEnabled", true),
                    showSecondsInCharts = sObj.optBoolean("showSecondsInCharts", false),
                )
            } else NSleepSettings()

            NSleepStore(
                timers = timers,
                focusSessions = focusSessions,
                focusSchedules = focusSchedules,
                bedtime = bedtime,
                goals = goals,
                notificationCounts = notifCounts,
                notificationLastTs = notifLastTs,
                settings = settings,
            )
        }.getOrDefault(NSleepStore())
    }

    @Synchronized
    fun saveStore(store: NSleepStore) {
        runCatching {
            val root = JSONObject()
            root.put("timers", JSONArray().apply {
                store.timers.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("packageName", t.packageName)
                        put("appName", t.appName)
                        put("dailyLimitMinutes", t.dailyLimitMinutes)
                        put("warningPercent", t.warningPercent)
                        put("isPaused", t.isPaused)
                        put("createdAtMs", t.createdAtMs)
                    })
                }
            })
            root.put("focusSessions", JSONArray().apply {
                store.focusSessions.take(100).forEach { f ->
                    put(JSONObject().apply {
                        put("id", f.id)
                        put("label", f.label)
                        put("durationMinutes", f.durationMinutes)
                        put("completedAtMs", f.completedAtMs)
                        put("completed", f.completed)
                        put("blockedPackages", JSONArray(f.blockedPackages))
                    })
                }
            })
            root.put("focusSchedules", JSONArray().apply {
                store.focusSchedules.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("startHour", s.startHour)
                        put("startMinute", s.startMinute)
                        put("endHour", s.endHour)
                        put("endMinute", s.endMinute)
                        put("daysOfWeek", JSONArray(s.daysOfWeek.sorted()))
                        put("enabled", s.enabled)
                    })
                }
            })
            root.put("bedtime", JSONObject().apply {
                put("enabled", store.bedtime.enabled)
                put("bedtimeHour", store.bedtime.bedtimeHour)
                put("bedtimeMinute", store.bedtime.bedtimeMinute)
                put("wakeHour", store.bedtime.wakeHour)
                put("wakeMinute", store.bedtime.wakeMinute)
                put("windDownMinutes", store.bedtime.windDownMinutes)
                put("activeDays", JSONArray(store.bedtime.activeDays.sorted()))
                put("reminderEnabled", store.bedtime.reminderEnabled)
            })
            root.put("goals", JSONObject().apply {
                put("dailyScreenLimitMinutes", store.goals.dailyScreenLimitMinutes)
                put("targetFocusSessionsPerWeek", store.goals.targetFocusSessionsPerWeek)
                put("maxUnlocksPerDay", store.goals.maxUnlocksPerDay)
            })
            root.put("notificationCounts", JSONObject().apply {
                // Retain last 14 days only
                store.notificationCounts.entries.sortedByDescending { it.key }.take(14).forEach { (day, map) ->
                    put(day, JSONObject().apply {
                        map.forEach { (pkg, cnt) -> put(pkg, cnt) }
                    })
                }
            })
            root.put("notificationLastTs", JSONObject().apply {
                store.notificationLastTs.forEach { (pkg, ts) -> put(pkg, ts) }
            })
            root.put("settings", JSONObject().apply {
                put("trackNotificationCounts", store.settings.trackNotificationCounts)
                put("timerWarningsEnabled", store.settings.timerWarningsEnabled)
                put("dailyGoalAlertsEnabled", store.settings.dailyGoalAlertsEnabled)
                put("showSecondsInCharts", store.settings.showSecondsInCharts)
            })
            storeFile.parentFile?.mkdirs()
            storeFile.writeText(root.toString())
        }
    }

    // -------------------------------------------------------------------------
    // Store Mutations
    // -------------------------------------------------------------------------

    fun upsertTimer(packageName: String, appName: String, dailyLimitMinutes: Int, warningPercent: Int = 80): NSleepStore {
        val current = loadStore()
        val existing = current.timers.firstOrNull { it.packageName == packageName }
        val updated = if (existing != null) {
            current.timers.map {
                if (it.packageName == packageName) it.copy(
                    appName = appName,
                    dailyLimitMinutes = dailyLimitMinutes.coerceAtLeast(1),
                    warningPercent = warningPercent.coerceIn(50, 99),
                ) else it
            }
        } else {
            current.timers + AppTimerRule(
                id = UUID.randomUUID().toString(),
                packageName = packageName,
                appName = appName,
                dailyLimitMinutes = dailyLimitMinutes.coerceAtLeast(1),
                warningPercent = warningPercent.coerceIn(50, 99),
            )
        }
        return current.copy(timers = updated).also(::saveStore)
    }

    fun toggleTimerPaused(timerId: String): NSleepStore {
        val current = loadStore()
        val updated = current.timers.map { if (it.id == timerId) it.copy(isPaused = !it.isPaused) else it }
        return current.copy(timers = updated).also(::saveStore)
    }

    fun removeTimer(timerId: String): NSleepStore {
        val current = loadStore()
        return current.copy(timers = current.timers.filterNot { it.id == timerId }).also(::saveStore)
    }

    fun recordFocusSession(label: String, durationMinutes: Int, completed: Boolean, blockedPackages: List<String> = emptyList()): NSleepStore {
        val current = loadStore()
        val entry = FocusSessionRecord(
            id = UUID.randomUUID().toString(),
            label = label.ifBlank { "Focus Session" },
            durationMinutes = durationMinutes.coerceAtLeast(1),
            completedAtMs = System.currentTimeMillis(),
            completed = completed,
            blockedPackages = blockedPackages,
        )
        return current.copy(focusSessions = listOf(entry) + current.focusSessions.take(99)).also(::saveStore)
    }

    fun upsertFocusSchedule(schedule: FocusSchedule): NSleepStore {
        val current = loadStore()
        val exists = current.focusSchedules.any { it.id == schedule.id }
        val updated = if (exists) {
            current.focusSchedules.map { if (it.id == schedule.id) schedule else it }
        } else {
            current.focusSchedules + schedule
        }
        return current.copy(focusSchedules = updated).also(::saveStore)
    }

    fun removeFocusSchedule(id: String): NSleepStore {
        val current = loadStore()
        return current.copy(focusSchedules = current.focusSchedules.filterNot { it.id == id }).also(::saveStore)
    }

    fun updateBedtime(schedule: BedtimeSchedule): NSleepStore {
        val updated = loadStore().copy(bedtime = schedule).also(::saveStore)
        NSleepReminderWorker.scheduleBedtimeReminders(context, schedule)
        return updated
    }

    fun updateGoals(goals: SleepGoalConfig): NSleepStore =
        loadStore().copy(goals = goals).also(::saveStore)

    fun updateSettings(settings: NSleepSettings): NSleepStore =
        loadStore().copy(settings = settings).also(::saveStore)

    fun recordNotificationCount(packageName: String, timestampMs: Long = System.currentTimeMillis()): NSleepStore {
        val current = loadStore()
        val dayKey = dayFmt.format(Date(timestampMs))
        val dayMap = current.notificationCounts[dayKey].orEmpty().toMutableMap()
        dayMap[packageName] = (dayMap[packageName] ?: 0) + 1
        val nextCounts = current.notificationCounts.toMutableMap().apply { put(dayKey, dayMap) }
        val nextLast = current.notificationLastTs.toMutableMap().apply { put(packageName, timestampMs) }
        return current.copy(notificationCounts = nextCounts, notificationLastTs = nextLast).also(::saveStore)
    }

    fun todayNotificationSummary(store: NSleepStore = loadStore(), nowMs: Long = System.currentTimeMillis()): List<NotificationAppCount> {
        val dayKey = dayFmt.format(Date(nowMs))
        val map = store.notificationCounts[dayKey].orEmpty()
        val pm = context.packageManager
        return map.entries
            .map { (pkg, count) ->
                NotificationAppCount(
                    packageName = pkg,
                    appName = resolveAppLabel(pm, pkg),
                    countToday = count,
                    lastTimestampMs = store.notificationLastTs[pkg] ?: 0L,
                )
            }
            .sortedByDescending { it.countToday }
    }

    fun resetAllData(): NSleepStore {
        NSleepReminderWorker.cancelBedtimeReminders(context)
        if (storeFile.exists()) storeFile.delete()
        return NSleepStore()
    }

    fun computeAchievements(store: NSleepStore, snapshot: NSleepUsageSnapshot, nowMs: Long = System.currentTimeMillis()): List<AchievementItem> {
        val weekAgoMs = nowMs - 7L * DAY_MS
        val focusThisWeek = store.focusSessions.count { it.completed && it.completedAtMs >= weekAgoMs }
        val totalFocus = store.focusSessions.count { it.completed }
        val underLimitToday = snapshot.hasUsageAccess &&
            snapshot.totalTodayMs > 0L &&
            (snapshot.totalTodayMs / 60_000L) <= store.goals.dailyScreenLimitMinutes
        val underUnlocksToday = snapshot.hasUsageAccess &&
            snapshot.todayUnlocks in 1..store.goals.maxUnlocksPerDay

        return listOf(
            AchievementItem(
                id = "first_focus",
                title = "First Focus Session",
                description = "Complete 1 real focus session in N Sleep.",
                unlocked = totalFocus >= 1,
                progressLabel = "$totalFocus / 1 completed",
            ),
            AchievementItem(
                id = "weekly_focus",
                title = "Weekly Focus Target",
                description = "Hit your weekly focus session goal.",
                unlocked = focusThisWeek >= store.goals.targetFocusSessionsPerWeek,
                progressLabel = "$focusThisWeek / ${store.goals.targetFocusSessionsPerWeek} this week",
            ),
            AchievementItem(
                id = "screen_goal",
                title = "Mindful Day",
                description = "Stay within your daily screen-time target (requires Usage Access).",
                unlocked = underLimitToday,
                progressLabel = if (!snapshot.hasUsageAccess) "Usage Access required" else "${snapshot.totalTodayMs / 60_000L} / ${store.goals.dailyScreenLimitMinutes} min",
            ),
            AchievementItem(
                id = "unlock_goal",
                title = "Calm Unlocks",
                description = "Keep daily screen unlocks within your goal.",
                unlocked = underUnlocksToday,
                progressLabel = if (!snapshot.hasUsageAccess) "Usage Access required" else "${snapshot.todayUnlocks} / ${store.goals.maxUnlocksPerDay} unlocks",
            ),
            AchievementItem(
                id = "bedtime_ready",
                title = "Bedtime Planner",
                description = "Enable a real bedtime reminder schedule.",
                unlocked = store.bedtime.enabled,
                progressLabel = if (store.bedtime.enabled) "Active" else "Not configured",
            ),
            AchievementItem(
                id = "timer_guard",
                title = "Timer Set",
                description = "Create at least one daily app timer.",
                unlocked = store.timers.isNotEmpty(),
                progressLabel = "${store.timers.size} timer(s)",
            ),
        )
    }

    // -------------------------------------------------------------------------
    // Real CSV / JSON Export
    // -------------------------------------------------------------------------

    fun exportReportCsv(snapshot: NSleepUsageSnapshot, store: NSleepStore): Result<File> = runCatching {
        val dir = NManagerStorage.exportsDir(context)
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = File(dir, "n_sleep_report_$ts.csv")
        val sb = StringBuilder()
        sb.appendLine("section,label,package,value_ms_or_count,extra")
        sb.appendLine("summary,usage_access_granted,,${if (snapshot.hasUsageAccess) 1 else 0},")
        sb.appendLine("summary,today_screen_time_ms,,${snapshot.totalTodayMs},${formatDuration(snapshot.totalTodayMs)}")
        sb.appendLine("summary,today_unlocks,,${snapshot.todayUnlocks},")
        snapshot.apps.forEach { app ->
            sb.appendLine("app_usage,${csvEscape(app.appName)},${csvEscape(app.packageName)},${app.totalTimeMs},launches=${app.launchCount}")
        }
        snapshot.weeklyPoints.forEach { pt ->
            sb.appendLine("daily,${pt.dayKey},${pt.label},${pt.totalTimeMs},unlocks=${pt.unlockCount}")
        }
        todayNotificationSummary(store).forEach { n ->
            sb.appendLine("notification_count,${csvEscape(n.appName)},${csvEscape(n.packageName)},${n.countToday},")
        }
        store.timers.forEach { t ->
            sb.appendLine("timer,${csvEscape(t.appName)},${csvEscape(t.packageName)},${t.dailyLimitMinutes},paused=${t.isPaused}")
        }
        store.focusSessions.forEach { f ->
            sb.appendLine("focus_session,${csvEscape(f.label)},,${f.durationMinutes},completed=${f.completed}")
        }
        out.writeText(sb.toString())
        out
    }

    fun exportReportJson(snapshot: NSleepUsageSnapshot, store: NSleepStore): Result<File> = runCatching {
        val dir = NManagerStorage.exportsDir(context)
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = File(dir, "n_sleep_report_$ts.json")
        val root = JSONObject().apply {
            put("exportedAtMs", System.currentTimeMillis())
            put("hasUsageAccess", snapshot.hasUsageAccess)
            put("todayTotalMs", snapshot.totalTodayMs)
            put("todayUnlocks", snapshot.todayUnlocks)
            put("monthlyTotalMs", snapshot.monthlyTotalMs)
            put("apps", JSONArray().apply {
                snapshot.apps.forEach { a ->
                    put(JSONObject().apply {
                        put("packageName", a.packageName)
                        put("appName", a.appName)
                        put("totalTimeMs", a.totalTimeMs)
                        put("launchCount", a.launchCount)
                    })
                }
            })
            put("weekly", JSONArray().apply {
                snapshot.weeklyPoints.forEach { pt ->
                    put(JSONObject().apply {
                        put("dayKey", pt.dayKey)
                        put("label", pt.label)
                        put("totalTimeMs", pt.totalTimeMs)
                        put("unlockCount", pt.unlockCount)
                    })
                }
            })
            put("notificationCountsToday", JSONArray().apply {
                todayNotificationSummary(store).forEach { n ->
                    put(JSONObject().apply {
                        put("packageName", n.packageName)
                        put("appName", n.appName)
                        put("countToday", n.countToday)
                    })
                }
            })
            put("timersCount", store.timers.size)
            put("focusSessionsCount", store.focusSessions.size)
            put("bedtimeEnabled", store.bedtime.enabled)
        }
        out.writeText(root.toString(2))
        out
    }

    private fun csvEscape(raw: String): String {
        val safe = raw.replace("\"", "\"\"")
        return if (safe.contains(',') || safe.contains('"') || safe.contains('\n')) "\"$safe\"" else safe
    }

    companion object {
        const val DAY_MS = 86_400_000L

        const val ANDROID_LIMITATION_NOTE =
            "On standard Android without Device Admin, root, or Accessibility Services, apps cannot forcefully block or terminate other apps. N Sleep provides real usage tracking, timer warnings, focus timers, and bedtime reminders cleanly via Android APIs."

        fun formatDuration(ms: Long): String {
            if (ms <= 0L) return "0m"
            val totalMinutes = ms / 60_000L
            val hours = totalMinutes / 60L
            val minutes = totalMinutes % 60L
            return when {
                hours > 0 -> "${hours}h ${minutes}m"
                totalMinutes > 0 -> "${minutes}m"
                else -> "${(ms / 1000L).coerceAtLeast(1)}s"
            }
        }

        fun formatTimeOfDay(hour: Int, minute: Int): String =
            String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

        fun startOfDayMs(nowMs: Long): Long = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        fun startOfDaysAgoMs(nowMs: Long, daysAgo: Int): Long = Calendar.getInstance().apply {
            timeInMillis = startOfDayMs(nowMs)
            add(Calendar.DAY_OF_YEAR, -daysAgo)
        }.timeInMillis
    }
}
