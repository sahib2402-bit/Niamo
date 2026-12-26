package com.example

import androidx.compose.ui.unit.LayoutDirection
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.niamo.nmanager.settings.NLocalization
import com.niamo.nmanager.settings.TranslationCoverage
import com.niamo.nmanager.smali.NAutoSmaliPatcherEngine
import com.niamo.nmanager.smali.SmaliPatchPattern
import com.niamo.nmanager.smali.SmaliPatchPatternStore
import com.niamo.nmanager.smali.SmaliPatchSafetyGuard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NAutoSmaliPatcherAndL10nTest {

    @Test
    fun safetyGuard_blocksProtectedChecksAndBlindReplacements() {
        val emptyPattern = SmaliPatchPattern(
            name = "Empty",
            originalPattern = "",
            replacementPattern = "nop"
        )
        assertFalse(SmaliPatchSafetyGuard.evaluatePattern(emptyPattern).allowed)

        val tooShort = SmaliPatchPattern(
            name = "Too short",
            originalPattern = "nop",
            replacementPattern = "# nop"
        )
        assertFalse(SmaliPatchSafetyGuard.evaluatePattern(tooShort).allowed)

        val protectedSamples = listOf(
            "invoke-static {p1}, Lcom/vendor/guard/SignatureVerifier;->verifySignature(Landroid/content/Context;)V",
            "invoke-virtual {p0}, Landroid/content/pm/PackageManager;->checkSignatures(II)I",
            "invoke-static {v0}, Lcom/example/billing/BillingClient;->startConnection()V",
            "invoke-static {p0}, Lcom/example/integrity/PlayIntegrityHelper;->request()V"
        )
        for (sample in protectedSamples) {
            val res = SmaliPatchSafetyGuard.evaluatePattern(
                SmaliPatchPattern(name = "Test Guard", originalPattern = sample, replacementPattern = "nop")
            )
            assertFalse("Expected guard to block: $sample", res.allowed)
        }

        // Protected context check should block protected classes
        assertFalse(SmaliPatchSafetyGuard.isProtectedContext("Lcom/example/LicenseClient;").allowed)
        assertTrue(SmaliPatchSafetyGuard.isProtectedContext("Lcom/example/ui/DebugBanner;").allowed)
    }

    @Test
    fun safetyGuard_rejectsUnbalancedSyntaxAndAllowsHarmlessRefactor() {
        val unbalancedQuote = SmaliPatchPattern(
            name = "Broken Quote",
            originalPattern = "const-string v0, \"OldTag\"",
            replacementPattern = "const-string v0, \"NewTag"
        )
        assertFalse(SmaliPatchSafetyGuard.evaluatePattern(unbalancedQuote).allowed)

        val unbalancedBrace = SmaliPatchPattern(
            name = "Broken Brace",
            originalPattern = "invoke-static {v0}, Lorg/example/LogHelper;->tag(Ljava/lang/String;)V",
            replacementPattern = "invoke-static {v0, Lorg/example/LogHelper;->tag(Ljava/lang/String;)V"
        )
        assertFalse(SmaliPatchSafetyGuard.evaluatePattern(unbalancedBrace).allowed)

        val harmless = SmaliPatchPattern(
            name = "Rename Debug Tag",
            originalPattern = "const-string v0, \"NManagerDemoOld\"",
            replacementPattern = "const-string v0, \"NManagerDemoNew\""
        )
        assertTrue(SmaliPatchSafetyGuard.evaluatePattern(harmless).allowed)
    }

    @Test
    fun autoSmaliEngine_realAssemblePatchAndVerifyDex() {
        val sampleSmali = """
            .class public Lcom/example/demo/TagHolder;
            .super Ljava/lang/Object;

            .method public static getTag()Ljava/lang/String;
                .registers 1

                const-string v0, "NManagerDemoOld"

                return-object v0
            .end method
        """.trimIndent()

        // 1. Verify initial Smali assembles cleanly into a real DEX class
        val initialClasses = NAutoSmaliPatcherEngine
            .assembleAndValidateSmali(listOf("TagHolder" to sampleSmali), apiLevel = 24)
            .getOrThrow()
        assertEquals(1, initialClasses.size)

        // 2. Disassemble via real baksmali and perform exact replacement
        val disassembled = NAutoSmaliPatcherEngine.disassembleClass(initialClasses.first())
        val (patchedSmali, hitCount) = NAutoSmaliPatcherEngine.applyExactReplacement(
            smaliSource = disassembled,
            originalPattern = "const-string v0, \"NManagerDemoOld\"",
            replacementPattern = "const-string v0, \"NManagerDemoNew\""
        )
        assertEquals(1, hitCount)

        // 3. Reassemble & validate patched DEX class with real Smali assembler + DexFileFactory
        val patchedClasses = NAutoSmaliPatcherEngine
            .assembleAndValidateSmali(listOf("TagHolder" to patchedSmali), apiLevel = 24)
            .getOrThrow()
        assertEquals(1, patchedClasses.size)

        val strings = patchedClasses.first().methods
            .flatMap { it.implementation?.instructions?.toList().orEmpty() }
            .filterIsInstance<ReferenceInstruction>()
            .mapNotNull { (it.reference as? StringReference)?.string }

        assertTrue("Expected updated tag in compiled DEX", "NManagerDemoNew" in strings)
        assertFalse("Old tag should be replaced", "NManagerDemoOld" in strings)
    }

    @Test
    fun patternStore_persistsAddEditToggleAndDelete() = runBlocking {
        val tempFile = Files.createTempFile("nmanager_patterns_test", ".json").toFile()
        try {
            val store = SmaliPatchPatternStore(tempFile)
            tempFile.delete() // Force default seeding on first load

            val defaults = store.loadPatterns()
            assertEquals(1, defaults.size)
            assertFalse("Built-in sample should start disabled", defaults.first().enabled)

            val custom = SmaliPatchPattern(
                id = "custom_1",
                name = "Debug Label",
                originalPattern = "const-string v0, \"ALPHA\"",
                replacementPattern = "const-string v0, \"BETA\"",
                enabled = true,
                description = "Sample unit test rule"
            )
            store.upsert(custom)
            val afterAdd = store.loadPatterns()
            assertTrue(afterAdd.any { it.id == "custom_1" && it.enabled })

            store.setEnabled("custom_1", false)
            assertFalse(store.loadPatterns().first { it.id == "custom_1" }.enabled)

            store.upsert(custom.copy(name = "Debug Label Updated", enabled = true))
            val updated = store.loadPatterns().first { it.id == "custom_1" }
            assertEquals("Debug Label Updated", updated.name)
            assertTrue(updated.enabled)

            store.delete("custom_1")
            assertFalse(store.loadPatterns().any { it.id == "custom_1" })
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun globalLocalization_allPriorityLanguagesCompleteAndRtlCorrect() {
        val required = listOf("en", "bn", "hi", "ur", "tr", "ar", "zh", "ja", "ko", "id")
        val en = NLocalization.stringsFor("en")

        for (code in required) {
            val opt = NLocalization.optionFor(code)
            assertEquals("Expected COMPLETE coverage for $code", TranslationCoverage.COMPLETE, opt.coverage)

            val s = NLocalization.stringsFor(code)
            val allFields = listOf(
                s.files, s.tools, s.settings, s.search, s.cancel, s.save, s.close,
                s.dualPane, s.gridView, s.listView, s.hiddenFiles, s.bookmarks,
                s.recentFiles, s.recycleBin, s.installedApps, s.storageAnalyzer,
                s.toolsHub, s.autoSmaliPatcher, s.smaliSelectApk, s.smaliPatternManager,
                s.smaliRebuildAndSign, s.smaliGuardNotice, s.newFolder, s.emptyFolder,
                s.loading, s.languageManagerTitle, s.sectionEditor, s.sectionFileManager
            )
            assertTrue("Blank string found in locale '$code'", allFields.all { it.isNotBlank() })

            if (code != "en") {
                assertTrue("Expected localized drawer label for $code", s.settings != en.settings)
                assertTrue("Expected localized Tools Hub title for $code", s.toolsHub != en.toolsHub)
                assertTrue("Expected localized Smali button for $code", s.smaliSelectApk != en.smaliSelectApk)
                assertTrue("Expected localized Smali guard notice for $code", s.smaliGuardNotice != en.smaliGuardNotice)
            }
        }

        // Verify RTL layout direction for Arabic and Urdu, LTR for others
        assertEquals(LayoutDirection.Rtl, NLocalization.layoutDirectionFor("ar"))
        assertEquals(LayoutDirection.Rtl, NLocalization.layoutDirectionFor("ur"))
        listOf("en", "bn", "hi", "tr", "zh", "ja", "ko", "id").forEach { code ->
            assertEquals("Expected LTR for $code", LayoutDirection.Ltr, NLocalization.layoutDirectionFor(code))
        }
    }
}
