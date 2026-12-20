package com.niamo.nmanager.protection

import com.niamo.nmanager.security.AppProtectionEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

data class AssetVerificationResult(
    val verifiedCount: Int,
    val mismatchedPaths: List<String>,
    val missingPaths: List<String>,
    val extraPaths: List<String>,
) {
    val isValid: Boolean
        get() = mismatchedPaths.isEmpty() && missingPaths.isEmpty()
}

/**
 * Real resource & asset analyzer:
 * - Inventories `res/` and `assets/` with SHA-256 hashes.
 * - Flags potentially sensitive configuration assets.
 * - Detects duplicate binary payloads across resources.
 * - Reports potentially unused resource names by cross-referencing DEX strings/XML text
 *   (with explicit reflection warning — never deletes blindly!).
 * - Generates & verifies `asset_integrity.json` SHA-256 manifests.
 */
object NResourceProtectionEngine {

    private val SENSITIVE_EXTENSIONS = setOf(
        "json", "env", "properties", "pem", "key", "p12", "jks", "bks",
        "db", "sqlite", "sqlite3", "cfg", "conf", "ini", "yaml", "yml",
    )

    private val SENSITIVE_NAME_HINTS = listOf(
        "secret", "config", "credential", "token", "key", "auth", "firebase", "google-services", "api",
    )

    fun analyzeApkResources(
        apkFile: File,
        dexReferencedStrings: Set<String> = emptySet(),
    ): ResourceAnalysisReport {
        if (!apkFile.isFile) {
            return ResourceAnalysisReport(0, 0L, 0, 0L, emptyList(), emptyList(), emptyList(), "{}", listOf("APK not found."))
        }
        val resEntries = mutableListOf<ResourceEntryReport>()
        val assetEntries = mutableListOf<ResourceEntryReport>()
        val hashToPaths = mutableMapOf<String, MutableList<String>>()
        val xmlTextCorpus = StringBuilder()

        ZipFile(apkFile).use { zip ->
            zip.entries().asSequence()
                .filter { !it.isDirectory }
                .sortedBy { it.name }
                .forEach { entry ->
                    val name = entry.name
                    val isRes = name.startsWith("res/")
                    val isAsset = name.startsWith("assets/")
                    if (!isRes && !isAsset) return@forEach

                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    val sha = AppProtectionEngine.sha256Hex(bytes)
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val lowerName = name.lowercase(Locale.ROOT)
                    val sensitive = isAsset && (ext in SENSITIVE_EXTENSIONS || SENSITIVE_NAME_HINTS.any { lowerName.contains(it) })

                    val report = ResourceEntryReport(
                        path = name,
                        category = if (isRes) "res" else "assets",
                        sizeBytes = bytes.size.toLong(),
                        sha256 = sha,
                        isSensitiveHint = sensitive,
                    )
                    if (isRes) resEntries.add(report) else assetEntries.add(report)
                    if (bytes.size >= 128) {
                        hashToPaths.getOrPut(sha) { mutableListOf() }.add(name)
                    }
                    if (isRes && ext == "xml" && xmlTextCorpus.length < 512_000) {
                        xmlTextCorpus.append(bytes.decodeToString()).append(' ')
                    }
                }
        }

        val duplicates = hashToPaths.values.filter { it.size > 1 }.sortedByDescending { it.size }.take(20)
        val corpus = xmlTextCorpus.toString()
        val potentiallyUnused = resEntries
            .filter { entry ->
                val baseName = entry.path.substringAfterLast('/').substringBefore('.')
                if (baseName.length < 4 || baseName.startsWith("ic_launcher")) return@filter false
                val inDex = dexReferencedStrings.any { it.contains(baseName, ignoreCase = false) }
                val inXml = corpus.contains(baseName, ignoreCase = false)
                !inDex && !inXml
            }
            .map { it.path.substringAfterLast('/') }
            .distinct()
            .take(40)

        val sensitiveAssets = assetEntries.filter { it.isSensitiveHint }
        val manifestJson = buildIntegrityManifest(apkFile.name, assetEntries)

        val warnings = mutableListOf<String>()
        if (sensitiveAssets.isNotEmpty()) {
            warnings.add("${sensitiveAssets.size} sensitive-looking asset(s) found under assets/. Consider AES-256-GCM encryption.")
        }
        if (duplicates.isNotEmpty()) {
            warnings.add("${duplicates.size} duplicate payload group(s) detected across res/assets.")
        }
        if (potentiallyUnused.isNotEmpty()) {
            warnings.add("${potentiallyUnused.size} resource(s) had no direct name match in XML/DEX strings. Verify reflection or Resources.getIdentifier() before removing.")
        }

        return ResourceAnalysisReport(
            totalResCount = resEntries.size,
            totalResBytes = resEntries.sumOf { it.sizeBytes },
            totalAssetCount = assetEntries.size,
            totalAssetBytes = assetEntries.sumOf { it.sizeBytes },
            duplicateGroups = duplicates,
            sensitiveAssets = sensitiveAssets,
            potentiallyUnusedResNames = potentiallyUnused,
            integrityManifestJson = manifestJson,
            warnings = warnings,
        )
    }

    fun buildIntegrityManifest(apkName: String, assets: List<ResourceEntryReport>): String {
        val root = JSONObject()
        root.put("schema", "nmanager.asset_integrity.v1")
        root.put("apkName", apkName)
        root.put("generatedAt", System.currentTimeMillis())
        val items = JSONArray()
        assets.sortedBy { it.path }.forEach { entry ->
            items.put(
                JSONObject()
                    .put("path", entry.path)
                    .put("sizeBytes", entry.sizeBytes)
                    .put("sha256", entry.sha256),
            )
        }
        root.put("assets", items)
        return root.toString(2)
    }

    fun verifyAssetsAgainstManifest(apkFile: File, manifestJson: String): AssetVerificationResult {
        val root = JSONObject(manifestJson)
        val arr = root.optJSONArray("assets") ?: JSONArray()
        val expected = mutableMapOf<String, String>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            expected[obj.getString("path")] = obj.getString("sha256")
        }

        val actual = mutableMapOf<String, String>()
        ZipFile(apkFile).use { zip ->
            zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.startsWith("assets/") }
                .forEach { entry ->
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    actual[entry.name] = AppProtectionEngine.sha256Hex(bytes)
                }
        }

        val mismatched = mutableListOf<String>()
        val missing = mutableListOf<String>()
        var verified = 0
        expected.forEach { (path, hash) ->
            val current = actual[path]
            when {
                current == null -> missing.add(path)
                !current.equals(hash, ignoreCase = true) -> mismatched.add(path)
                else -> verified++
            }
        }
        val extra = actual.keys.filterNot { it in expected }
        return AssetVerificationResult(
            verifiedCount = verified,
            mismatchedPaths = mismatched,
            missingPaths = missing,
            extraPaths = extra,
        )
    }
}
