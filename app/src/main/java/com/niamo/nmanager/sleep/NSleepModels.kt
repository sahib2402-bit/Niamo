package com.niamo.nmanager.sleep

data class NSleepPermissionState(
    val hasUsageAccess: Boolean,
    val hasNotificationAccess: Boolean,
    val hasPostNotifications: Boolean,
)

data class AppUsageEntry(
    val packageName: String,
    val appName: String,
    val totalTimeMs: Long,
    val launchCount: Int,
    val lastTimeUsedMs: Long,
    val categoryLabel: String = "App",
)

data class DailyUsagePoint(
    val dayKey: String, // yyyy-MM-dd
    val label: String,  // Mon, Tue, ...
    val totalTimeMs: Long,
    val unlockCount: Int,
)

data class NSleepUsageSnapshot(
    val hasUsageAccess: Boolean,
    val totalTodayMs: Long = 0L,
    val todayUnlocks: Int = 0,
    val apps: List<AppUsageEntry> = emptyList(),
    val weeklyPoints: List<DailyUsagePoint> = emptyList(),
    val monthlyTotalMs: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val diagnosticMessage: String? = null,
)

data class AppTimerRule(
    val id: String,
    val packageName: String,
    val appName: String,
    val dailyLimitMinutes: Int,
    val warningPercent: Int = 80,
    val isPaused: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class FocusSessionRecord(
    val id: String,
    val label: String,
    val durationMinutes: Int,
    val completedAtMs: Long,
    val completed: Boolean,
    val blockedPackages: List<String> = emptyList(),
)

data class FocusSchedule(
    val id: String,
    val name: String,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val daysOfWeek: Set<Int>, // 1=Mon..7=Sun
    val enabled: Boolean = true,
)

data class BedtimeSchedule(
    val enabled: Boolean = false,
    val bedtimeHour: Int = 22,
    val bedtimeMinute: Int = 30,
    val wakeHour: Int = 6,
    val wakeMinute: Int = 30,
    val windDownMinutes: Int = 30,
    val activeDays: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val reminderEnabled: Boolean = true,
)

data class SleepGoalConfig(
    val dailyScreenLimitMinutes: Int = 180,
    val targetFocusSessionsPerWeek: Int = 5,
    val maxUnlocksPerDay: Int = 60,
)

data class AchievementItem(
    val id: String,
    val title: String,
    val description: String,
    val unlocked: Boolean,
    val progressLabel: String,
)

data class NotificationAppCount(
    val packageName: String,
    val appName: String,
    val countToday: Int,
    val lastTimestampMs: Long,
)

data class NSleepSettings(
    val trackNotificationCounts: Boolean = true,
    val timerWarningsEnabled: Boolean = true,
    val dailyGoalAlertsEnabled: Boolean = true,
    val showSecondsInCharts: Boolean = false,
)

data class NSleepStore(
    val timers: List<AppTimerRule> = emptyList(),
    val focusSessions: List<FocusSessionRecord> = emptyList(),
    val focusSchedules: List<FocusSchedule> = emptyList(),
    val bedtime: BedtimeSchedule = BedtimeSchedule(),
    val goals: SleepGoalConfig = SleepGoalConfig(),
    val notificationCounts: Map<String, Map<String, Int>> = emptyMap(), // dayKey -> (pkg -> count)
    val notificationLastTs: Map<String, Long> = emptyMap(), // pkg -> timestamp
    val settings: NSleepSettings = NSleepSettings(),
)
