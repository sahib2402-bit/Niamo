package com.niamo.nmanager.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File

data class PrivilegedEnvironmentStatus(
    val shizukuInstalled: Boolean,
    val shizukuBinderAlive: Boolean,
    val shizukuPermissionGranted: Boolean,
    val shizukuVersion: Int?,
    val rootBinaryDetected: Boolean,
    val rootStatusSummary: String
)

object PrivilegedAccessManager {

    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    fun inspectEnvironment(context: Context): PrivilegedEnvironmentStatus {
        val shizukuInstalled = isPackageInstalled(context, SHIZUKU_PACKAGE)
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val permissionGranted = if (binderAlive) {
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        } else false
        val version = if (binderAlive) runCatching { Shizuku.getVersion() }.getOrNull() else null

        val suPaths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/data/adb/magisk/magisk",
            "/data/adb/ksu/bin/ksud",
            "/data/adb/ap/bin/apd"
        )
        val rootBinaryFound = suPaths.any { File(it).exists() }
        val rootSummary = if (rootBinaryFound) {
            "su/root binary detected (requires explicit user approval before any command)"
        } else {
            "Not rooted — N Manager runs cleanly in standard user-space"
        }

        return PrivilegedEnvironmentStatus(
            shizukuInstalled = shizukuInstalled,
            shizukuBinderAlive = binderAlive,
            shizukuPermissionGranted = permissionGranted,
            shizukuVersion = version,
            rootBinaryDetected = rootBinaryFound,
            rootStatusSummary = rootSummary
        )
    }

    fun requestShizukuPermission(requestCode: Int = 1001): Boolean {
        return runCatching {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(requestCode)
                true
            } else false
        }.getOrDefault(false)
    }

    suspend fun checkRootApprovalExplicit(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val proc = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            val code = proc.waitFor()
            if (code == 0) out else throw SecurityException("Root access denied or cancelled (exit=$code)")
        }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }
}
