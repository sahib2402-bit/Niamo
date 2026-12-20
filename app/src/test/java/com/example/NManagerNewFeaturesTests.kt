package com.example

import com.niamo.nmanager.apk.NApkEditorEngine
import com.niamo.nmanager.tools.KeywordCategory
import com.niamo.nmanager.tools.ModdingKeywordEntry
import com.niamo.nmanager.tools.ModdingKeywordsData
import com.niamo.nmanager.ui.screens.DecompileP4iripConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NManagerNewFeaturesTests {

    @Test
    fun moddingKeywordsContainsOver300UniqueEntriesWithFakeLabel() {
        val list = ModdingKeywordsData.BUILT_IN_KEYWORDS
        assertTrue("Expected 300+ built-in keywords, got ${list.size}", list.size >= 300)
        assertEquals(list.size, list.map { it.id }.toSet().size)
        list.forEach { entry ->
            assertTrue(entry.displayWithFake.endsWith("(Fake)"))
        }
    }

    @Test
    fun moddingKeywordsCopyFormattingRetainsNumbersAndFakeLabel() {
        val first = ModdingKeywordsData.BUILT_IN_KEYWORDS[0]
        val fifth = ModdingKeywordsData.BUILT_IN_KEYWORDS[4]
        assertEquals("${first.keyword} (Fake)", ModdingKeywordsData.formatSingleCopy(first))
        val selected = ModdingKeywordsData.formatNumberedList(listOf(1 to first, 5 to fifth))
        assertEquals("1. ${first.keyword} (Fake)\n5. ${fifth.keyword} (Fake)", selected)
    }

    @Test
    fun moddingKeywordsCustomAndIdCodecsRoundTripCleanly() {
        val custom = listOf(
            ModdingKeywordEntry(id = "custom_1", keyword = "demoFlag", category = KeywordCategory.CUSTOM, isCustom = true)
        )
        assertEquals(custom, ModdingKeywordsData.decodeCustomKeywords(ModdingKeywordsData.encodeCustomKeywords(custom)))
        val ids = listOf("vip_premium:isvip", "custom_1")
        assertEquals(ids, ModdingKeywordsData.decodeIds(ModdingKeywordsData.encodeIds(ids)))
    }

    @Test
    fun nApkEditorValidatesFieldsSafely() {
        assertNull(
            NApkEditorEngine.validateEdits(
                originalPackage = "com.example.app",
                newAppName = "My Edited App",
                newPackageName = "com.example.app.edited",
                newVersionName = "2.0.1",
                newVersionCodeRaw = "42"
            )
        )
        // Same package allowed when only editing label/version/icon
        assertNull(
            NApkEditorEngine.validateEdits(
                originalPackage = "com.example.app",
                newAppName = "Renamed",
                newPackageName = "com.example.app",
                newVersionName = "1.1",
                newVersionCodeRaw = "2"
            )
        )
        assertNotNull(NApkEditorEngine.validateEdits("com.example.app", "", "com.example.app", "1.0", "1"))
        assertNotNull(NApkEditorEngine.validateEdits("com.example.app", "OK", "badpkg", "1.0", "1"))
        assertNotNull(NApkEditorEngine.validateEdits("com.example.app", "OK", "com.example.app", "", "1"))
        assertNotNull(NApkEditorEngine.validateEdits("com.example.app", "OK", "com.example.app", "1.0", "0"))
        assertNotNull(NApkEditorEngine.validateEdits("com.example.app", "OK", "com.example.app", "1.0", "abc"))
    }

    @Test
    fun decompileP4iripConstantsAreMarkedSimulationOnly() {
        assertTrue(DecompileP4iripConstants.SIMULATION_NOTICE.contains("SIMULATION ONLY"))
        assertTrue(DecompileP4iripConstants.SAMPLE_LABEL.contains("SIMULATION SAMPLE"))
        assertTrue(DecompileP4iripConstants.SMALI_SAMPLE_METHOD.contains(DecompileP4iripConstants.TARGET_SMALI_LINE))
    }
}
