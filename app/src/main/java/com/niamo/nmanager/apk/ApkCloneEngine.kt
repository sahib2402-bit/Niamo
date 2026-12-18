package com.niamo.nmanager.apk

import android.content.Context
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.io.StringWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

data class ApkCloneOptions(
    val newPackageName: String,
    val newAppName: String = "",
    val useLegacyMethod: Boolean = false,
    val renameProviderAuthorities: Boolean = true,
    val renameCustomPermissions: Boolean = true,
    val autoSign: Boolean = true,
    val keystoreFile: File? = null,
    val storePassword: String = "android",
    val keyAlias: String = "nmanager_dev",
    val keyPassword: String = "android",
    val schemePreset: SigningSchemePreset = SigningSchemePreset.V1_V2_V3
)

data class ApkCloneProgress(
    val stage: String,
    val processedEntries: Int,
    val totalEntries: Int,
    val isFinished: Boolean = false,
    val result: ApkCloneResult? = null,
    val error: String? = null
)

data class ApkCloneResult(
    val sourceApk: File,
    val outputApk: File,
    val originalPackage: String,
    val newPackage: String,
    val newAppName: String,
    val expandedComponentsCount: Int,
    val renamedAuthoritiesCount: Int,
    val renamedPermissionsCount: Int,
    val signedAndVerified: Boolean,
    val signatureReport: ApkSignatureReport?,
    val warnings: List<String>
)

object ApkCloneEngine {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    /**
     * Validates an Android application ID / package name.
     * Returns null when valid, or a human-readable error message when invalid.
     */
    fun validatePackageName(pkg: String, originalPackage: String? = null): String? {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return "Package name cannot be empty."
        if (!trimmed.contains('.')) return "Package name must contain at least two dot-separated segments (e.g. com.example.clone)."
        if (trimmed.length > 200) return "Package name is too long (max 200 characters)."
        if (!PACKAGE_REGEX.matches(trimmed)) {
            return "Each segment must start with a letter and contain only letters, digits, or underscores."
        }
        val reservedKeywords = setOf(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
            "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
            "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
            "interface", "long", "native", "new", "package", "private", "protected", "public",
            "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
            "throw", "throws", "transient", "try", "void", "volatile", "while"
        )
        val badSeg = trimmed.split('.').firstOrNull { it in reservedKeywords }
        if (badSeg != null) return "Package segment '$badSeg' is a reserved Java keyword."
        if (originalPackage != null && trimmed == originalPackage.trim()) {
            return "New package ID must be different from the original ($originalPackage)."
        }
        return null
    }

    fun suggestClonedPackageName(originalPackage: String): String {
        val clean = originalPackage.trim().takeIf { it.isNotBlank() && it != "unknown.package" }
            ?: "com.nmanager.app"
        return if (clean.endsWith(".clone")) "${clean}2" else "$clean.clone"
    }

    fun analyzeCloneCompatibility(apkFile: File): List<String> {
        val notes = mutableListOf<String>()
        if (!apkFile.exists()) return listOf("Source APK file was not found.")
        runCatching {
            var hasNativeLibs = false
            var hasDex = false
            var hasMultiDex = false
            var hasGoogleServices = false
            var hasSplitFlag = false
            var dexCount = 0

            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    val name = e.name
                    when {
                        name.startsWith("lib/") && name.endsWith(".so") -> hasNativeLibs = true
                        name.endsWith(".dex") && !name.contains('/') -> {
                            hasDex = true
                            dexCount++
                        }
                        name.contains("firebase") || name.contains("google-services") || name.contains("gms") -> {
                            hasGoogleServices = true
                        }
                    }
                    if (name == "AndroidManifest.xml") {
                        val bytes = zip.getInputStream(e).readBytes()
                        val xml = AxmlParser.decodeXml(bytes).getOrNull().orEmpty()
                        if (xml.contains("isSplitRequired") || xml.contains("splitTypes") || xml.contains("android:split=")) {
                            hasSplitFlag = true
                        }
                    }
                }
            }
            hasMultiDex = dexCount > 1

            if (hasSplitFlag) {
                notes += "Split APK detected: base APK alone may fail to install or run if split config APKs are required."
            }
            if (hasNativeLibs) {
                notes += "Contains native libraries (.so): apps that verify their package name or signature inside native code may crash when cloned."
            }
            if (hasGoogleServices) {
                notes += "Google / Firebase references detected: OAuth sign-in, Play Integrity, and push notifications are bound to the original package name and SHA-1 signature."
            }
            if (hasMultiDex || hasDex) {
                notes += "Manifest-level cloning preserves DEX bytecode untouched. Apps with hardcoded package strings inside DEX or anti-tamper signature checks may not support side-by-side cloning."
            }
        }
        return notes
    }

    fun cloneApk(
        context: Context,
        sourceApk: File,
        outputApk: File,
        options: ApkCloneOptions
    ): Flow<ApkCloneProgress> = flow {
        try {
            if (!sourceApk.exists()) {
                throw IllegalArgumentException("Source APK does not exist.")
            }
            if (sourceApk.canonicalPath == outputApk.canonicalPath) {
                throw IllegalArgumentException("Output APK must be saved separately from the original APK.")
            }

            emit(ApkCloneProgress("Inspecting source APK…", 0, 1))

            var rawManifest: ByteArray? = null
            var arscIdToRef: Map<Int, String> = emptyMap()
            var arscRefToId: Map<String, Int> = emptyMap()
            var totalEntries = 0

            ZipFile(sourceApk).use { zip ->
                val list = zip.entries().toList().filter { !it.isDirectory }
                totalEntries = list.size
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                    ?: throw IllegalStateException("APK is missing AndroidManifest.xml.")
                rawManifest = zip.getInputStream(manifestEntry).readBytes()
                zip.getEntry("resources.arsc")?.let { arscEntry ->
                    val arscBytes = zip.getInputStream(arscEntry).readBytes()
                    ArscParser.parse(arscBytes).getOrNull()?.let { table ->
                        arscIdToRef = table.idToRefMap
                        arscRefToId = table.idToRefMap.entries.associate { (id, ref) -> ref to id }
                    }
                }
            }

            val decodedXml = AxmlParser.decodeXml(rawManifest!!, arscIdToRef).getOrThrow()
            val compatibilityWarnings = analyzeCloneCompatibility(sourceApk).toMutableList()

            val transform = rewriteManifestForClone(
                xmlText = decodedXml,
                options = options
            )

            emit(ApkCloneProgress("Re-encoding AndroidManifest.xml…", 0, totalEntries.coerceAtLeast(1)))
            val compiledManifest = AxmlEncoder.compileXmlToBinary(
                xmlText = transform.updatedXml,
                resourceRefToId = arscRefToId
            ).getOrThrow()

            // Round-trip sanity check
            val verifyParsed = AxmlParser.parseManifest(compiledManifest, arscIdToRef).getOrThrow()
            if (verifyParsed.packageName != options.newPackageName.trim()) {
                throw IllegalStateException("Manifest verification failed: resulting package '${verifyParsed.packageName}' does not match '${options.newPackageName.trim()}'.")
            }

            outputApk.parentFile?.mkdirs()
            val tempUnsigned = File(outputApk.parentFile, ".clone_tmp_${System.currentTimeMillis()}_${outputApk.name}")
            try {
                ZipFile(sourceApk).use { zip ->
                    ZipOutputStream(FileOutputStream(tempUnsigned)).use { zos ->
                        val entries = zip.entries()
                        var count = 0
                        while (entries.hasMoreElements()) {
                            val e = entries.nextElement()
                            if (e.isDirectory) continue
                            count++
                            val upper = e.name.uppercase()
                            if (upper.startsWith("META-INF/") && (
                                    upper.endsWith(".SF") ||
                                        upper.endsWith(".RSA") ||
                                        upper.endsWith(".DSA") ||
                                        upper.endsWith(".EC") ||
                                        upper == "META-INF/MANIFEST.MF"
                                    )
                            ) {
                                continue
                            }

                            val outEntry = ZipEntry(e.name)
                            if (e.name == "AndroidManifest.xml") {
                                outEntry.method = ZipEntry.DEFLATED
                                zos.putNextEntry(outEntry)
                                zos.write(compiledManifest)
                                zos.closeEntry()
                            } else {
                                if (e.method == ZipEntry.STORED && e.size >= 0 && e.crc >= 0) {
                                    outEntry.method = ZipEntry.STORED
                                    outEntry.size = e.size
                                    outEntry.compressedSize = e.size
                                    outEntry.crc = e.crc
                                } else {
                                    outEntry.method = ZipEntry.DEFLATED
                                }
                                zos.putNextEntry(outEntry)
                                zip.getInputStream(e).use { it.copyTo(zos) }
                                zos.closeEntry()
                            }

                            if (count % 15 == 0 || count == totalEntries) {
                                emit(
                                    ApkCloneProgress(
                                        stage = "Packing entries ($count/$totalEntries)…",
                                        processedEntries = count,
                                        totalEntries = totalEntries.coerceAtLeast(1)
                                    )
                                )
                            }
                        }
                    }
                }

                var signedOk = false
                var sigReport: ApkSignatureReport? = null
                if (options.autoSign) {
                    emit(ApkCloneProgress("Signing & verifying cloned APK…", totalEntries, totalEntries.coerceAtLeast(1)))
                    val ksFile = options.keystoreFile?.takeIf { it.exists() }
                        ?: ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
                    val signRes = ApkSigningEngine.signApk(
                        inputApk = tempUnsigned,
                        outputApk = outputApk,
                        keystoreFile = ksFile,
                        storePassword = options.storePassword,
                        alias = options.keyAlias,
                        keyPassword = options.keyPassword,
                        v1Enabled = options.schemePreset.v1,
                        v2Enabled = options.schemePreset.v2,
                        v3Enabled = options.schemePreset.v3
                    ).getOrThrow()
                    sigReport = signRes.verification
                    signedOk = signRes.verification.isVerified
                    if (!signedOk) {
                        compatibilityWarnings += "Auto-signing finished, but ApkVerifier reported errors. Check signature info."
                    }
                } else {
                    if (outputApk.exists()) outputApk.delete()
                    tempUnsigned.copyTo(outputApk, overwrite = true)
                    compatibilityWarnings += "Output APK is UNSIGNED because Auto Sign was disabled. Android will refuse to install an unsigned APK."
                }

                val result = ApkCloneResult(
                    sourceApk = sourceApk,
                    outputApk = outputApk,
                    originalPackage = transform.originalPackage,
                    newPackage = options.newPackageName.trim(),
                    newAppName = options.newAppName.trim(),
                    expandedComponentsCount = transform.expandedComponentsCount,
                    renamedAuthoritiesCount = transform.renamedAuthoritiesCount,
                    renamedPermissionsCount = transform.renamedPermissionsCount,
                    signedAndVerified = signedOk,
                    signatureReport = sigReport,
                    warnings = compatibilityWarnings
                )
                emit(
                    ApkCloneProgress(
                        stage = if (signedOk) "Cloned & verified successfully" else "Cloned (unsigned)",
                        processedEntries = totalEntries.coerceAtLeast(1),
                        totalEntries = totalEntries.coerceAtLeast(1),
                        isFinished = true,
                        result = result
                    )
                )
            } finally {
                tempUnsigned.delete()
            }
        } catch (t: Throwable) {
            emit(
                ApkCloneProgress(
                    stage = "Clone failed",
                    processedEntries = 0,
                    totalEntries = 1,
                    isFinished = true,
                    error = t.message ?: "Failed to clone APK"
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    private data class ManifestTransformResult(
        val updatedXml: String,
        val originalPackage: String,
        val expandedComponentsCount: Int,
        val renamedAuthoritiesCount: Int,
        val renamedPermissionsCount: Int
    )

    private fun rewriteManifestForClone(
        xmlText: String,
        options: ApkCloneOptions
    ): ManifestTransformResult {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
        val root = doc.documentElement ?: throw IllegalArgumentException("Missing <manifest> root element.")
        if (!root.hasAttribute("xmlns:android")) {
            root.setAttribute("xmlns:android", ANDROID_NS)
        }

        val oldPkg = root.getAttribute("package").trim()
        val newPkg = options.newPackageName.trim()
        val pkgError = validatePackageName(newPkg, oldPkg)
        if (pkgError != null) throw IllegalArgumentException(pkgError)

        // Update package ID
        root.setAttribute("package", newPkg)

        var expandedCount = 0
        var renamedAuthorities = 0
        var renamedPermissions = 0

        fun expandClassName(rawName: String): String {
            if (rawName.isBlank() || oldPkg.isBlank()) return rawName
            return when {
                rawName.startsWith(".") -> {
                    expandedCount++
                    oldPkg + rawName
                }
                !rawName.contains(".") -> {
                    expandedCount++
                    "$oldPkg.$rawName"
                }
                else -> rawName
            }
        }

        // Rename custom <permission> & matching <uses-permission> declarations when not in legacy mode
        val renamedPermMap = mutableMapOf<String, String>()
        if (!options.useLegacyMethod && options.renameCustomPermissions && oldPkg.isNotBlank()) {
            val permNodes = root.getElementsByTagName("permission")
            for (i in 0 until permNodes.length) {
                val el = permNodes.item(i) as? Element ?: continue
                val permName = getAndroidAttr(el, "name")
                if (permName.startsWith("$oldPkg.")) {
                    val updated = newPkg + permName.removePrefix(oldPkg)
                    setAndroidAttr(el, "name", updated)
                    renamedPermMap[permName] = updated
                    renamedPermissions++
                }
            }
            if (renamedPermMap.isNotEmpty()) {
                val usesPermNodes = root.getElementsByTagName("uses-permission")
                for (i in 0 until usesPermNodes.length) {
                    val el = usesPermNodes.item(i) as? Element ?: continue
                    val permName = getAndroidAttr(el, "name")
                    renamedPermMap[permName]?.let { mapped ->
                        setAndroidAttr(el, "name", mapped)
                    }
                }
            }
        }

        // Update <application> and expand relative class names
        val appNodes = root.getElementsByTagName("application")
        if (appNodes.length > 0) {
            val appEl = appNodes.item(0) as Element
            if (options.newAppName.isNotBlank()) {
                setAndroidAttr(appEl, "label", options.newAppName.trim())
            }
            val appClass = getAndroidAttr(appEl, "name")
            if (appClass.isNotBlank()) {
                setAndroidAttr(appEl, "name", expandClassName(appClass))
            }

            // Expand component names & rename conflicting provider authorities
            listOf("activity", "activity-alias", "service", "receiver", "provider").forEach { tag ->
                val nodes = appEl.getElementsByTagName(tag)
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as? Element ?: continue
                    val compName = getAndroidAttr(el, "name")
                    if (compName.isNotBlank()) {
                        setAndroidAttr(el, "name", expandClassName(compName))
                    }
                    if (tag == "activity-alias") {
                        val targetAct = getAndroidAttr(el, "targetActivity")
                        if (targetAct.isNotBlank()) {
                            setAndroidAttr(el, "targetActivity", expandClassName(targetAct))
                        }
                    }
                    if (tag == "provider" && !options.useLegacyMethod && options.renameProviderAuthorities) {
                        val auth = getAndroidAttr(el, "authorities")
                        if (auth.isNotBlank()) {
                            val updatedAuth = auth.split(';').joinToString(";") { part ->
                                val trimmedPart = part.trim()
                                when {
                                    oldPkg.isNotBlank() && trimmedPart == oldPkg -> newPkg
                                    oldPkg.isNotBlank() && trimmedPart.startsWith("$oldPkg.") -> {
                                        newPkg + trimmedPart.removePrefix(oldPkg)
                                    }
                                    oldPkg.isNotBlank() && trimmedPart.contains(oldPkg) -> {
                                        trimmedPart.replace(oldPkg, newPkg)
                                    }
                                    else -> "$newPkg.clone.$trimmedPart"
                                }
                            }
                            if (updatedAuth != auth) {
                                setAndroidAttr(el, "authorities", updatedAuth)
                                renamedAuthorities++
                            }
                        }
                    }
                    // Also remap component android:permission if we renamed that custom permission
                    if (renamedPermMap.isNotEmpty()) {
                        val permAttr = getAndroidAttr(el, "permission")
                        renamedPermMap[permAttr]?.let { mapped ->
                            setAndroidAttr(el, "permission", mapped)
                        }
                    }
                }
            }
        }

        val updatedXml = serializeDoc(doc)
        return ManifestTransformResult(
            updatedXml = updatedXml,
            originalPackage = oldPkg,
            expandedComponentsCount = expandedCount,
            renamedAuthoritiesCount = renamedAuthorities,
            renamedPermissionsCount = renamedPermissions
        )
    }

    private fun getAndroidAttr(el: Element, localName: String): String {
        return el.getAttributeNS(ANDROID_NS, localName).ifEmpty {
            el.getAttribute("android:$localName")
        }
    }

    private fun setAndroidAttr(el: Element, localName: String, value: String) {
        el.setAttributeNS(ANDROID_NS, "android:$localName", value)
    }

    private fun serializeDoc(doc: Document): String {
        val tf = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.ENCODING, "utf-8")
            runCatching { setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4") }
        }
        val writer = StringWriter()
        tf.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString()
    }
}
