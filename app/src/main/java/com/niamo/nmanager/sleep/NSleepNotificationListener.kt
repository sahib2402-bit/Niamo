package com.niamo.nmanager.sleep

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Optional, privacy-respecting notification counter for N Sleep.
 *
 * Strictly records ONLY the posting package name and timestamp count locally.
 * Never reads, stores, or transmits notification titles, message bodies, or extras.
 */
class NSleepNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg.isBlank() || pkg == packageName) return
        // Ignore ongoing silent media/system notifications to avoid skewing alert counts.
        if (sbn.isOngoing) return
        runCatching {
            val engine = NSleepEngine(applicationContext)
            if (engine.loadStore().settings.trackNotificationCounts) {
                engine.recordNotificationCount(pkg, sbn.postTime)
            }
        }
    }

    companion object {
        fun isAccessGranted(context: Context): Boolean {
            return runCatching {
                val flat = Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners"
                ) ?: return@runCatching false
                val target = ComponentName(context, NSleepNotificationListener::class.java)
                flat.split(':').any { raw ->
                    val cn = ComponentName.unflattenFromString(raw.trim())
                    cn != null && cn.packageName == target.packageName && cn.className == target.className
                }
            }.getOrDefault(false)
        }
    }
}
