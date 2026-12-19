package com.niamo.nmanager.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.cleaner.NCleanerEngine
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext

enum class ThreatScanMode(val label: String, val description: String) {
    QUICK("Quick Scan", "Downloads & N Manager APK folders"),
    FULL("Full Scan", "Accessible storage & supported executables"),
    INSTALLED_APPS("Installed Apps", "Permissions, signatures & metadata"),
    APK_FILE("APK Scan", "Deep inspection of a single APK"),
    CUSTOM_FOLDER("Custom Folder", "Scan any selected directory")
}

enum class ThreatRiskLevel(val label: String) {
    CLEAN("Clean"),
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    CRITICAL("Critical")
}

data class ThreatFinding(
    val id: String,
    val displayName: String,
    val targetPath: String,
    val packageName: String? = null,
    val sha256: String,
    val riskScore: Int,
    val riskLevel: ThreatRiskLevel,
    val reasons: List<String>,
    val certificateInfo: String? = null,
    val isQuarantinable: Boolean,
    val isInstalledApp: Boolean = false
)

data class ThreatScanReport(
    val mode: ThreatScanMode,
    val timestampMs: Long,
    val filesScanned: Int,
    val appsScanned: Int,
    val findings: List<ThreatFinding>,
    val engineVersion: String = "N-Guard Local Heuristic v1.0",
    val summaryNote: String
) {
    val overallRiskScore: Int get() = findings.maxOfOrNull { it.riskScore } ?: 0
    val suspiciousCount: Int get() = findings.count { it.riskLevel != ThreatRiskLevel.CLEAN }
    fun formattedDate(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestampMs))
}

data class ScanHistoryRecord(
    val timestampMs: Long,
    val modeLabel: String,
    val filesScanned: Int,
    val appsScanned: Int,
    val suspiciousCount: Int,
    val maxRiskScore: Int
) {
    fun formattedDate(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestampMs))
}

data class QuarantineItem(
    val id: String,
    val originalPath: String,
    val originalName: String,
    val quarantinedPath: String,
    val sha256: String,
    val quarantinedAtMs: Long,
    val reason: String
)

object NThreatScannerEngine {
    const val ENGINE_VERSION = "N-Guard Local Signature & Heuristic v1.0"
    private const val MAX_SCAN_FILES = 1500
    private const val MAX_HASH_FILE_SIZE = 100L * 1024L * 1024L

    // Built-in harmless test indicator (standard EICAR anti-malware test file SHA-256)
    val BUILT_IN_MALWARE_HASHES: Map<String, String> = mapOf(
        "275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f" to "EICAR-Test-File (standard harmless verification signature)"
    )

    private val HIGH_RISK_PERMISSIONS = mapOf(
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to (35 to "Requests Accessibility control over UI actions"),
        "android.permission.BIND_DEVICE_ADMIN" to (35 to "Requests Device Administrator privileges"),
        "android.permission.SEND_SMS" to (28 to "Can send SMS messages (potential toll/phishing risk)"),
        "android.permission.READ_SMS" to (25 to "Can read incoming SMS / OTP messages"),
        "android.permission.RECEIVE_SMS" to (22 to "Can intercept incoming SMS messages"),
        "android.permission.READ_CALL_LOG" to (22 to "Reads device call history"),
        "android.permission.REQUEST_INSTALL_PACKAGES" to (20 to "Can prompt installation of external APKs"),
        "android.permission.SYSTEM_ALERT_WINDOW" to (18 to "Can draw overlays above other apps"),
        "android.permission.RECORD_AUDIO" to (12 to "Can record microphone audio"),
        "android.permission.CAMERA" to (8 to "Can access device camera"),
        "android.permission.READ_CONTACTS" to (12 to "Can read contact list"),
        "android.permission.MANAGE_EXTERNAL_STORAGE" to (15 to "Broad All Files Access permission")
    )

    private val supportedExtensions = setOf(
        "apk", "apks", "xapk", "dex", "so", "elf", "sh", "bat", "exe", "dll", "jar", "zip", "pdf", "txt", "com"
    )

    fun riskLevelForScore(score: Int): ThreatRiskLevel = when {
        score >= 75 -> ThreatRiskLevel.CRITICAL
        score >= 50 -> ThreatRiskLevel.HIGH
        score >= 25 -> ThreatRiskLevel.MEDIUM
        score >= 10 -> ThreatRiskLevel.LOW
        else -> ThreatRiskLevel.CLEAN
    }

    fun analyzeMagicHeader(file: File): Pair<String, Boolean> {
        val header = ByteArray(8)
        val n = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        if (n <= 0) return "empty" to false
        val ext = file.extension.lowercase(Locale.ROOT)
        val detected = when {
            n >= 4 && header[0] == 0x7F.toByte() && header[1] == 'E'.code.toByte() &&
                header[2] == 'L'.code.toByte() && header[3] == 'F'.code.toByte() -> "ELF binary"
            n >= 4 && header[0] == 'd'.code.toByte() && header[1] == 'e'.code.toByte() &&
                header[2] == 'x'.code.toByte() && header[3] == '\n'.code.toByte() -> "DEX bytecode"
            n >= 2 && header[0] == 'M'.code.toByte() && header[1] == 'Z'.code.toByte() -> "PE/Windows EXE"
            n >= 2 && header[0] == '#'.code.toByte() && header[1] == '!'.code.toByte() -> "Shell script"
            n >= 4 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte() &&
                header[2] == 3.toByte() && header[3] == 4.toByte() -> "ZIP/APK archive"
            else -> "data"
        }
        val disguisedMedia = ext in setOf("jpg", "jpeg", "png", "gif", "webp", "mp3", "mp4", "txt", "pdf") &&
            detected in setOf("ELF binary", "DEX bytecode", "PE/Windows EXE", "Shell script")
        return detected to disguisedMedia
    }

    suspend fun runScan(
        context: Context,
        mode: ThreatScanMode,
        customTarget: File? = null,
        customMalwareHashes: Set<String> = emptySet(),
        trustedHashes: Set<String> = emptySet(),
        onProgress: (String, Int) -> Unit = { _, _ -> }
    ): ThreatScanReport = withContext(Dispatchers.IO) {
        val dbHashes = BUILT_IN_MALWARE_HASHES.keys + customMalwareHashes.map { it.lowercase(Locale.ROOT) }
        val trustedLower = trustedHashes.map { it.lowercase(Locale.ROOT) }.toSet()
        val findings = ArrayList<ThreatFinding>()
        var filesScanned = 0
        var appsScanned = 0

        suspend fun inspectFile(file: File) {
            if (!file.exists() || !file.isFile) return
            coroutineContext.ensureActive()
            filesScanned++
            val sha = if (file.length() <= MAX_HASH_FILE_SIZE) {
                runCatching { NCleanerEngine.sha256Full(file) }.getOrDefault("")
            } else ""
            if (sha.isNotEmpty() && sha in trustedLower) return

            val reasons = ArrayList<String>()
            var score = 0
            var certSummary: String? = null
            var pkgName: String? = null

            if (sha.isNotEmpty() && sha in dbHashes) {
                score += 95
                val desc = BUILT_IN_MALWARE_HASHES[sha] ?: "Matched custom user malware hash indicator"
                reasons += "Hash match: $desc"
            }

            val (magicType, disguised) = analyzeMagicHeader(file)
            if (disguised) {
                score += 45
                reasons += "File extension (.${file.extension}) does not match detected magic header ($magicType)"
            }
            if (magicType == "PE/Windows EXE" && file.extension.lowercase(Locale.ROOT) in setOf("apk", "dex")) {
                score += 35
                reasons += "Executable mismatch inside Android package filename"
            }

            if (file.extension.lowercase(Locale.ROOT) in setOf("apk", "apks", "xapk")) {
                val apkEval = inspectApkFile(file)
                pkgName = apkEval.packageName
                certSummary = apkEval.certificateInfo
                score += apkEval.scoreDelta
                reasons.addAll(apkEval.reasons)
            }

            val finalScore = score.coerceIn(0, 100)
            if (finalScore > 0) {
                findings += ThreatFinding(
                    id = "f_${sha.take(10)}_${file.absolutePath.hashCode()}",
                    displayName = file.name,
                    targetPath = file.absolutePath,
                    packageName = pkgName,
                    sha256 = sha,
                    riskScore = finalScore,
                    riskLevel = riskLevelForScore(finalScore),
                    reasons = reasons,
                    certificateInfo = certSummary,
                    isQuarantinable = file.canWrite() && !file.absolutePath.startsWith("/system"),
                    isInstalledApp = false
                )
            }
        }

        when (mode) {
            ThreatScanMode.APK_FILE -> {
                onProgress("Inspecting APK file…", 35)
                if (customTarget != null && customTarget.isFile) {
                    inspectFile(customTarget)
                }
            }
            ThreatScanMode.QUICK -> {
                val targets = listOfNotNull(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    NManagerStorage.apkDir(context),
                    NManagerStorage.extractedApkDir(context),
                    NManagerStorage.exportsDir(context)
                ).filter { it.exists() && it.canRead() }
                val queue = collectCandidateFiles(targets, maxFiles = 300)
                queue.forEachIndexed { idx, f ->
                    if (idx % 10 == 0) onProgress("Scanning ${f.name}…", 10 + (idx * 80 / queue.size.coerceAtLeast(1)))
                    inspectFile(f)
                }
            }
            ThreatScanMode.CUSTOM_FOLDER -> {
                val dir = customTarget
                if (dir != null && dir.exists() && dir.canRead()) {
                    val queue = collectCandidateFiles(listOf(dir), maxFiles = MAX_SCAN_FILES)
                    queue.forEachIndexed { idx, f ->
                        if (idx % 15 == 0) onProgress("Scanning ${f.name}…", 10 + (idx * 80 / queue.size.coerceAtLeast(1)))
                        inspectFile(f)
                    }
                }
            }
            ThreatScanMode.FULL -> {
                val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
                val targets = listOfNotNull(ext, context.filesDir, NManagerStorage.ensureStructure(context).rootDir)
                    .filter { it.exists() && it.canRead() }
                val queue = collectCandidateFiles(targets, maxFiles = MAX_SCAN_FILES)
                queue.forEachIndexed { idx, f ->
                    if (idx % 20 == 0) onProgress("Scanning ${f.name}…", 10 + (idx * 65 / queue.size.coerceAtLeast(1)))
                    inspectFile(f)
                }
                onProgress("Inspecting installed apps…", 82)
                val (appCount, appFindings) = scanInstalledApps(context, dbHashes, trustedLower)
                appsScanned += appCount
                findings += appFindings
            }
            ThreatScanMode.INSTALLED_APPS -> {
                onProgress("Inspecting installed apps…", 35)
                val (appCount, appFindings) = scanInstalledApps(context, dbHashes, trustedLower)
                appsScanned += appCount
                findings += appFindings
            }
        }

        onProgress("Finalizing report…", 100)
        ThreatScanReport(
            mode = mode,
            timestampMs = System.currentTimeMillis(),
            filesScanned = filesScanned,
            appsScanned = appsScanned,
            findings = findings.sortedByDescending { it.riskScore },
            engineVersion = ENGINE_VERSION,
            summaryNote = "Local signature & heuristic analysis only. Cannot detect every malware family or zero-day threat."
        )
    }

    private fun collectCandidateFiles(roots: List<File>, maxFiles: Int): List<File> {
        val out = ArrayList<File>()
        val seen = HashSet<String>()
        fun walk(dir: File, depth: Int) {
            if (depth > 5 || out.size >= maxFiles) return
            val children = dir.listFiles() ?: return
            for (c in children) {
                if (out.size >= maxFiles) break
                if (c.isDirectory) {
                    if ((c.name == "data" || c.name == "obb") && c.parentFile?.name == "Android" && !c.canRead()) continue
                    walk(c, depth + 1)
                } else if (c.isFile) {
                    val ext = c.extension.lowercase(Locale.ROOT)
                    if (ext in supportedExtensions || ext in setOf("jpg", "png", "pdf")) {
                        if (seen.add(c.absolutePath)) out += c
                    }
                }
            }
        }
        roots.forEach { walk(it, 0) }
        return out
    }

    private data class ApkEvalResult(
        val packageName: String?,
        val certificateInfo: String?,
        val scoreDelta: Int,
        val reasons: List<String>
    )

    private fun inspectApkFile(apkFile: File): ApkEvalResult {
        val reasons = ArrayList<String>()
        var score = 0
        var pkg: String? = null
        var certInfo: String? = null

        val verify = runCatching { ApkSigningEngine.verifyApkDetailed(apkFile) }.getOrNull()
        if (verify != null) {
            if (!verify.isVerified) {
                score += 30
                reasons += "APK signature verification failed or unsigned"
            }
            val schemesList = buildList {
                if (verify.v1Scheme) add("v1")
                if (verify.v2Scheme) add("v2")
                if (verify.v3Scheme) add("v3")
                if (verify.v4Scheme) add("v4")
            }
            val schemes = schemesList.joinToString("/").ifBlank { "none" }
            val cert = verify.certificates.firstOrNull()
            certInfo = buildString {
                append("Schemes: $schemes")
                if (cert != null) {
                    append(" • Subject: ${cert.subject.take(48)}")
                    append(" • SHA-256: ${cert.sha256.take(16)}…")
                    if (cert.subject.contains("Android Debug", ignoreCase = true)) {
                        score += 12
                        reasons += "Signed with Android Debug certificate"
                    }
                }
            }
        }

        runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                var hiddenExecs = 0
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    val name = e.name
                    if (name == "AndroidManifest.xml") {
                        val raw = zip.getInputStream(e).readBytes()
                        AxmlParser.parseManifest(raw).getOrNull()?.let { manifest ->
                            pkg = manifest.packageName
                            val perms = manifest.permissions
                            for (perm in perms) {
                                HIGH_RISK_PERMISSIONS[perm]?.let { (weight, note) ->
                                    score += (weight / 2).coerceAtLeast(4)
                                    reasons += "${perm.substringAfterLast('.')}: $note"
                                }
                            }
                        }
                    } else if (name.startsWith("assets/") && (name.endsWith(".dex") || name.endsWith(".so") || name.endsWith(".elf") || name.endsWith(".sh"))) {
                        hiddenExecs++
                    }
                }
                if (hiddenExecs > 0) {
                    score += 20
                    reasons += "Contains $hiddenExecs executable/bytecode file(s) inside assets/"
                }
            }
        }.onFailure {
            score += 15
            reasons += "Malformed or unreadable APK ZIP structure"
        }

        return ApkEvalResult(pkg, certInfo, score.coerceAtMost(85), reasons.distinct().take(8))
    }

    private suspend fun scanInstalledApps(
        context: Context,
        dbHashes: Set<String>,
        trustedLower: Set<String>
    ): Pair<Int, List<ThreatFinding>> {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        @Suppress("DEPRECATION")
        val packages = pm.getInstalledPackages(flags)
        val findings = ArrayList<ThreatFinding>()
        var count = 0

        for (pi in packages) {
            coroutineContext.ensureActive()
            val appInfo = pi.applicationInfo ?: continue
            val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem) continue
            count++

            val reasons = ArrayList<String>()
            var score = 0
            val apkPath = appInfo.sourceDir
            val sha = runCatching {
                val f = File(apkPath)
                if (f.exists() && f.length() <= MAX_HASH_FILE_SIZE) NCleanerEngine.sha256Full(f) else ""
            }.getOrDefault("")
            if (sha.isNotEmpty() && sha in trustedLower) continue
            if (sha.isNotEmpty() && sha in dbHashes) {
                score += 95
                reasons += "APK SHA-256 matches local malware hash indicator"
            }

            val reqPerms = pi.requestedPermissions.orEmpty()
            var permScore = 0
            reqPerms.forEach { perm ->
                HIGH_RISK_PERMISSIONS[perm]?.let { (weight, msg) ->
                    permScore += weight / 2
                    reasons += "${perm.substringAfterLast('.')}: $msg"
                }
            }
            score += permScore.coerceAtMost(60)

            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pi.packageName)
            val certLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val sigCount = pi.signingInfo?.apkContentsSigners?.size ?: 0
                "Signers: $sigCount • v${pi.versionName ?: "—"}"
            } else "v${pi.versionName ?: "—"}"

            val finalScore = score.coerceIn(0, 100)
            if (finalScore >= 20) {
                findings += ThreatFinding(
                    id = "app_${pi.packageName}",
                    displayName = label,
                    targetPath = apkPath,
                    packageName = pi.packageName,
                    sha256 = sha,
                    riskScore = finalScore,
                    riskLevel = riskLevelForScore(finalScore),
                    reasons = reasons.distinct().take(6),
                    certificateInfo = certLabel,
                    isQuarantinable = false,
                    isInstalledApp = true
                )
            }
        }
        return count to findings
    }

    fun quarantineDir(context: Context): File = File(context.filesDir, "quarantine").apply { mkdirs() }
    private fun quarantineIndexFile(context: Context): File = File(quarantineDir(context), "index.json")

    fun quarantineFile(context: Context, finding: ThreatFinding): Result<QuarantineItem> = runCatching {
        val src = File(finding.targetPath)
        require(src.exists() && src.isFile) { "Target file no longer exists." }
        val id = "q_${System.currentTimeMillis()}"
        val dest = File(quarantineDir(context), "$id.qbin")
        src.copyTo(dest, overwrite = true)
        check(dest.exists() && dest.length() == src.length()) { "Quarantine copy failed verification." }
        val removed = src.delete()
        if (!removed) {
            dest.delete()
            error("Could not move original file (permission denied).")
        }
        val item = QuarantineItem(
            id = id,
            originalPath = src.absolutePath,
            originalName = src.name,
            quarantinedPath = dest.absolutePath,
            sha256 = finding.sha256,
            quarantinedAtMs = System.currentTimeMillis(),
            reason = finding.reasons.firstOrNull() ?: "Suspicious indicator"
        )
        val updated = listQuarantine(context) + item
        saveQuarantineIndex(context, updated)
        item
    }

    fun restoreQuarantineItem(context: Context, item: QuarantineItem): Result<File> = runCatching {
        val qFile = File(item.quarantinedPath)
        require(qFile.exists()) { "Quarantined copy missing." }
        val dest = File(item.originalPath)
        dest.parentFile?.mkdirs()
        qFile.copyTo(dest, overwrite = true)
        qFile.delete()
        saveQuarantineIndex(context, listQuarantine(context).filterNot { it.id == item.id })
        dest
    }

    fun deleteQuarantineItem(context: Context, item: QuarantineItem): Boolean {
        val ok = File(item.quarantinedPath).delete()
        saveQuarantineIndex(context, listQuarantine(context).filterNot { it.id == item.id })
        return ok
    }

    fun listQuarantine(context: Context): List<QuarantineItem> {
        val f = quarantineIndexFile(context)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(f.readText()) as? JsonArray ?: return emptyList()
            arr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                QuarantineItem(
                    id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    originalPath = o["orig"]?.jsonPrimitive?.contentOrNull ?: "",
                    originalName = o["name"]?.jsonPrimitive?.contentOrNull ?: "",
                    quarantinedPath = o["qpath"]?.jsonPrimitive?.contentOrNull ?: "",
                    sha256 = o["sha"]?.jsonPrimitive?.contentOrNull ?: "",
                    quarantinedAtMs = o["ts"]?.jsonPrimitive?.longOrNull ?: 0L,
                    reason = o["reason"]?.jsonPrimitive?.contentOrNull ?: ""
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveQuarantineIndex(context: Context, list: List<QuarantineItem>) {
        val json = buildJsonArray {
            list.forEach { i ->
                add(buildJsonObject {
                    put("id", i.id)
                    put("orig", i.originalPath)
                    put("name", i.originalName)
                    put("qpath", i.quarantinedPath)
                    put("sha", i.sha256)
                    put("ts", i.quarantinedAtMs)
                    put("reason", i.reason)
                })
            }
        }.toString()
        quarantineIndexFile(context).writeText(json)
    }

    fun exportFalsePositiveReport(context: Context, finding: ThreatFinding): File {
        val dir = NManagerStorage.exportsDir(context)
        val out = File(dir, "false_positive_${System.currentTimeMillis()}.json")
        val content = buildJsonObject {
            put("type", "false_positive_report")
            put("engine", ENGINE_VERSION)
            put("name", finding.displayName)
            put("path", finding.targetPath)
            put("packageName", finding.packageName ?: "")
            put("sha256", finding.sha256)
            put("riskScore", finding.riskScore)
            put("reasons", finding.reasons.joinToString("; "))
            put("timestampMs", System.currentTimeMillis())
        }.toString()
        out.writeText(content)
        return out
    }

    fun encodeHistory(list: List<ScanHistoryRecord>): String = buildJsonArray {
        list.take(40).forEach { r ->
            add(buildJsonObject {
                put("ts", r.timestampMs)
                put("mode", r.modeLabel)
                put("files", r.filesScanned)
                put("apps", r.appsScanned)
                put("susp", r.suspiciousCount)
                put("risk", r.maxRiskScore)
            })
        }
    }.toString()

    fun decodeHistory(json: String?): List<ScanHistoryRecord> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
            arr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                ScanHistoryRecord(
                    timestampMs = o["ts"]?.jsonPrimitive?.longOrNull ?: 0L,
                    modeLabel = o["mode"]?.jsonPrimitive?.contentOrNull ?: "Scan",
                    filesScanned = o["files"]?.jsonPrimitive?.intOrNull ?: 0,
                    appsScanned = o["apps"]?.jsonPrimitive?.intOrNull ?: 0,
                    suspiciousCount = o["susp"]?.jsonPrimitive?.intOrNull ?: 0,
                    maxRiskScore = o["risk"]?.jsonPrimitive?.intOrNull ?: 0
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeStringList(list: List<String>): String = buildJsonArray {
        list.distinct().forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
    }.toString()

    fun decodeStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
            arr.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
    }
}
