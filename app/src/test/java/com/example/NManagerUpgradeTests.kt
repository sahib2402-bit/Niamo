package com.example

import androidx.biometric.BiometricManager
import com.niamo.nmanager.dex.DexClassInfo
import com.niamo.nmanager.dex.DexEditorTreeBuilder
import com.niamo.nmanager.dex.DexFieldItem
import com.niamo.nmanager.dex.DexMethodItem
import com.niamo.nmanager.dex.DexSmaliEngine
import com.niamo.nmanager.dex.DexTreeRow
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.security.BiometricAuthHelper
import com.niamo.nmanager.security.BiometricAvailability
import com.niamo.nmanager.settings.DEFAULT_ACTION_MENU_ORDER
import com.niamo.nmanager.settings.RegexSmaliSnippet
import com.niamo.nmanager.settings.SettingsPreferencesRepository
import com.niamo.nmanager.settings.ThemeCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.path.createTempDirectory

class NManagerUpgradeTests {

    @Test
    fun storageCreatesAllTenSubfoldersSafely() {
        val tempRoot = createTempDirectory("nmanager_storage_test").toFile()
        try {
            val layout = NManagerStorage.ensureStructureAt(tempRoot, isPublic = false)
            assertEquals(13, layout.subfolders.size)
            assertTrue(layout.missingDirectories.isEmpty())
            val names = layout.subfolders.values.map { it.name }.toSet()
            assertTrue(names.containsAll(setOf(
                "APK", "Extracted APK", "Signed APK", "Cloned APK",
                "Optimized APK", "Protected APK", "Edited APK", "Backups", "Exports",
                "Logs", "Temp", "OCR Exports", "Web Projects"
            )))
            layout.subfolders.values.forEach { dir ->
                assertTrue("Expected ${dir.absolutePath} to exist", dir.exists() && dir.isDirectory)
                assertTrue(dir.canonicalPath.startsWith(tempRoot.canonicalPath))
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun dexExplorerTreeGroupsPackagesAndBucketsTooLongSegments() {
        val longPkg = "a".repeat(80)
        val classes = listOf(
            DexClassInfo("classes.dex", "L$longPkg/Foo;", "$longPkg.Foo", longPkg, "Foo", "java.lang.Object", emptyList(), 1, 2, 1),
            DexClassInfo("classes.dex", "Landroidx/core/App;", "androidx.core.App", "androidx.core", "App", "java.lang.Object", emptyList(), 1, 3, 0),
            DexClassInfo("classes.dex", "La/a;", "a.a", "a", "a", "java.lang.Object", emptyList(), 1, 1, 1)
        )
        val index = DexEditorTreeBuilder.buildIndex(classes)
        val collapsed = DexEditorTreeBuilder.flattenVisible(index, emptySet())
        val rootLabels = collapsed.filterIsInstance<DexTreeRow.FolderRow>().map { it.displayName }
        assertEquals(listOf(DexEditorTreeBuilder.TOO_LONG_FOLDER_NAME, "a", "androidx"), rootLabels)

        val expanded = DexEditorTreeBuilder.flattenVisible(index, setOf("androidx", "androidx/core"))
        assertTrue(expanded.any { it is DexTreeRow.ClassRow && it.classInfo.simpleName == "App" })
    }

    @Test
    fun dexSearchMatchersHandleCaseRegexExactAndExclude() {
        assertTrue(DexEditorTreeBuilder.matchesQuery("MainActivity", "main", matchCase = false, regex = false, exactlyMatch = false))
        assertFalse(DexEditorTreeBuilder.matchesQuery("MainActivity", "main", matchCase = true, regex = false, exactlyMatch = false))
        assertTrue(DexEditorTreeBuilder.matchesQuery("MainActivity", "^Main.*ty$", matchCase = true, regex = true, exactlyMatch = true))
        assertFalse(DexEditorTreeBuilder.matchesQuery("MainActivityHelper", "MainActivity", matchCase = true, regex = false, exactlyMatch = true))

        assertTrue(DexEditorTreeBuilder.matchesPathFilter("com.example.ui.Home", "/com/example", "kotlin, android", subdirs = true))
        assertFalse(DexEditorTreeBuilder.matchesPathFilter("androidx.core.View", "/", "androidx", subdirs = true))
        assertFalse(DexEditorTreeBuilder.matchesPathFilter("com.example.ui.Home", "com.example", "", subdirs = false))
    }

    @Test
    fun dexOpcodeReferenceAndJavaSummaryProduceUsefulOutput() {
        val opcode = DexSmaliEngine.lookupOpcodeReference("invoke-virtual")
        assertTrue(opcode.contains("virtual dispatch", ignoreCase = true))

        val cls = DexClassInfo("classes.dex", "Lcom/demo/Greeter;", "com.demo.Greeter", "com.demo", "Greeter", "java.lang.Object", listOf("java.io.Serializable"), 1, 1, 1)
        val summary = DexSmaliEngine.buildSmaliToJavaSummary(
            cls,
            listOf(DexMethodItem(cls.descriptor, "hello", "void", listOf("java.lang.String"), 1, 4)),
            listOf(DexFieldItem(cls.descriptor, "tag", "java.lang.String", 1))
        )
        assertTrue(summary.contains("class Greeter extends java.lang.Object implements java.io.Serializable"))
        assertTrue(summary.contains("void hello(java.lang.String p0)"))
    }

    @Test
    fun biometricStatusMappingAndPinHashRemainConsistent() {
        assertEquals(BiometricAvailability.READY, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_SUCCESS))
        assertEquals(BiometricAvailability.NONE_ENROLLED, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED))
        assertEquals(BiometricAvailability.NO_HARDWARE, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE))
        assertEquals(BiometricAvailability.HARDWARE_UNAVAILABLE, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE))

        val h1 = SettingsPreferencesRepository.hashPin("123456")
        val h2 = SettingsPreferencesRepository.hashPin("123456")
        assertEquals(64, h1.length)
        assertEquals(h1, h2)
    }

    @Test
    fun whiteVioletThemePresetExistsAndIsLight() {
        val theme = ThemeCatalog.allThemes.firstOrNull { it.id == "white_violet" }
        assertNotNull("Expected white_violet preset in ThemeCatalog", theme)
        assertFalse(theme!!.isDark)
        assertEquals("White & Violet", theme.name)
    }

    @Test
    fun actionMenuOrderHandlesReorderDuplicatesMissingAndEmpty() {
        assertEquals(DEFAULT_ACTION_MENU_ORDER, SettingsPreferencesRepository.parseActionMenuOrder(""))
        val parsed = SettingsPreferencesRepository.parseActionMenuOrder("rename,copy,copy,unknown_id,delete")
        assertEquals(DEFAULT_ACTION_MENU_ORDER.size, parsed.size)
        assertEquals("rename", parsed[0])
        assertEquals("copy", parsed[1])
        assertEquals("delete", parsed[2])
        assertTrue(parsed.containsAll(DEFAULT_ACTION_MENU_ORDER))
        val csv = SettingsPreferencesRepository.serializeActionMenuOrder(parsed)
        assertEquals(parsed, SettingsPreferencesRepository.parseActionMenuOrder(csv))
    }

    @Test
    fun regexSmaliSnippetsRoundTripSafely() {
        val sample = listOf(
            RegexSmaliSnippet("1", "Replace Tag", "const-string v0, \"old\"", "const-string v0, \"new\""),
            RegexSmaliSnippet("2", "Trim Spaces", "\\s+", " ")
        )
        val encoded = SettingsPreferencesRepository.encodeRegexSnippets(sample)
        val decoded = SettingsPreferencesRepository.decodeRegexSnippets(encoded)
        assertEquals(sample, decoded)
        assertTrue(SettingsPreferencesRepository.decodeRegexSnippets("not-json").isEmpty())
    }

    @Test
    fun smaliMethodRangeAndEscapeStringWork() {
        val lines = listOf(
            ".class public Lcom/demo/App;",
            ".method public onCreate()V",
            "    .locals 1",
            "    const-string v0, \"hi\"",
            "    return-void",
            ".end method"
        )
        val range = DexEditorTreeBuilder.detectCurrentMethod(lines, cursorLineOneBased = 4)
        assertNotNull(range)
        assertEquals(2, range!!.startLine)
        assertEquals(6, range.endLine)
        assertTrue(range.name.contains("onCreate()"))

        val escaped = DexEditorTreeBuilder.escapeSmaliString("line1\n\"quoted\"\\tab\t")
        assertEquals("line1\\n\\\"quoted\\\"\\\\tab\\t", escaped)
    }
}
