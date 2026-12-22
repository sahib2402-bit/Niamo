package com.niamo.nmanager.apk

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.AxmlParser
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

enum class StartupCheckSeverity { PASS, WARN, FAIL }

data class StartupCheckItem(
    val id: String,
    val title: String,
    val severity: StartupCheckSeverity,
    val detail: String
)

data class StartupValidationReport(
    val packageName: String,
    val applicationClass: String?,
    val launcherActivities: List<String>,
    val providerCount: Int,
    val serviceCount: Int,
    val receiverCount: Int,
    val metaDataCount: Int,
    val dexFileCount: Int,
    val nativeLibCount: Int,
    val arscAligned: Boolean,
    val signatureBoundHints: List<String>,
    val checks: List<StartupCheckItem>,
    val isStartupSafe: Boolean
) {
    fun summaryLine(): String {
        val fails = checks.count { it.severity == StartupCheckSeverity.FAIL }
        val warns = checks.count { it.severity == StartupCheckSeverity.WARN }
        return when {
            fails > 0 -> "$fails startup failure(s), $warns warning(s)"
            warns > 0 -> "Startup intact ($warns compatibility warning(s))"
            else -> "Startup intact (${checks.size}/${checks.size} checks passed)"
        }
    }
}

/**
 * Validates that a rebuilt or modified APK retains every startup-critical component
 * required to move past the splash screen on Android.
 */
object ApkStartupValidator {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private val DEX_NAME_REGEX = Regex("""^classes(\d*)\.dex$""")

    private val SIGNATURE_OR_PACKAGE_SDK_MARKERS = listOf(
        "com.google.firebase" to "Firebase SDK (may require matching package/SHA-1)",
        "com.google.android.gms.version" to "Google Play Services (verify package/signature binding)",
        "com.google.android.play.billingclient" to "Google Play Billing (signature-verified)",
        "com.facebook.sdk.ApplicationId" to "Facebook SDK (checks key hash & package)",
        "androidx.startup.InitializationProvider" to "AndroidX App Startup initializer",
        "com.google.android.gms.ads" to "AdMob SDK (checks App ID & package)"
    )

    fun validate(rebuiltApk: File, originalApk: File? = null): StartupValidationReport {
        val checks = mutableListOf<StartupCheckItem>()
        if (!rebuiltApk.exists() || !rebuiltApk.isFile) {
            return StartupValidationReport(
                packageName = "",
                applicationClass = null,
                launcherActivities = emptyList(),
                providerCount = 0,
                serviceCount = 0,
                receiverCount = 0,
                metaDataCount = 0,
                dexFileCount = 0,
                nativeLibCount = 0,
                arscAligned = false,
                signatureBoundHints = emptyList(),
                checks = listOf(StartupCheckItem("file", "APK File", StartupCheckSeverity.FAIL, "APK file does not exist.")),
                isStartupSafe = false
            )
        }

        val zip = runCatching { ZipFile(rebuiltApk) }.getOrElse { err ->
            return StartupValidationReport(
                packageName = "",
                applicationClass = null,
                launcherActivities = emptyList(),
                providerCount = 0,
                serviceCount = 0,
                receiverCount = 0,
                metaDataCount = 0,
                dexFileCount = 0,
                nativeLibCount = 0,
                arscAligned = false,
                signatureBoundHints = emptyList(),
                checks = listOf(StartupCheckItem("zip", "ZIP Container", StartupCheckSeverity.FAIL, "Invalid ZIP: ${err.message}")),
                isStartupSafe = false
            )
        }

        zip.use { zf ->
            val manifestEntry = zf.getEntry("AndroidManifest.xml")
            if (manifestEntry == null) {
                checks += StartupCheckItem("manifest", "AndroidManifest.xml", StartupCheckSeverity.FAIL, "Missing AndroidManifest.xml.")
                return StartupValidationReport("", null, emptyList(), 0, 0, 0, 0, 0, 0, false, emptyList(), checks, false)
            }

            val manifestBytes = zf.getInputStream(manifestEntry).use { it.readBytes() }
            val arscEntry = zf.getEntry("resources.arsc")
            val arscBytes = arscEntry?.let { zf.getInputStream(it).use { s -> s.readBytes() } }
            val arscTable = arscBytes?.let { runCatching { ArscParser.parse(it, maxEntries = Int.MAX_VALUE).getOrNull() }.getOrNull() }
            val parsedManifest = AxmlParser.parseManifest(manifestBytes, arscTable?.idToRefMap ?: emptyMap()).getOrElse { err ->
                checks += StartupCheckItem("axml", "Manifest Binary XML", StartupCheckSeverity.FAIL, "Unable to decode AndroidManifest.xml: ${err.message}")
                return StartupValidationReport("", null, emptyList(), 0, 0, 0, 0, 0, 0, false, emptyList(), checks, false)
            }
            val xmlText = parsedManifest.xmlText

            val manifestInfo = parseManifestComponents(xmlText)
            if (manifestInfo == null) {
                checks += StartupCheckItem("dom", "Manifest XML DOM", StartupCheckSeverity.FAIL, "Manifest XML could not be parsed cleanly.")
                return StartupValidationReport("", null, emptyList(), 0, 0, 0, 0, 0, 0, false, emptyList(), checks, false)
            }

            checks += StartupCheckItem(
                "manifest_ok",
                "Manifest Structure",
                if (manifestInfo.packageName.isNotBlank()) StartupCheckSeverity.PASS else StartupCheckSeverity.FAIL,
                if (manifestInfo.packageName.isNotBlank()) "Package '${manifestInfo.packageName}' parsed cleanly."
                else "Missing <manifest package=\"...\"> attribute."
            )

            // Collect DEX classes
            val dexEntries = zf.entries().asSequence()
                .filter { !it.isDirectory && DEX_NAME_REGEX.matches(it.name) }
                .sortedBy { it.name }
                .toList()
            val dexClasses = mutableSetOf<String>()
            var unreadableDex = 0
            dexEntries.forEach { entry ->
                val ok = runCatching {
                    val bytes = zf.getInputStream(entry).use { it.readBytes() }
                    val dexFile = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), bytes.inputStream())
                    dexFile.classes.forEach { cls ->
                        dexClasses.add(descriptorToClassName(cls.type))
                    }
                }.isSuccess
                if (!ok) unreadableDex++
            }
            checks += when {
                dexEntries.isEmpty() -> StartupCheckItem("dex", "DEX Bytecode", StartupCheckSeverity.FAIL, "No classes*.dex found in APK.")
                unreadableDex > 0 -> StartupCheckItem("dex", "DEX Bytecode", StartupCheckSeverity.FAIL, "$unreadableDex of ${dexEntries.size} DEX file(s) failed header/parse validation.")
                else -> StartupCheckItem("dex", "DEX Bytecode", StartupCheckSeverity.PASS, "${dexEntries.size} DEX file(s) readable (${dexClasses.size} classes indexed).")
            }

            // Verify Application class exists in DEX
            val appClass = manifestInfo.applicationClass?.let { expandClassName(it, manifestInfo.packageName) }
            if (!appClass.isNullOrBlank()) {
                val present = appClass in dexClasses
                checks += StartupCheckItem(
                    "app_class",
                    "Application Class",
                    if (present) StartupCheckSeverity.PASS else StartupCheckSeverity.FAIL,
                    if (present) "Found $appClass in DEX."
                    else "Application class '$appClass' not found in DEX — app will crash immediately on launch."
                )
            } else {
                checks += StartupCheckItem("app_class", "Application Class", StartupCheckSeverity.PASS, "Uses default android.app.Application.")
            }

            // Verify Launcher Activity (or alias target) exists in DEX
            if (manifestInfo.launcherActivities.isEmpty()) {
                checks += StartupCheckItem("launcher", "Launcher Activity", StartupCheckSeverity.FAIL, "No MAIN/LAUNCHER activity declared in manifest.")
            } else {
                val resolvedTargets = manifestInfo.launcherActivities.map { raw ->
                    val target = manifestInfo.aliasTargets[raw] ?: raw
                    expandClassName(target, manifestInfo.packageName)
                }
                val missing = resolvedTargets.filter { it !in dexClasses }
                checks += if (missing.isEmpty()) {
                    StartupCheckItem("launcher", "Launcher Activity", StartupCheckSeverity.PASS, "Verified ${resolvedTargets.joinToString()} in DEX.")
                } else {
                    StartupCheckItem(
                        "launcher",
                        "Launcher Activity",
                        StartupCheckSeverity.FAIL,
                        "Launcher target(s) missing from DEX: ${missing.joinToString()}."
                    )
                }
            }

            // Verify resources.arsc alignment & readability
            val arscAligned = if (arscEntry == null) {
                checks += StartupCheckItem("arsc", "resources.arsc", StartupCheckSeverity.WARN, "No resources.arsc present.")
                true
            } else {
                val stored = arscEntry.method == java.util.zip.ZipEntry.STORED
                val parsed = arscTable != null
                when {
                    !parsed -> {
                        checks += StartupCheckItem("arsc", "resources.arsc", StartupCheckSeverity.FAIL, "resources.arsc failed to parse — themes & layouts may crash at startup.")
                        false
                    }
                    !stored -> {
                        checks += StartupCheckItem("arsc", "resources.arsc", StartupCheckSeverity.FAIL, "resources.arsc is compressed; Android 11+ requires STORED and 4-byte aligned.")
                        false
                    }
                    else -> {
                        checks += StartupCheckItem("arsc", "resources.arsc", StartupCheckSeverity.PASS, "STORED and readable (${arscTable.idToRefMap.size} resource IDs).")
                        true
                    }
                }
            }

            // Verify application theme resource reference resolves (if hex @0x7f...)
            if (manifestInfo.appThemeRef.startsWith("@0x") && arscTable != null) {
                val resId = manifestInfo.appThemeRef.removePrefix("@0x").toIntOrNull(16)
                if (resId != null && resId != 0 && !arscTable.idToRefMap.containsKey(resId)) {
                    checks += StartupCheckItem(
                        "theme_ref",
                        "Theme Resource ID",
                        StartupCheckSeverity.FAIL,
                        "Application theme ${manifestInfo.appThemeRef} missing from resources.arsc."
                    )
                } else {
                    checks += StartupCheckItem("theme_ref", "Theme Resource ID", StartupCheckSeverity.PASS, "Theme reference ${manifestInfo.appThemeRef} present.")
                }
            }

            // Native .so integrity
            val rebuiltLibs = zf.entries().asSequence()
                .filter { !it.isDirectory && it.name.startsWith("lib/") && it.name.endsWith(".so") }
                .toList()
            val compressedLibs = rebuiltLibs.filter { it.method != java.util.zip.ZipEntry.STORED }
            if (rebuiltLibs.isNotEmpty() && compressedLibs.isNotEmpty()) {
                checks += StartupCheckItem(
                    "native_libs",
                    "Native Libraries (.so)",
                    StartupCheckSeverity.WARN,
                    "${compressedLibs.size}/${rebuiltLibs.size} .so file(s) are compressed (fine if extractNativeLibs=true, otherwise causes UnsatisfiedLinkError)."
                )
            } else {
                checks += StartupCheckItem(
                    "native_libs",
                    "Native Libraries (.so)",
                    StartupCheckSeverity.PASS,
                    if (rebuiltLibs.isEmpty()) "Pure DEX/Java app (no native .so libraries)."
                    else "${rebuiltLibs.size} native .so library(s) preserved uncompressed."
                )
            }

            // Compare component counts & .so SHA-256 against original APK when provided
            if (originalApk != null && originalApk.exists()) {
                runCatching {
                    ZipFile(originalApk).use { orig ->
                        val origManifestEntry = orig.getEntry("AndroidManifest.xml")
                        val origArsc = orig.getEntry("resources.arsc")?.let { e ->
                            orig.getInputStream(e).use { it.readBytes() }.let { b ->
                                runCatching { ArscParser.parse(b, maxEntries = Int.MAX_VALUE).getOrNull() }.getOrNull()
                            }
                        }
                        if (origManifestEntry != null) {
                            val origXml = AxmlParser.parseManifest(
                                orig.getInputStream(origManifestEntry).use { it.readBytes() },
                                origArsc?.idToRefMap ?: emptyMap()
                            ).getOrNull()?.xmlText.orEmpty()
                            val origInfo = if (origXml.isNotBlank()) parseManifestComponents(origXml) else null
                            if (origInfo != null) {
                                val missingProviders = origInfo.providerNames - manifestInfo.providerNames
                                val missingServices = origInfo.serviceNames - manifestInfo.serviceNames
                                val missingReceivers = origInfo.receiverNames - manifestInfo.receiverNames
                                val missingMeta = origInfo.metaDataNames - manifestInfo.metaDataNames
                                if (missingProviders.isNotEmpty() || missingServices.isNotEmpty() || missingReceivers.isNotEmpty()) {
                                    checks += StartupCheckItem(
                                        "component_diff",
                                        "Startup Components Preserved",
                                        StartupCheckSeverity.FAIL,
                                        "Missing vs original — providers: ${missingProviders.size}, services: ${missingServices.size}, receivers: ${missingReceivers.size}."
                                    )
                                } else if (missingMeta.isNotEmpty()) {
                                    checks += StartupCheckItem(
                                        "component_diff",
                                        "Startup Components Preserved",
                                        StartupCheckSeverity.WARN,
                                        "All providers/services/receivers preserved; ${missingMeta.size} meta-data key(s) changed."
                                    )
                                } else {
                                    checks += StartupCheckItem(
                                        "component_diff",
                                        "Startup Components Preserved",
                                        StartupCheckSeverity.PASS,
                                        "All ${origInfo.providerNames.size} providers, ${origInfo.serviceNames.size} services, ${origInfo.receiverNames.size} receivers & ${origInfo.metaDataNames.size} meta-data preserved."
                                    )
                                }
                            }
                        }
                        // Check .so SHA-256 unchanged
                        val origSoMap = orig.entries().asSequence()
                            .filter { !it.isDirectory && it.name.startsWith("lib/") && it.name.endsWith(".so") }
                            .associateBy { it.name }
                        var changedSo = 0
                        origSoMap.forEach { (name, origEntry) ->
                            val newEntry = zf.getEntry(name)
                            if (newEntry == null) {
                                changedSo++
                            } else {
                                val h1 = sha256(orig.getInputStream(origEntry).use { it.readBytes() })
                                val h2 = sha256(zf.getInputStream(newEntry).use { it.readBytes() })
                                if (h1 != h2) changedSo++
                            }
                        }
                        if (origSoMap.isNotEmpty()) {
                            checks += StartupCheckItem(
                                "so_sha256",
                                "Native Library SHA-256",
                                if (changedSo == 0) StartupCheckSeverity.PASS else StartupCheckSeverity.FAIL,
                                if (changedSo == 0) "All ${origSoMap.size} .so files match source byte-for-byte."
                                else "$changedSo native library(s) missing or altered."
                            )
                        }
                    }
                }
            }

            // Detect signature/package-bound SDKs that commonly stall splash screens when re-signed
            val hints = mutableListOf<String>()
            val allIdentifiers = manifestInfo.providerNames + manifestInfo.metaDataNames + manifestInfo.serviceNames
            SIGNATURE_OR_PACKAGE_SDK_MARKERS.forEach { (marker, hint) ->
                if (allIdentifiers.any { it.contains(marker, ignoreCase = true) }) {
                    hints += hint
                }
            }
            if (hints.isNotEmpty()) {
                checks += StartupCheckItem(
                    "sdk_binding",
                    "Signature / Package Binding Note",
                    StartupCheckSeverity.WARN,
                    "Detected ${hints.size} SDK(s) that may stall at splash if re-signed with a different key: ${hints.take(3).joinToString("; ")}."
                )
            }

            val isSafe = checks.none { it.severity == StartupCheckSeverity.FAIL }
            return StartupValidationReport(
                packageName = manifestInfo.packageName,
                applicationClass = appClass,
                launcherActivities = manifestInfo.launcherActivities,
                providerCount = manifestInfo.providerNames.size,
                serviceCount = manifestInfo.serviceNames.size,
                receiverCount = manifestInfo.receiverNames.size,
                metaDataCount = manifestInfo.metaDataNames.size,
                dexFileCount = dexEntries.size,
                nativeLibCount = rebuiltLibs.size,
                arscAligned = arscAligned,
                signatureBoundHints = hints,
                checks = checks,
                isStartupSafe = isSafe
            )
        }
    }

    private data class ParsedManifestComponents(
        val packageName: String,
        val applicationClass: String?,
        val appThemeRef: String,
        val launcherActivities: List<String>,
        val aliasTargets: Map<String, String>,
        val providerNames: Set<String>,
        val serviceNames: Set<String>,
        val receiverNames: Set<String>,
        val metaDataNames: Set<String>
    )

    private fun parseManifestComponents(xmlText: String): ParsedManifestComponents? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
        val root = doc.documentElement ?: return@runCatching null
        val pkg = root.getAttribute("package").trim()
        val appNodes = root.getElementsByTagName("application")
        if (appNodes.length == 0) return@runCatching null
        val appEl = appNodes.item(0) as Element
        val appCls = getAndroidAttr(appEl, "name").ifBlank { null }
        val appTheme = getAndroidAttr(appEl, "theme")

        val launchers = mutableListOf<String>()
        val aliases = mutableMapOf<String, String>()
        listOf("activity", "activity-alias").forEach { tag ->
            val nodes = appEl.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                val name = getAndroidAttr(el, "name")
                if (tag == "activity-alias") {
                    val target = getAndroidAttr(el, "targetActivity")
                    if (name.isNotBlank() && target.isNotBlank()) aliases[name] = target
                }
                if (hasMainLauncher(el) && name.isNotBlank()) launchers += name
            }
        }

        fun collectNames(tag: String): Set<String> {
            val out = mutableSetOf<String>()
            val nodes = appEl.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                val name = getAndroidAttr(el, "name")
                if (name.isNotBlank()) out += name
            }
            return out
        }

        ParsedManifestComponents(
            packageName = pkg,
            applicationClass = appCls,
            appThemeRef = appTheme,
            launcherActivities = launchers,
            aliasTargets = aliases,
            providerNames = collectNames("provider"),
            serviceNames = collectNames("service"),
            receiverNames = collectNames("receiver"),
            metaDataNames = collectNames("meta-data")
        )
    }.getOrNull()

    private fun hasMainLauncher(el: Element): Boolean {
        val filters = el.getElementsByTagName("intent-filter")
        for (i in 0 until filters.length) {
            val f = filters.item(i) as? Element ?: continue
            var hasMain = false
            var hasLauncher = false
            val actions = f.getElementsByTagName("action")
            for (a in 0 until actions.length) {
                val ae = actions.item(a) as? Element ?: continue
                if (getAndroidAttr(ae, "name") == "android.intent.action.MAIN") hasMain = true
            }
            val cats = f.getElementsByTagName("category")
            for (c in 0 until cats.length) {
                val ce = cats.item(c) as? Element ?: continue
                val n = getAndroidAttr(ce, "name")
                if (n == "android.intent.category.LAUNCHER" || n == "android.intent.category.LEANBACK_LAUNCHER") {
                    hasLauncher = true
                }
            }
            if (hasMain && hasLauncher) return true
        }
        return false
    }

    private fun getAndroidAttr(el: Element, localName: String): String {
        val ns = el.getAttributeNS(ANDROID_NS, localName)
        if (ns.isNotBlank()) return ns
        return el.getAttribute("android:$localName")
    }

    private fun descriptorToClassName(desc: String): String =
        desc.removePrefix("L").removeSuffix(";").replace('/', '.')

    private fun expandClassName(raw: String, pkg: String): String = when {
        raw.isBlank() || pkg.isBlank() -> raw
        raw.startsWith(".") -> pkg + raw
        !raw.contains(".") -> "$pkg.$raw"
        else -> raw
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
