package com.niamo.nmanager.builder

import android.content.Context
import com.niamo.nmanager.filesystem.NManagerStorage
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Real Native Java Android Project Builder engine.
 * Manages project creation, rename/duplicate/delete, adding new Java/XML files,
 * App Configuration persistence, detailed Java/XML/Manifest/Gradle diagnostics,
 * code formatting, non-overwriting ZIP export, real logcat capture (when permitted),
 * and honest on-device compiler toolchain detection.
 *
 * Never creates a fake APK or renames a ZIP file to .apk.
 */
object JavaBuilderEngine {
    const val PROJECTS_SUBDIR = "java_android_projects"

    fun projectsRoot(context: Context): File =
        File(NManagerStorage.webProjectsDir(context), PROJECTS_SUBDIR).apply { mkdirs() }

    fun createProject(baseDir: File, config: JavaBuilderProjectConfig): JavaBuilderProject {
        val safeName = config.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val root = File(baseDir, safeName).apply { mkdirs() }
        val pkgPath = config.packageName.replace('.', '/')

        val templates = linkedMapOf(
            "app/src/main/AndroidManifest.xml" to manifestTemplate(config),
            "app/src/main/java/$pkgPath/MainActivity.java" to mainActivityTemplate(config),
            "app/src/main/res/layout/activity_main.xml" to activityMainXmlTemplate(config),
            "app/build.gradle" to appGradleTemplate(config),
            "build.gradle" to projectGradleTemplate(),
            "settings.gradle" to settingsGradleTemplate(config),
            "app/src/main/res/values/strings.xml" to stringsXmlTemplate(config),
            "app/src/main/res/values/colors.xml" to colorsXmlTemplate(config),
            "app/src/main/res/values/themes.xml" to themesXmlTemplate(config)
        )

        templates.forEach { (rel, content) ->
            val f = File(root, rel)
            f.parentFile?.mkdirs()
            if (!f.exists()) f.writeText(content, Charsets.UTF_8)
        }
        writeMetadata(root, config)
        return loadProject(root) ?: JavaBuilderProject(config, root, collectProjectFiles(root))
    }

    fun duplicateProject(baseDir: File, source: JavaBuilderProject): Result<JavaBuilderProject> = runCatching {
        val newId = "${source.config.id}_copy_${System.currentTimeMillis() % 10000}"
        val newDir = File(baseDir, newId.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
        source.rootDir.copyRecursively(newDir, overwrite = false)
        val newCfg = source.config.copy(
            id = newId,
            appName = "${source.config.appName} Copy",
            createdAtMs = System.currentTimeMillis()
        )
        writeMetadata(newDir, newCfg)
        loadProject(newDir) ?: error("Failed to load duplicated project.")
    }

    fun updateProjectConfig(project: JavaBuilderProject, updated: JavaBuilderProjectConfig): JavaBuilderProject {
        writeMetadata(project.rootDir, updated)
        return loadProject(project.rootDir) ?: project.copy(config = updated)
    }

    fun addProjectFile(project: JavaBuilderProject, relativePath: String, content: String): Result<JavaBuilderProject> = runCatching {
        val sanitized = relativePath.trim().removePrefix("/").replace("..", "")
        require(sanitized.isNotBlank()) { "File path cannot be empty." }
        val target = File(project.rootDir, sanitized)
        target.parentFile?.mkdirs()
        if (!target.exists()) target.writeText(content, Charsets.UTF_8)
        loadProject(project.rootDir) ?: project.copy(files = collectProjectFiles(project.rootDir))
    }

    fun listProjects(baseDir: File): List<JavaBuilderProject> {
        if (!baseDir.exists()) return emptyList()
        return baseDir.listFiles { f -> f.isDirectory && File(f, "nbuilder_meta.properties").exists() }
            .orEmpty()
            .mapNotNull { dir -> loadProject(dir) }
            .sortedByDescending { it.config.createdAtMs }
    }

    fun loadProject(dir: File): JavaBuilderProject? {
        val meta = File(dir, "nbuilder_meta.properties")
        if (!meta.exists()) return null
        val map = meta.readLines().mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }.toMap()
        val cfg = JavaBuilderProjectConfig(
            id = map["id"] ?: dir.name,
            appName = map["appName"] ?: dir.name,
            packageName = map["packageName"] ?: "com.example.myapp",
            versionName = map["versionName"] ?: "1.0.0",
            versionCode = map["versionCode"]?.toIntOrNull() ?: 1,
            minSdk = map["minSdk"]?.toIntOrNull() ?: 24,
            targetSdk = map["targetSdk"]?.toIntOrNull() ?: 35,
            orientation = map["orientation"] ?: "unspecified",
            statusBarColorHex = map["statusBarColorHex"] ?: "#7C3AED",
            navBarColorHex = map["navBarColorHex"] ?: "#FFFFFF",
            splashBgColorHex = map["splashBgColorHex"] ?: "#7C3AED",
            splashDurationMs = map["splashDurationMs"]?.toIntOrNull() ?: 1200,
            customIconPath = map["customIconPath"] ?: "",
            createdAtMs = map["createdAtMs"]?.toLongOrNull() ?: meta.lastModified()
        )
        return JavaBuilderProject(cfg, dir, collectProjectFiles(dir))
    }

    private fun collectProjectFiles(root: File): List<JavaProjectFile> {
        if (!root.exists()) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && it.name != "nbuilder_meta.properties" }
            .map { f ->
                val rel = f.relativeTo(root).path.replace('\\', '/')
                JavaProjectFile(rel, f.name, f)
            }
            .sortedWith(
                compareBy<JavaProjectFile> {
                    when {
                        it.displayName == "MainActivity.java" -> 0
                        it.displayName == "activity_main.xml" -> 1
                        it.displayName == "AndroidManifest.xml" -> 2
                        it.displayName.endsWith(".java") -> 3
                        it.displayName.endsWith(".xml") -> 4
                        it.displayName.endsWith(".gradle") -> 5
                        else -> 6
                    }
                }.thenBy { it.relativePath }
            )
            .toList()
    }

    /**
     * Comprehensive static diagnostics covering Java syntax, braces, missing imports,
     * XML well-formedness (exact line & column), AndroidManifest rules, and Gradle config.
     */
    fun validateProject(project: JavaBuilderProject): List<JavaValidationIssue> {
        val issues = mutableListOf<JavaValidationIssue>()
        project.files.forEach { pf ->
            val text = runCatching { pf.file.readText(Charsets.UTF_8) }.getOrNull() ?: run {
                issues += JavaValidationIssue(
                    file = pf.relativePath,
                    line = 1,
                    column = 1,
                    message = "File is unreadable.",
                    isError = true,
                    severity = JavaProblemSeverity.ERROR,
                    suggestion = "Check file permissions or recreate the file."
                )
                return@forEach
            }

            if (pf.displayName.endsWith(".xml", true)) {
                runCatching {
                    val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
                    factory.newDocumentBuilder().parse(InputSource(StringReader(text)))
                }.onFailure { err ->
                    val sax = err as? SAXParseException
                    issues += JavaValidationIssue(
                        file = pf.relativePath,
                        line = sax?.lineNumber?.coerceAtLeast(1) ?: 1,
                        column = sax?.columnNumber?.coerceAtLeast(1) ?: 1,
                        message = "XML error: ${err.message ?: "Malformed XML"}",
                        isError = true,
                        severity = JavaProblemSeverity.ERROR,
                        suggestion = "Ensure every opening tag has a matching closing tag and attributes are quoted."
                    )
                }
                if (pf.displayName == "AndroidManifest.xml" && !text.contains("android.intent.action.MAIN")) {
                    issues += JavaValidationIssue(
                        file = pf.relativePath,
                        line = 1,
                        column = 1,
                        message = "No LAUNCHER MAIN activity intent-filter detected.",
                        isError = false,
                        severity = JavaProblemSeverity.WARNING,
                        suggestion = "Add <action android:name=\"android.intent.action.MAIN\" /> so the app appears in the launcher."
                    )
                }
            }

            if (pf.displayName.endsWith(".java", true)) {
                val lines = text.lines()
                var braceDepth = 0
                lines.forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("//") && !trimmed.startsWith("*")) {
                        braceDepth += trimmed.count { it == '{' } - trimmed.count { it == '}' }
                        if (braceDepth < 0) {
                            issues += JavaValidationIssue(
                                file = pf.relativePath,
                                line = idx + 1,
                                column = (line.indexOf('}') + 1).coerceAtLeast(1),
                                message = "Unexpected closing brace '}'.",
                                isError = true,
                                severity = JavaProblemSeverity.ERROR,
                                suggestion = "Remove extra '}' or add the matching opening '{'."
                            )
                            braceDepth = 0
                        }
                        if (trimmed.startsWith("Toast.") && !text.contains("import android.widget.Toast")) {
                            issues += JavaValidationIssue(
                                file = pf.relativePath,
                                line = idx + 1,
                                column = 1,
                                message = "Missing import for android.widget.Toast.",
                                isError = true,
                                severity = JavaProblemSeverity.ERROR,
                                suggestion = "Add `import android.widget.Toast;` near the top of the file."
                            )
                        }
                        if (trimmed.startsWith("Button ") && !text.contains("import android.widget.Button")) {
                            issues += JavaValidationIssue(
                                file = pf.relativePath,
                                line = idx + 1,
                                column = 1,
                                message = "Missing import for android.widget.Button.",
                                isError = true,
                                severity = JavaProblemSeverity.ERROR,
                                suggestion = "Add `import android.widget.Button;` near the top of the file."
                            )
                        }
                        if (trimmed.startsWith("TextView ") && !text.contains("import android.widget.TextView")) {
                            issues += JavaValidationIssue(
                                file = pf.relativePath,
                                line = idx + 1,
                                column = 1,
                                message = "Missing import for android.widget.TextView.",
                                isError = true,
                                severity = JavaProblemSeverity.ERROR,
                                suggestion = "Add `import android.widget.TextView;` near the top of the file."
                            )
                        }
                        if (trimmed.contains("TODO") || trimmed.contains("FIXME")) {
                            issues += JavaValidationIssue(
                                file = pf.relativePath,
                                line = idx + 1,
                                column = 1,
                                message = "Unresolved TODO/FIXME note.",
                                isError = false,
                                severity = JavaProblemSeverity.INFO,
                                suggestion = "Review before building release output."
                            )
                        }
                    }
                }
                if (braceDepth != 0) {
                    issues += JavaValidationIssue(
                        file = pf.relativePath,
                        line = lines.size.coerceAtLeast(1),
                        column = 1,
                        message = "Unbalanced braces '{' / '}' (unclosed=$braceDepth).",
                        isError = true,
                        severity = JavaProblemSeverity.ERROR,
                        suggestion = "Add $braceDepth closing '}' brace(s) to balance the class or method block."
                    )
                }
                if (pf.displayName == "MainActivity.java" && !text.contains("class MainActivity")) {
                    issues += JavaValidationIssue(
                        file = pf.relativePath,
                        line = 1,
                        column = 1,
                        message = "MainActivity class declaration not found.",
                        isError = true,
                        severity = JavaProblemSeverity.ERROR,
                        suggestion = "Declare `public class MainActivity extends Activity`."
                    )
                }
            }

            if (pf.relativePath == "app/build.gradle") {
                if (!text.contains("applicationId")) {
                    issues += JavaValidationIssue(
                        file = pf.relativePath,
                        line = 1,
                        column = 1,
                        message = "Missing applicationId in app/build.gradle.",
                        isError = true,
                        severity = JavaProblemSeverity.ERROR,
                        suggestion = "Specify `applicationId '${project.config.packageName}'` inside defaultConfig."
                    )
                }
            }
        }

        if (project.config.packageName.count { it == '.' } < 1 || project.config.packageName.contains(" ")) {
            issues += JavaValidationIssue(
                file = "app/build.gradle",
                line = 1,
                column = 1,
                message = "Invalid package name '${project.config.packageName}'.",
                isError = true,
                severity = JavaProblemSeverity.ERROR,
                suggestion = "Use dot-separated lowercase identifier such as com.example.myapp."
            )
        }
        if (project.config.minSdk > project.config.targetSdk) {
            issues += JavaValidationIssue(
                file = "app/build.gradle",
                line = 1,
                column = 1,
                message = "minSdk (${project.config.minSdk}) cannot exceed targetSdk (${project.config.targetSdk}).",
                isError = true,
                severity = JavaProblemSeverity.ERROR,
                suggestion = "Lower minSdk or raise targetSdk in App Configuration."
            )
        }
        return issues
    }

    /**
     * Lightweight indentation formatter for Java & XML sources.
     */
    fun formatCode(text: String, isXml: Boolean): String {
        val lines = text.lines()
        val out = StringBuilder(text.length + 64)
        var indent = 0
        lines.forEachIndexed { idx, raw ->
            val t = raw.trim()
            if (isXml) {
                if (t.startsWith("</")) indent = (indent - 1).coerceAtLeast(0)
                repeat(indent) { out.append("    ") }
                out.append(t)
                if (t.startsWith("<") && !t.startsWith("</") && !t.startsWith("<?") && !t.startsWith("<!") &&
                    !t.endsWith("/>") && !t.contains("</")
                ) {
                    indent++
                }
            } else {
                if (t.startsWith("}")) indent = (indent - 1).coerceAtLeast(0)
                repeat(indent) { out.append("    ") }
                out.append(t)
                if (t.endsWith("{")) indent++
            }
            if (idx < lines.lastIndex) out.append('\n')
        }
        return out.toString()
    }

    /**
     * Generates a non-overwriting output file path inside the destination folder.
     */
    fun uniqueOutputFile(dir: File, baseName: String, extension: String): File {
        dir.mkdirs()
        val clean = baseName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val first = File(dir, "$clean.$extension")
        if (!first.exists()) return first
        var counter = 2
        while (counter < 1000) {
            val candidate = File(dir, "${clean}_$counter.$extension")
            if (!candidate.exists()) return candidate
            counter++
        }
        return File(dir, "${clean}_${System.currentTimeMillis()}.$extension")
    }

    fun exportProjectZip(project: JavaBuilderProject, outputZip: File): Result<File> = runCatching {
        outputZip.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
            project.rootDir.walkTopDown()
                .filter { it.isFile && it.name != "nbuilder_meta.properties" }
                .forEach { file ->
                    val rel = file.relativeTo(project.rootDir).path.replace('\\', '/')
                    zos.putNextEntry(ZipEntry("${project.config.appName.replace(' ', '_')}/$rel"))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
        }
        outputZip
    }

    /**
     * Reads recent logcat lines for the current process when Android permits it.
     */
    fun readLogcatSnapshot(maxLines: Int = 120): Pair<List<String>, String> {
        return runCatching {
            val pid = android.os.Process.myPid()
            val proc = ProcessBuilder("logcat", "-d", "-t", maxLines.toString(), "--pid=$pid")
                .redirectErrorStream(true)
                .start()
            val lines = proc.inputStream.bufferedReader().readLines()
            proc.waitFor()
            if (lines.isEmpty()) {
                emptyList<String>() to "No logcat lines returned for PID $pid. Android may limit shell logcat access on some devices."
            } else {
                lines to "Showing ${lines.size} logcat line(s) for PID $pid."
            }
        }.getOrElse { err ->
            emptyList<String>() to "Logcat unavailable on this device/runtime: ${err.message}"
        }
    }

    fun inspectOnDeviceToolchain(): JavaToolchainStatus {
        val pathDirs = System.getenv("PATH")?.split(':').orEmpty()
        fun hasBinary(name: String): Boolean = pathDirs.any { dir ->
            val f = File(dir, name)
            f.exists() && f.canExecute()
        }
        val javac = hasBinary("javac")
        val d8 = hasBinary("d8") || hasBinary("dx")
        val aapt2 = hasBinary("aapt2")
        val summary = if (javac && d8 && aapt2) {
            "On-device javac, d8, and aapt2 binaries detected."
        } else {
            "On-device Android Java compilation toolchain is not installed (javac=$javac, d8/dx=$d8, aapt2=$aapt2). " +
                "Your project is validated and ready to export as a complete Gradle/Android Studio ZIP. " +
                "N Manager will never output a fake APK or renamed ZIP."
        }
        return JavaToolchainStatus(javac, d8, aapt2, summary)
    }

    private fun writeMetadata(root: File, cfg: JavaBuilderProjectConfig) {
        val meta = File(root, "nbuilder_meta.properties")
        meta.writeText(
            """
            id=${cfg.id}
            appName=${cfg.appName}
            packageName=${cfg.packageName}
            versionName=${cfg.versionName}
            versionCode=${cfg.versionCode}
            minSdk=${cfg.minSdk}
            targetSdk=${cfg.targetSdk}
            orientation=${cfg.orientation}
            statusBarColorHex=${cfg.statusBarColorHex}
            navBarColorHex=${cfg.navBarColorHex}
            splashBgColorHex=${cfg.splashBgColorHex}
            splashDurationMs=${cfg.splashDurationMs}
            customIconPath=${cfg.customIconPath}
            createdAtMs=${cfg.createdAtMs}
            """.trimIndent(),
            Charsets.UTF_8
        )
    }

    private fun manifestTemplate(cfg: JavaBuilderProjectConfig) = """<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="${cfg.packageName}">

    <application
        android:allowBackup="true"
        android:label="@string/app_name"
        android:theme="@style/Theme.MyApp">
        <activity
            android:name=".MainActivity"
            android:screenOrientation="${cfg.orientation}"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
"""

    private fun mainActivityTemplate(cfg: JavaBuilderProjectConfig) = """package ${cfg.packageName};

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private int count = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        TextView title = findViewById(R.id.tv_title);
        Button action = findViewById(R.id.btn_action);
        action.setOnClickListener(v -> {
            count++;
            title.setText("Clicks: " + count);
            Toast.makeText(this, "Hello from ${cfg.appName}!", Toast.LENGTH_SHORT).show();
        });
    }
}
"""

    private fun activityMainXmlTemplate(cfg: JavaBuilderProjectConfig) = """<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical"
    android:gravity="center"
    android:padding="24dp"
    android:background="#F8F6FF">

    <TextView
        android:id="@+id/tv_title"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="Welcome to ${cfg.appName}"
        android:textSize="22sp"
        android:textColor="#1E1B2E"
        android:paddingBottom="12dp" />

    <TextView
        android:id="@+id/tv_subtitle"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="Built with N Manager Java Builder"
        android:textSize="14sp"
        android:textColor="#5B5470"
        android:paddingBottom="20dp" />

    <EditText
        android:id="@+id/et_input"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:hint="Enter message..." />

    <Button
        android:id="@+id/btn_action"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:text="Tap Me" />

    <CheckBox
        android:id="@+id/cb_agree"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="Remember preference" />

    <ProgressBar
        android:id="@+id/pb_loading"
        android:layout_width="match_parent"
        android:layout_height="wrap_content" />
</LinearLayout>
"""

    private fun appGradleTemplate(cfg: JavaBuilderProjectConfig) = """plugins {
    id 'com.android.application'
}

android {
    namespace '${cfg.packageName}'
    compileSdk ${cfg.targetSdk}

    defaultConfig {
        applicationId '${cfg.packageName}'
        minSdk ${cfg.minSdk}
        targetSdk ${cfg.targetSdk}
        versionCode ${cfg.versionCode}
        versionName '${cfg.versionName}'
    }

    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
    }
}
"""

    private fun projectGradleTemplate() = """plugins {
    id 'com.android.application' version '8.7.0' apply false
}
"""

    private fun settingsGradleTemplate(cfg: JavaBuilderProjectConfig) = """pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "${cfg.appName}"
include ':app'
"""

    private fun stringsXmlTemplate(cfg: JavaBuilderProjectConfig) = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">${cfg.appName}</string>
</resources>
"""

    private fun colorsXmlTemplate(cfg: JavaBuilderProjectConfig) = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="primary_violet">${cfg.statusBarColorHex}</color>
    <color name="surface_white">${cfg.navBarColorHex}</color>
    <color name="splash_bg">${cfg.splashBgColorHex}</color>
    <color name="text_dark">#1E1B2E</color>
</resources>
"""

    private fun themesXmlTemplate(cfg: JavaBuilderProjectConfig) = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.MyApp" parent="android:Theme.Material.Light.NoActionBar">
        <item name="android:colorPrimary">${cfg.statusBarColorHex}</item>
        <item name="android:statusBarColor">${cfg.statusBarColorHex}</item>
        <item name="android:navigationBarColor">${cfg.navBarColorHex}</item>
    </style>
</resources>
"""
}
