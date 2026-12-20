package com.niamo.nmanager.security

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.DexFile
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.rewriter.DexRewriter
import com.android.tools.smali.dexlib2.rewriter.Rewriter
import com.android.tools.smali.dexlib2.rewriter.RewriterModule
import com.android.tools.smali.dexlib2.rewriter.ClassDefRewriter
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.MethodImplementation
import com.android.tools.smali.dexlib2.iface.debug.DebugItem
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import com.niamo.nmanager.resources.AxmlParser
import com.niamo.nmanager.resources.ManifestParsedInfo
import java.io.File
import java.util.zip.ZipFile

data class SensitiveFinding(
    val category: String,
    val preview: String,
    val className: String,
)

data class DexAuditReport(
    val apkName: String,
    val dexCount: Int,
    val classCount: Int,
    val methodCount: Int,
    val fieldCount: Int,
    val classesWithSourceFile: Int,
    val obfuscatedLikeClassRatio: Float,
    val findings: List<SensitiveFinding>,
    val recommendedProguardRules: String,
    val recommendedGradleSnippet: String,
    val honestSummary: String,
)

/**
 * Real dexlib2-based DEX security auditor, R8/ProGuard generator, and optional
 * debug-metadata stripper.
 *
 * Explicitly honest: never claims Smali/DEX bytecode is "encrypted" when it remains
 * readable on disk. True name obfuscation and shrinking happen with R8 at source build time.
 */
object DexProtectionAuditor {

    private val API_KEY_PATTERN = Regex("""(AIza[0-9A-Za-z\-_]{20,}|sk-[0-9A-Za-z]{16,}|ghp_[0-9A-Za-z]{20,}|AKIA[0-9A-Z]{16})""")
    private val URL_PATTERN = Regex("""https?://[a-zA-Z0-9.-]+(?::\d+)?(?:/[^\s"'<>]{0,80})?""")
    private val SECRET_HINT_PATTERN = Regex("""(?i)(bearer\s+[a-z0-9._-]{12,}|client_secret|private_key|api[_-]?secret)""")

    fun auditApk(
        apkFile: File,
        manifest: ManifestParsedInfo? = null,
        tempDir: File,
    ): Result<DexAuditReport> = runCatching {
        require(apkFile.isFile) { "APK file not found: ${apkFile.name}" }
        val extractDir = File(tempDir, "dex_audit_${System.currentTimeMillis()}").apply { mkdirs() }
        var resolvedManifest = manifest
        try {
            val dexFiles = mutableListOf<File>()
            ZipFile(apkFile).use { zip ->
                if (resolvedManifest == null) {
                    val manifestEntry = zip.getEntry("AndroidManifest.xml")
                    if (manifestEntry != null) {
                        val bytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
                        resolvedManifest = AxmlParser.parseManifest(bytes).getOrNull()
                    }
                }
                zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.matches(Regex("""classes\d*\.dex""")) }
                    .sortedBy { it.name }
                    .forEach { entry ->
                        val out = File(extractDir, entry.name)
                        zip.getInputStream(entry).use { input ->
                            out.outputStream().use { output -> input.copyTo(output) }
                        }
                        dexFiles.add(out)
                    }
            }

            var classCount = 0
            var methodCount = 0
            var fieldCount = 0
            var sourceFileCount = 0
            var shortNameClasses = 0
            val findings = mutableListOf<SensitiveFinding>()
            val seenPreviews = mutableSetOf<String>()

            for (dexFile in dexFiles) {
                val parsed: DexFile = DexFileFactory.loadDexFile(dexFile, Opcodes.getDefault())
                for (cls in parsed.classes) {
                    classCount++
                    if (cls.sourceFile != null) sourceFileCount++
                    val simpleName = cls.type.substringAfterLast('/').removeSuffix(";").substringAfterLast('$')
                    if (simpleName.length <= 2) shortNameClasses++
                    fieldCount += cls.fields.count()
                    for (method in cls.methods) {
                        methodCount++
                        if (findings.size >= 80) continue
                        val impl = method.implementation ?: continue
                        for (inst in impl.instructions) {
                            if (findings.size >= 80) break
                            val refInst = inst as? ReferenceInstruction ?: continue
                            val str = (refInst.reference as? StringReference)?.string ?: continue
                            if (str.length < 8 || str.length > 300) continue
                            val category = when {
                                API_KEY_PATTERN.containsMatchIn(str) -> "Hardcoded Key"
                                SECRET_HINT_PATTERN.containsMatchIn(str) -> "Secret Hint"
                                URL_PATTERN.containsMatchIn(str) &&
                                    !str.startsWith("http://schemas.android.com") &&
                                    !str.startsWith("https://schemas.android.com") &&
                                    !str.startsWith("http://www.w3.org") -> "URL Literal"
                                else -> null
                            } ?: continue
                            val redacted = redactPreview(str, category)
                            if (seenPreviews.add("$category:$redacted")) {
                                findings.add(
                                    SensitiveFinding(
                                        category = category,
                                        preview = redacted,
                                        className = cls.type.removePrefix("L").removeSuffix(";").replace('/', '.'),
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            val ratio = if (classCount == 0) 0f else shortNameClasses.toFloat() / classCount.toFloat()
            val rules = generateProguardRules(resolvedManifest)
            val gradleSnippet = generateGradleSnippet()
            val honestSummary = buildString {
                append("Scanned ${dexFiles.size} DEX file(s), $classCount classes, $methodCount methods. ")
                if (sourceFileCount > 0) {
                    append("$sourceFileCount classes expose SourceFile debug metadata. ")
                }
                if (ratio < 0.2f) {
                    append("Most class names appear unobfuscated (Smali is readable). Use R8/ProGuard at source build time for real shrinking and obfuscation.")
                } else {
                    append("Partial short/obfuscated class naming detected (~${(ratio * 100).toInt()}%), though bytecode logic remains inspectable with Smali/decompilation tools.")
                }
            }

            DexAuditReport(
                apkName = apkFile.name,
                dexCount = dexFiles.size,
                classCount = classCount,
                methodCount = methodCount,
                fieldCount = fieldCount,
                classesWithSourceFile = sourceFileCount,
                obfuscatedLikeClassRatio = ratio,
                findings = findings,
                recommendedProguardRules = rules,
                recommendedGradleSnippet = gradleSnippet,
                honestSummary = honestSummary,
            )
        } finally {
            extractDir.deleteRecursively()
        }
    }

    /**
     * Generates tailored R8/ProGuard keep rules from the APK's manifest summary.
     */
    fun generateProguardRules(manifest: ManifestParsedInfo?): String = buildString {
        appendLine("# Generated by N Manager DEX Protection Auditor")
        appendLine("# Apply at source build time with R8 (isMinifyEnabled = true)")
        appendLine("-repackageclasses ''")
        appendLine("-allowaccessmodification")
        appendLine("-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*")
        appendLine("-assumenosideeffects class android.util.Log {")
        appendLine("    public static boolean isLoggable(java.lang.String, int);")
        appendLine("    public static int v(...);")
        appendLine("    public static int d(...);")
        appendLine("    public static int i(...);")
        appendLine("}")
        if (manifest != null) {
            appendLine()
            appendLine("# Manifest entry points for ${manifest.packageName}")
            val keepClasses = buildList {
                if (manifest.applicationInfo.name != null) {
                    add(manifest.applicationInfo.name)
                }
                addAll(manifest.activities)
                addAll(manifest.services)
                addAll(manifest.receivers)
                addAll(manifest.providers)
            }.filter { it.isNotBlank() }.distinct().sorted().take(60)
            keepClasses.forEach { className ->
                appendLine("-keep public class $className { *; }")
            }
        }
    }.trimEnd()

    fun generateGradleSnippet(): String = """
        // app/build.gradle.kts (release buildType)
        buildTypes {
            release {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    "proguard-rules.pro"
                )
            }
        }
    """.trimIndent()

    /**
     * Strips SourceFile and debug line/local metadata from a DEX file using dexlib2 DexRewriter
     * and verifies the rewritten DEX can be loaded cleanly by DexFileFactory.
     *
     * Note: Does NOT encrypt bytecode or prevent Smali disassembly.
     */
    fun stripDexDebugInfo(inputDex: File, outputDex: File): Result<Int> = runCatching {
        val parsed = DexFileFactory.loadDexFile(inputDex, Opcodes.getDefault())
        var strippedClasses = 0
        val rewriter = DexRewriter(object : RewriterModule() {
            override fun getClassDefRewriter(rewriters: com.android.tools.smali.dexlib2.rewriter.Rewriters): Rewriter<ClassDef> {
                return object : ClassDefRewriter(rewriters) {
                    override fun rewrite(classDef: ClassDef): ClassDef {
                        if (classDef.sourceFile != null) strippedClasses++
                        val base = super.rewrite(classDef)
                        return object : ClassDef by base {
                            override fun getSourceFile(): String? = null
                        }
                    }
                }
            }

            override fun getMethodImplementationRewriter(
                rewriters: com.android.tools.smali.dexlib2.rewriter.Rewriters,
            ): Rewriter<MethodImplementation> {
                return Rewriter { impl ->
                    object : MethodImplementation by impl {
                        override fun getDebugItems(): Iterable<DebugItem> = emptyList()
                    }
                }
            }
        })

        val rewritten = rewriter.dexFileRewriter.rewrite(parsed)
        outputDex.parentFile?.mkdirs()
        DexPool.writeTo(outputDex.absolutePath, rewritten)
        // Real verification pass: ensure rewritten DEX parses back without error.
        DexFileFactory.loadDexFile(outputDex, Opcodes.getDefault())
        strippedClasses
    }

    private fun redactPreview(raw: String, category: String): String {
        val trimmed = raw.trim().replace('\n', ' ')
        return if (category == "Hardcoded Key" && trimmed.length > 12) {
            "${trimmed.take(6)}…${trimmed.takeLast(4)}"
        } else {
            trimmed.take(72)
        }
    }
}
