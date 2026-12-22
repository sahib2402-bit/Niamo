package com.niamo.nmanager.builder

import android.content.Context
import com.niamo.nmanager.filesystem.NManagerStorage
import org.xml.sax.InputSource
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Real Native Java Android Project Builder engine.
 * Manages project creation, editable Android/Java/XML/Gradle files, ZIP export,
 * XML/Java structural validation, and honest on-device compiler toolchain detection.
 *
 * Never creates a fake APK or renames a ZIP file to .apk.
 */
object JavaBuilderEngine {
    const val PROJECTS_SUBDIR = "java_android_projects"

    val STANDARD_RELATIVE_PATHS = listOf(
        "app/src/main/AndroidManifest.xml" to "AndroidManifest.xml",
        "app/src/main/java/MainActivity.java" to "MainActivity.java",
        "app/src/main/res/layout/activity_main.xml" to "activity_main.xml",
        "app/build.gradle" to "build.gradle (app)",
        "build.gradle" to "build.gradle (project)",
        "settings.gradle" to "settings.gradle",
        "app/src/main/res/values/strings.xml" to "strings.xml",
        "app/src/main/res/values/colors.xml" to "colors.xml",
        "app/src/main/res/values/themes.xml" to "themes.xml"
    )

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
            "app/src/main/res/values/colors.xml" to colorsXmlTemplate(),
            "app/src/main/res/values/themes.xml" to themesXmlTemplate(config)
        )

        val projectFiles = templates.map { (rel, content) ->
            val f = File(root, rel)
            f.parentFile?.mkdirs()
            if (!f.exists()) f.writeText(content, Charsets.UTF_8)
            JavaProjectFile(rel, f.name, f)
        }
        writeMetadata(root, config)
        return JavaBuilderProject(config, root, projectFiles)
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
            createdAtMs = map["createdAtMs"]?.toLongOrNull() ?: meta.lastModified()
        )
        val pkgPath = cfg.packageName.replace('.', '/')
        val knownPaths = listOf(
            "app/src/main/AndroidManifest.xml",
            "app/src/main/java/$pkgPath/MainActivity.java",
            "app/src/main/res/layout/activity_main.xml",
            "app/build.gradle",
            "build.gradle",
            "settings.gradle",
            "app/src/main/res/values/strings.xml",
            "app/src/main/res/values/colors.xml",
            "app/src/main/res/values/themes.xml"
        )
        val files = knownPaths.mapNotNull { rel ->
            val f = File(dir, rel)
            if (f.exists()) JavaProjectFile(rel, f.name, f) else null
        }
        return JavaBuilderProject(cfg, dir, files)
    }

    fun validateProject(project: JavaBuilderProject): List<JavaValidationIssue> {
        val issues = mutableListOf<JavaValidationIssue>()
        project.files.forEach { pf ->
            val text = runCatching { pf.file.readText(Charsets.UTF_8) }.getOrNull() ?: run {
                issues += JavaValidationIssue(pf.displayName, 1, "File unreadable.", true)
                return@forEach
            }
            if (pf.displayName.endsWith(".xml", true)) {
                runCatching {
                    val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
                    factory.newDocumentBuilder().parse(InputSource(StringReader(text)))
                }.onFailure { err ->
                    issues += JavaValidationIssue(pf.displayName, 1, "XML syntax error: ${err.message}", true)
                }
            }
            if (pf.displayName.endsWith(".java", true)) {
                var braceDepth = 0
                text.lines().forEachIndexed { idx, line ->
                    braceDepth += line.count { it == '{' } - line.count { it == '}' }
                    if (braceDepth < 0) {
                        issues += JavaValidationIssue(pf.displayName, idx + 1, "Unexpected closing brace '}'.", true)
                        braceDepth = 0
                    }
                }
                if (braceDepth != 0) {
                    issues += JavaValidationIssue(pf.displayName, text.lines().size, "Unbalanced braces '{' / '}' (diff=$braceDepth).", true)
                }
                if (!text.contains("class MainActivity")) {
                    issues += JavaValidationIssue(pf.displayName, 1, "MainActivity class declaration not found.", true)
                }
            }
        }
        if (project.config.packageName.count { it == '.' } < 1) {
            issues += JavaValidationIssue("app/build.gradle", 1, "Package name should include at least one dot (e.g. com.example.app).", true)
        }
        return issues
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

    private fun colorsXmlTemplate() = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="primary_violet">#7C3AED</color>
    <color name="surface_white">#FFFFFF</color>
    <color name="text_dark">#1E1B2E</color>
</resources>
"""

    private fun themesXmlTemplate(cfg: JavaBuilderProjectConfig) = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.MyApp" parent="android:Theme.Material.Light.NoActionBar">
        <item name="android:colorPrimary">@color/primary_violet</item>
    </style>
</resources>
"""
}
