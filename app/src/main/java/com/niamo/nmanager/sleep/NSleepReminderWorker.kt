package com.niamo.nmanager.sleep

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import java.util.Calendar
import java.util.concurrent.TimeUnit

class NSleepReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val kind = inputData.getString(KEY_KIND) ?: KIND_BEDTIME
        val title = inputData.getString(KEY_TITLE) ?: when (kind) {
            KIND_WIND_DOWN -> "Wind-down time"
            KIND_TIMER -> "App timer reminder"
            KIND_GOAL -> "Daily screen-time check"
            else -> "Bedtime reminder"
        }
        val body = inputData.getString(KEY_BODY) ?: when (kind) {
            KIND_WIND_DOWN -> "Your scheduled wind-down window has started."
            KIND_TIMER -> "One of your app timers is nearing or past its daily limit."
            KIND_GOAL -> "Open N Sleep to review today's real screen time."
            else -> "It's time to rest according to your N Sleep schedule."
        }
        postNotificationIfAllowed(applicationContext, kind.hashCode(), title, body)
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "n_sleep_reminders"
        const val WORK_BEDTIME = "n_sleep_bedtime_reminder"
        const val WORK_WIND_DOWN = "n_sleep_wind_down_reminder"
        const val WORK_TIMER_CHECK = "n_sleep_timer_check"
        const val KEY_KIND = "kind"
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"
        const val KIND_BEDTIME = "bedtime"
        const val KIND_WIND_DOWN = "wind_down"
        const val KIND_TIMER = "timer"
        const val KIND_GOAL = "goal"

        fun hasPostNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "N Sleep Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Bedtime, wind-down, and app timer reminders from N Sleep."
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun postNotificationIfAllowed(
            context: Context,
            notificationId: Int,
            title: String,
            body: String,
        ): Boolean {
            if (!hasPostNotificationPermission(context)) return false
            return runCatching {
                ensureChannel(context)
                val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .build()
                NotificationManagerCompat.from(context).notify(notificationId, notif)
                true
            }.getOrDefault(false)
        }

        fun scheduleBedtimeReminders(context: Context, schedule: BedtimeSchedule) {
            val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
            if (!schedule.enabled || !schedule.reminderEnabled) {
                cancelBedtimeReminders(context)
                return
            }

            val bedtimeDelayMs = computeDelayUntilNext(schedule.bedtimeHour, schedule.bedtimeMinute)
            val bedtimeReq = PeriodicWorkRequestBuilder<NSleepReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(bedtimeDelayMs, TimeUnit.MILLISECONDS)
                .setInputData(
                    workDataOf(
                        KEY_KIND to KIND_BEDTIME,
                        KEY_TITLE to "Bedtime • N Sleep",
                        KEY_BODY to "Scheduled bedtime (${formatTime(schedule.bedtimeHour, schedule.bedtimeMinute)}) has arrived."
                    )
                )
                .build()
            wm.enqueueUniquePeriodicWork(WORK_BEDTIME, ExistingPeriodicWorkPolicy.UPDATE, bedtimeReq)

            if (schedule.windDownMinutes > 0) {
                val totalMin = (schedule.bedtimeHour * 60 + schedule.bedtimeMinute - schedule.windDownMinutes + 1440) % 1440
                val wdDelayMs = computeDelayUntilNext(totalMin / 60, totalMin % 60)
                val wdReq = PeriodicWorkRequestBuilder<NSleepReminderWorker>(24, TimeUnit.HOURS)
                    .setInitialDelay(wdDelayMs, TimeUnit.MILLISECONDS)
                    .setInputData(
                        workDataOf(
                            KEY_KIND to KIND_WIND_DOWN,
                            KEY_TITLE to "Wind-down • N Sleep",
                            KEY_BODY to "Bedtime is in ${schedule.windDownMinutes} min. Start winding down."
                        )
                    )
                    .build()
                wm.enqueueUniquePeriodicWork(WORK_WIND_DOWN, ExistingPeriodicWorkPolicy.UPDATE, wdReq)
            } else {
                wm.cancelUniqueWork(WORK_WIND_DOWN)
            }
        }

        fun cancelBedtimeReminders(context: Context) {
            val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
            wm.cancelUniqueWork(WORK_BEDTIME)
            wm.cancelUniqueWork(WORK_WIND_DOWN)
        }

        fun sendTestReminder(context: Context, title: String, body: String) {
            val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
            val req = OneTimeWorkRequestBuilder<NSleepReminderWorker>()
                .setInputData(
                    workDataOf(
                        KEY_KIND to KIND_GOAL,
                        KEY_TITLE to title,
                        KEY_BODY to body
                    )
                )
                .build()
            wm.enqueueUniqueWork(WORK_TIMER_CHECK, ExistingWorkPolicy.REPLACE, req)
        }

        internal fun computeDelayUntilNext(hour: Int, minute: Int, nowMs: Long = System.currentTimeMillis()): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis <= nowMs) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return (cal.timeInMillis - nowMs).coerceAtLeast(60_000L)
        }

        private fun formatTime(hour: Int, minute: Int): String {
            return String.format(java.util.Locale.US, "%02d:%02d", hour, minute)
        }
    }
}
