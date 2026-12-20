package com.niamo.nmanager.protection

import android.content.Context
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.resources.ManifestParsedInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Real Android R8 configuration generator, mapping.txt parser, backup manager,
 * and reflection/JNI compatibility keep-rule helper.
 */
object R8ObfuscatorEngine {

    fun presetConfig(profile: String): R8ObfuscatorConfig = when (profile) {
        "Advanced" -> R8ObfuscatorConfig(
            profileName = "Advanced",
            minifyEnabled = true,
            shrinkResources = true,
            obfuscateClasses = true,
            repackageClasses = true,
            removeAndroidLog = true,
            preserveReflection = true,
            preserveJni = true,
            preserveSerialization = true,
        )
        "Custom" -> R8ObfuscatorConfig(
            profileName = "Custom",
            minifyEnabled = true,
            shrinkResources = true,
            obfuscateClasses = true,
            repackageClasses = false,
            removeAndroidLog = false,
            preserveReflection = true,
            preserveJni = true,
            preserveSerialization = true,
        )
        else -> R8ObfuscatorConfig(
            profileName = "Basic",
            minifyEnabled = true,
            shrinkResources = true,
            obfuscateClasses = true,
            repackageClasses = false,
            removeAndroidLog = true,
            preserveReflection = true,
            preserveJni = true,
            preserveSerialization = true,
        )
    }

    fun generateProguardRules(
        config: R8ObfuscatorConfig,
        manifest: ManifestParsedInfo?,
        reflectionClassHints: List<String> = emptyList(),
    ): String = buildString {
        appendLine("# N Manager — N Obfuscator (Android R8 Rules)")
        appendLine("# Profile: ${config.profileName}")
        appendLine("# Apply inside your Android source project's app/proguard-rules.pro")
        appendLine()

        if (!config.obfuscateClasses) {
            appendLine("-dontobfuscate")
        }
        if (config.repackageClasses) {
            appendLine("-repackageclasses ''")
            appendLine("-allowaccessmodification")
        }
        appendLine("-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,SourceFile,LineNumberTable")
        appendLine("-renamesourcefileattribute SourceFile")

        if (config.removeAndroidLog) {
            appendLine()
            appendLine("# Strip verbose/debug/info logs from release builds")
            appendLine("-assumenosideeffects class android.util.Log {")
            appendLine("    public static boolean isLoggable(java.lang.String, int);")
            appendLine("    public static int v(...);")
            appendLine("    public static int d(...);")
            appendLine("    public static int i(...);")
            appendLine("}")
        }

        if (config.preserveJni) {
            appendLine()
            appendLine("# Preserve native/JNI entry points")
            appendLine("-keepclasseswithmembernames,includedescriptorclasses class * {")
            appendLine("    native <methods>;")
            appendLine("}")
        }

        if (config.preserveSerialization) {
            appendLine()
            appendLine("# Preserve Parcelable & Serializable members")
            appendLine("-keepclassmembers class * implements android.os.Parcelable {")
            appendLine("    public static final ** CREATOR;")
            appendLine("}")
            appendLine("-keepclassmembers class * implements java.io.Serializable {")
            appendLine("    static final long serialVersionUID;")
            appendLine("    private static final java.io.ObjectStreamField[] serialPersistentFields;")
            appendLine("    private void writeObject(java.io.ObjectOutputStream);")
            appendLine("    private void readObject(java.io.ObjectInputStream);")
            appendLine("    java.lang.Object writeReplace();")
            appendLine("    java.lang.Object readResolve();")
            appendLine("}")
        }

        if (manifest != null) {
            appendLine()
            appendLine("# Manifest entry points for ${manifest.packageName}")
            val keep = buildList {
                manifest.applicationInfo.name?.let { add(it) }
                addAll(manifest.activities)
                addAll(manifest.services)
                addAll(manifest.receivers)
                addAll(manifest.providers)
            }.filter { it.isNotBlank() }.distinct().sorted().take(80)
            keep.forEach { cls ->
                appendLine("-keep public class $cls { *; }")
            }
        }

        if (config.preserveReflection && reflectionClassHints.isNotEmpty()) {
            appendLine()
            appendLine("# Detected reflection/JS-bridge classes (review before shipping)")
            reflectionClassHints.distinct().sorted().take(30).forEach { cls ->
                appendLine("-keep class $cls { *; }")
            }
        }

        if (config.customKeepRules.isNotBlank()) {
            appendLine()
            appendLine("# Custom Keep Rules")
            appendLine(config.customKeepRules.trim())
        }
    }.trimEnd()

    fun generateGradleBuildSnippet(config: R8ObfuscatorConfig): String = """
        // app/build.gradle.kts — release buildType for N Obfuscator (${config.profileName})
        android {
            buildTypes {
                release {
                    isMinifyEnabled = ${config.minifyEnabled}
                    isShrinkResources = ${config.shrinkResources}
                    proguardFiles(
                        getDefaultProguardFile("proguard-android-optimize.txt"),
                        "proguard-rules.pro"
                    )
                }
            }
        }
    """.trimIndent()

    /**
     * Parses a real ProGuard/R8 `mapping.txt` file and computes exact class & member obfuscation counts.
     */
    fun parseMappingFile(mappingFile: File): Result<R8MappingSummary> = runCatching {
        require(mappingFile.isFile) { "mapping.txt not found." }
        var totalClasses = 0
        var obfuscatedClasses = 0
        var totalMembers = 0
        var obfuscatedMembers = 0

        mappingFile.useLines(Charsets.UTF_8) { lines ->
            lines.forEach { raw ->
                val line = raw.trimEnd()
                if (line.isBlank() || line.startsWith("#")) return@forEach
                if (!line.startsWith(" ") && line.contains(" -> ") && line.endsWith(":")) {
                    val left = line.substringBefore(" -> ").trim()
                    val right = line.substringAfter(" -> ").removeSuffix(":").trim()
                    totalClasses++
                    if (left != right) obfuscatedClasses++
                } else if (line.startsWith(" ") && line.contains(" -> ")) {
                    val memberPart = line.trim()
                    val rightName = memberPart.substringAfter(" -> ").trim()
                    val beforeArrow = memberPart.substringBefore(" -> ").trim()
                    val leftName = beforeArrow.substringAfterLast(' ').substringBefore('(').trim()
                    if (leftName.isNotEmpty() && rightName.isNotEmpty()) {
                        totalMembers++
                        if (leftName != rightName) obfuscatedMembers++
                    }
                }
            }
        }

        R8MappingSummary(
            totalClasses = totalClasses,
            obfuscatedClasses = obfuscatedClasses,
            totalMembers = totalMembers,
            obfuscatedMembers = obfuscatedMembers,
            mappingFileName = mappingFile.name,
        )
    }

    fun backupMappingFile(context: Context, mappingFile: File, label: String): Result<File> = runCatching {
        require(mappingFile.isFile) { "mapping.txt not found." }
        val dir = File(NManagerStorage.protectedApkDir(context), "mappings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeLabel = label.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "release" }
        val dest = File(dir, "${safeLabel}_mapping_$stamp.txt")
        mappingFile.copyTo(dest, overwrite = true)
        dest
    }
}
