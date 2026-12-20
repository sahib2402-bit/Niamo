package com.niamo.nmanager.protection

import java.io.File

data class VmpCompatibilityReport(
    val engineInstalled: Boolean,
    val engineName: String?,
    val engineVersion: String?,
    val statusMessage: String,
    val checklist: List<String>,
)

data class VmpProcessResult(
    val success: Boolean,
    val outputApk: File?,
    val processingMillis: Long,
    val diagnosticMessage: String,
)

/**
 * Integration-ready contract for a genuine, licensed bytecode virtualization SDK.
 * Never ships or registers a mock/fake engine.
 */
interface VmpEngineAdapter {
    val engineName: String
    val engineVersion: String
    fun isCompatible(apkFile: File): Boolean
    fun processApk(sourceApk: File, outputApk: File, configJson: String): VmpProcessResult
}

/**
 * Detects whether a genuine compatible VMP engine adapter is installed/registered.
 * Reports "VMP Engine Not Installed" honestly when none is available.
 */
object NVmpEngineRegistry {
    const val NOT_INSTALLED_MESSAGE = "VMP Engine Not Installed"

    private val registeredAdapters = mutableListOf<VmpEngineAdapter>()

    fun registerAdapter(adapter: VmpEngineAdapter) {
        synchronized(registeredAdapters) {
            if (registeredAdapters.none { it.engineName == adapter.engineName }) {
                registeredAdapters.add(adapter)
            }
        }
    }

    fun installedAdapter(): VmpEngineAdapter? = synchronized(registeredAdapters) {
        registeredAdapters.firstOrNull()
    }

    fun inspectCompatibility(apkFile: File?): VmpCompatibilityReport {
        val adapter = installedAdapter()
        return if (adapter == null) {
            VmpCompatibilityReport(
                engineInstalled = false,
                engineName = null,
                engineVersion = null,
                statusMessage = NOT_INSTALLED_MESSAGE,
                checklist = listOf(
                    "Licensed VMP SDK binary or plugin: Not detected",
                    "Target APK selected: ${apkFile?.name ?: "None"}",
                    "Interface contract ready: VmpEngineAdapter",
                    "Runtime startup & crash validation hook: Standby (requires real engine output)",
                    "Note: N Manager never fakes virtualization or reports unverified VMP success.",
                ),
            )
        } else {
            val ok = apkFile != null && adapter.isCompatible(apkFile)
            VmpCompatibilityReport(
                engineInstalled = true,
                engineName = adapter.engineName,
                engineVersion = adapter.engineVersion,
                statusMessage = if (ok) "Engine Ready: ${adapter.engineName}" else "Engine Installed — verify APK compatibility",
                checklist = listOf(
                    "Registered adapter: ${adapter.engineName} v${adapter.engineVersion}",
                    "APK compatibility check: ${if (ok) "PASS" else "Select compatible APK"}",
                ),
            )
        }
    }
}
