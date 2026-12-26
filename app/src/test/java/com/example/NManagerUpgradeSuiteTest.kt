package com.example

import androidx.compose.ui.unit.LayoutDirection
import com.niamo.nmanager.dex.DexSearchOptions
import com.niamo.nmanager.dex.DexSearchType
import com.niamo.nmanager.performance.BottleneckCategory
import com.niamo.nmanager.performance.DeviceHealthInfo
import com.niamo.nmanager.performance.PerformanceManager
import com.niamo.nmanager.performance.PerformanceMode
import com.niamo.nmanager.performance.PerformanceSnapshot
import com.niamo.nmanager.performance.RecompositionTracker
import com.niamo.nmanager.settings.LauncherIconCatalog
import com.niamo.nmanager.settings.NLocalization
import com.niamo.nmanager.settings.ThemeCatalog
import com.niamo.nmanager.settings.TranslationCoverage
import com.niamo.nmanager.ui.components.ApkFunctionAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NManagerUpgradeSuiteTest {

    @Test
    fun performanceModesApplyDistinctPolicies() {
        val normal = PerformanceManager.computePolicy(PerformanceMode.NORMAL)
        val smart = PerformanceManager.computePolicy(PerformanceMode.SMART, isMemoryPressure = true)
        val extreme = PerformanceManager.computePolicy(PerformanceMode.EXTREME)

        assertFalse(normal.disableParticles)
        assertEquals(3, normal.maxParallelWorkers)

        assertTrue(smart.disableParticles)
        assertTrue(smart.disableBlurAndShadows)
        assertTrue(smart.lightweightPreviews)

        assertTrue(extreme.reduceAnimations)
        assertTrue(extreme.disableTransitions)
        assertTrue(extreme.disableParticles)
        assertTrue(extreme.disableBlurAndShadows)
        assertTrue(extreme.lightweightPreviews)
        assertEquals(1, extreme.maxParallelWorkers)
    }

    @Test
    fun performanceManagerClassifiesBottlenecksAndRespectsActiveBuild() {
        PerformanceManager.clearHistory()
        val healthy = PerformanceSnapshot(currentFps = 60, displayRefreshRateHz = 60f)
        assertEquals(BottleneckCategory.NONE, PerformanceManager.classifyBottleneck(healthy))

        val memPress = PerformanceSnapshot(
            javaHeapUsedMb = 450,
            javaHeapMaxMb = 512,
            isLowMemory = true
        )
        assertEquals(BottleneckCategory.MEMORY_PRESSURE, PerformanceManager.classifyBottleneck(memPress))

        val thermal = PerformanceSnapshot(
            deviceHealth = DeviceHealthInfo(thermalSeverity = 4, thermalStatusLabel = "Critical")
        )
        assertEquals(BottleneckCategory.THERMAL_THROTTLE, PerformanceManager.classifyBottleneck(thermal))

        val buildSafeEvent = PerformanceManager.runSafeOptimization(
            triggerReason = "Memory spike during build",
            snapshot = memPress,
            isBuildActive = true
        )
        assertTrue(buildSafeEvent.deferredForBuild)
        assertTrue(buildSafeEvent.actionsTaken.any { it.contains("build", ignoreCase = true) })

        RecompositionTracker.reset()
        RecompositionTracker.record("Files")
        RecompositionTracker.record("Files")
        assertEquals(2L, RecompositionTracker.total())
    }

    @Test
    fun allNineRequestedLanguagesAreCompleteAndTranslated() {
        val required = listOf("en", "bn", "hi", "ur", "tr", "ar", "zh", "ja", "ko")
        val en = NLocalization.stringsFor("en")
        required.forEach { code ->
            val opt = NLocalization.optionFor(code)
            assertEquals("Coverage must be COMPLETE for $code", TranslationCoverage.COMPLETE, opt.coverage)
            val s = NLocalization.stringsFor(code)
            if (code != "en") {
                assertNotEquals("files should be translated for $code", en.files, s.files)
                assertNotEquals("settings should be translated for $code", en.settings, s.settings)
                assertNotEquals("performanceCenter should be translated for $code", en.performanceCenter, s.performanceCenter)
            }
        }
        assertEquals(LayoutDirection.Rtl, NLocalization.layoutDirectionFor("ar"))
        assertEquals(LayoutDirection.Rtl, NLocalization.layoutDirectionFor("ur"))
        assertEquals(LayoutDirection.Ltr, NLocalization.layoutDirectionFor("en"))
        assertEquals(LayoutDirection.Ltr, NLocalization.layoutDirectionFor("bn"))
    }

    @Test
    fun fourteenNewDistinctLogosAndThemesRegistered() {
        val v2Logos = LauncherIconCatalog.logos.filter { it.id.startsWith("v2_") }
        assertTrue("Expected >= 14 new v2 logos, got ${v2Logos.size}", v2Logos.size >= 14)
        assertEquals("New v2 logo drawables must all be unique", v2Logos.size, v2Logos.map { it.drawableRes }.distinct().size)
        assertEquals("All logo IDs must be unique", LauncherIconCatalog.logos.size, LauncherIconCatalog.logos.map { it.id }.distinct().size)

        val expectedThemeIds = listOf(
            "minimal_white_pro", "midnight_black_pro", "royal_obsidian", "frosted_glass_pro",
            "champagne_gold_pro", "arctic_silver", "deep_ocean_pro", "emerald_classic",
            "burgundy_luxury", "carbon_graphite", "soft_lavender_pro", "modern_classic",
            "minimal_monochrome", "premium_dark_glass"
        )
        expectedThemeIds.forEach { id ->
            assertTrue("Missing theme $id", ThemeCatalog.allThemes.any { it.id == id })
        }
        assertEquals("All theme IDs must be unique", ThemeCatalog.allThemes.size, ThemeCatalog.allThemes.map { it.id }.distinct().size)
    }

    @Test
    fun dexSearchSupportsIntegerHexAndAllTypes() {
        val opts = DexSearchOptions(query = "1F", type = DexSearchType.INTEGER, isHex = true)
        assertTrue(opts.isHex)
        val types = DexSearchType.entries.toSet()
        assertTrue(types.contains(DexSearchType.STRING))
        assertTrue(types.contains(DexSearchType.INTEGER))
        assertTrue(types.contains(DexSearchType.FIELD_NAME))
        assertTrue(types.contains(DexSearchType.METHOD_NAME))
        assertTrue(types.contains(DexSearchType.SMALI))
    }

    @Test
    fun apkFunctionsMenuExcludesSignatureBypassActions() {
        val labels = ApkFunctionAction.entries.map { it.label.lowercase() }
        assertFalse("Must never include Kill Signature Verification", labels.any { it.contains("kill signature") })
        assertTrue(labels.any { it.contains("signature verification audit") })
        assertTrue(labels.any { it.contains("clone apk") })
        assertTrue(labels.any { it.contains("sign apk") })
    }
}
