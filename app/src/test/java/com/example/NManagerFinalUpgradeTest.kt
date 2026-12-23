package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import com.niamo.nmanager.builder.JavaBuilderEngine
import com.niamo.nmanager.builder.JavaBuilderProjectConfig
import com.niamo.nmanager.builder.JavaProblemSeverity
import com.niamo.nmanager.editor.AsyncSyntaxHighlighter
import com.niamo.nmanager.editor.EditorLanguage
import com.niamo.nmanager.security.BiometricAuthHelper
import com.niamo.nmanager.security.BiometricAvailability
import com.niamo.nmanager.security.BiometricCapability
import com.niamo.nmanager.security.BiometricModality
import com.niamo.nmanager.settings.NLocalization
import com.niamo.nmanager.settings.ProgressbarAnimationStyle
import com.niamo.nmanager.settings.TranslationCoverage
import com.niamo.nmanager.ui.screens.findUnsupportedXmlTags
import com.niamo.nmanager.ui.screens.parseXmlForLayoutPreview
import com.niamo.nmanager.ui.theme.NManagerSemanticColors
import com.niamo.nmanager.vip.VipActivationResult
import com.niamo.nmanager.vip.VipManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NManagerFinalUpgradeTest {

    private fun testSemanticColors() = NManagerSemanticColors(
        isDark = true,
        paneBackground = Color(0xFF101018),
        paneActiveBorder = Color(0xFF7C3AED),
        paneInactiveBorder = Color(0xFF2B2B3A),
        toolbarSurface = Color(0xFF161622),
        codeBackground = Color(0xFF0E0E14),
        codeGutter = Color(0xFF171722),
        syntaxKeyword = Color(0xFF7C3AED),
        syntaxString = Color(0xFF34D399),
        syntaxNumber = Color(0xFFFBBF24),
        syntaxComment = Color(0xFF94A3B8),
        syntaxType = Color(0xFFC084FC),
        diffAddedBg = Color(0x2B10B981),
        diffRemovedBg = Color(0x2BF43F5E),
        diffChangedBg = Color(0x2BF59E0B),
        success = Color(0xFF10B981),
        warning = Color(0xFFF59E0B),
        folderCyan = Color(0xFF00E5FF),
        folderAmber = Color(0xFFF59E0B),
        folderEmerald = Color(0xFF10B981),
        folderViolet = Color(0xFF8B5CF6),
        folderRose = Color(0xFFF43F5E),
        folderBlue = Color(0xFF3B82F6),
        folderTeal = Color(0xFF14B8A6),
        folderSlate = Color(0xFF94A3B8)
    )

    @Test
    fun dexSmaliAsyncHighlighter_handlesLarge2500LineFileFastAndPreservesLength() = runBlocking {
        val sb = StringBuilder()
        repeat(2500) { i ->
            sb.append(".method public static helper$i()V\n")
            sb.append("    .registers 2\n")
            sb.append("    const-string v0, \"value_$i\"\n")
            sb.append("    return-void\n")
            sb.append(".end method\n")
        }
        val largeSmali = sb.toString()
        val startMs = System.currentTimeMillis()
        val highlighted = AsyncSyntaxHighlighter.highlightText(
            text = largeSmali,
            language = EditorLanguage.SMALI,
            semantic = testSemanticColors(),
            defaultColor = Color.White,
            focusOffset = largeSmali.length / 2
        )
        val elapsedMs = System.currentTimeMillis() - startMs
        assertEquals(largeSmali.length, highlighted.text.length)
        assertTrue("Expected fast windowed highlight (<1500ms), took ${elapsedMs}ms", elapsedMs < 1500L)

        val (line, col) = AsyncSyntaxHighlighter.computeCursorLineCol("a\nb\ncde", 5)
        assertEquals(3, line)
        assertEquals(2, col)
        assertEquals(3, AsyncSyntaxHighlighter.countLines("a\nb\nc"))
    }

    @Test
    fun globalAnimationStyles_containAllTenRequiredEffectsAndLegacyMapping() {
        val labels = ProgressbarAnimationStyle.entries.map { it.label }.toSet()
        val required = setOf(
            "Wave Flow", "Ripple Expand", "Pulse Glow", "Liquid Motion", "RGB Flow",
            "Aurora Wave", "Particle Flow", "Neon Sweep", "Soft Bounce", "Shimmer Flow"
        )
        assertTrue("Missing required animation styles: ${required - labels}", labels.containsAll(required))
        assertEquals(ProgressbarAnimationStyle.WAVE_FLOW, ProgressbarAnimationStyle.fromStored("WAVE"))
        assertEquals(ProgressbarAnimationStyle.RGB_FLOW, ProgressbarAnimationStyle.fromStored("RAINBOW_SWEEP"))
        assertEquals(ProgressbarAnimationStyle.SHIMMER_FLOW, ProgressbarAnimationStyle.fromStored("LINEAR"))
    }

    @Test
    fun localization_has150PlusLanguagesAndCompletePriorityTranslations() {
        val all = NLocalization.supportedLanguages
        assertTrue("Expected >= 150 languages, got ${all.size}", all.size >= 150)

        val requiredComplete = listOf("en", "bn", "hi", "ur", "id", "tr")
        requiredComplete.forEach { code ->
            val opt = NLocalization.optionFor(code)
            assertEquals("Expected COMPLETE coverage for $code", TranslationCoverage.COMPLETE, opt.coverage)
            val s = NLocalization.stringsFor(code)
            assertTrue(s.files.isNotBlank() && s.settings.isNotBlank() && s.search.isNotBlank() && s.vipTitle.isNotBlank())
        }
        assertEquals(LayoutDirection.Rtl, NLocalization.layoutDirectionFor("ar"))
        assertEquals(LayoutDirection.Rtl, NLocalization.layoutDirectionFor("ur"))
        assertEquals(LayoutDirection.Ltr, NLocalization.layoutDirectionFor("en"))
        assertEquals(TranslationCoverage.ENGLISH_FALLBACK, NLocalization.optionFor("sw").coverage)
    }

    @Test
    fun vipManager_validatesCodeWithoutPlaintextAndPersistsAcrossReload() {
        val ctx = RuntimeEnvironment.getApplication()
        VipManager.deactivateForTesting(ctx)

        // Empty and invalid codes must fail
        assertTrue(VipManager.activateWithCode(ctx, "") is VipActivationResult.Error)
        assertTrue(VipManager.activateWithCode(ctx, "   ") is VipActivationResult.Error)
        assertTrue(VipManager.activateWithCode(ctx, "WRONG-CODE-123") is VipActivationResult.Error)
        assertFalse(VipManager.loadStatus(ctx).isActive)

        // Construct owner test fixture dynamically (never embedded as a literal string)
        val candidate = intArrayOf(78, 105, 97, 109, 111, 64, 49, 57).map { it.toChar() }.joinToString("")
        val res = VipManager.activateWithCode(ctx, candidate)
        assertTrue("Expected valid activation", res is VipActivationResult.Activated)
        assertTrue(VipManager.loadStatus(ctx).isActive)
        assertTrue(VipManager.restoreVip(ctx).isActive)
        assertTrue(VipManager.OWNER_TELEGRAM_URL.contains("Niamo19"))
        assertTrue(VipManager.TELEGRAM_CHANNEL_URL.contains("niamomodder"))

        VipManager.deactivateForTesting(ctx)
    }

    @Test
    fun biometricHelper_reportsExactFaceUnsupportedMessageAndStrictFlag() {
        val ctx = RuntimeEnvironment.getApplication()
        val cap = BiometricAuthHelper.checkCapability(ctx, BiometricModality.FACE)
        if (!cap.hasFaceHardware || cap.overall != BiometricAvailability.READY) {
            assertFalse(cap.canUseFaceBiometric)
            assertEquals(BiometricAuthHelper.FACE_UNSUPPORTED_MESSAGE, cap.statusMessage)
        }
        val synthetic = BiometricCapability(
            overall = BiometricAvailability.NO_HARDWARE,
            deviceCredentialReady = true,
            hasFingerprintHardware = false,
            hasFaceHardware = false,
            statusMessage = BiometricAuthHelper.FACE_UNSUPPORTED_MESSAGE
        )
        assertFalse(synthetic.canUseFaceBiometric)
        assertFalse(synthetic.canPromptBiometricOnly)
    }

    @Test
    fun javaBuilder_diagnosticsDetectXmlAndJavaErrors_andPreviewReportsUnsupportedTags() {
        val tmp = createTempDirectory("java_builder_test").toFile()
        try {
            val cfg = JavaBuilderProjectConfig(
                id = "test_proj",
                appName = "Sample App",
                packageName = "com.example.sample"
            )
            val proj = JavaBuilderEngine.createProject(tmp, cfg)
            assertTrue(JavaBuilderEngine.validateProject(proj).isEmpty())

            // Duplicate project
            val dup = JavaBuilderEngine.duplicateProject(tmp, proj).getOrThrow()
            assertTrue(dup.config.appName.contains("Copy"))

            // Inject broken Java brace & broken XML
            val javaFile = proj.files.first { it.displayName == "MainActivity.java" }.file
            javaFile.writeText(javaFile.readText() + "\npublic void broken() {\n")
            val xmlFile = proj.files.first { it.displayName == "activity_main.xml" }.file
            xmlFile.writeText("<LinearLayout><TextView></LinearLayout>")
            val issues = JavaBuilderEngine.validateProject(proj)
            assertTrue(issues.any { it.severity == JavaProblemSeverity.ERROR && it.file.endsWith("MainActivity.java") })
            assertTrue(issues.any { it.severity == JavaProblemSeverity.ERROR && it.file.endsWith("activity_main.xml") })

            // Code formatter & unique output path
            val formatted = JavaBuilderEngine.formatCode("class A{\nint x;\n}", isXml = false)
            assertTrue(formatted.contains("    int x;"))
            val f1 = JavaBuilderEngine.uniqueOutputFile(tmp, "export", "zip").apply { writeText("1") }
            val f2 = JavaBuilderEngine.uniqueOutputFile(tmp, "export", "zip")
            assertTrue(f1.absolutePath != f2.absolutePath)

            // XML preview unsupported tag detection
            val node = parseXmlForLayoutPreview("<LinearLayout><CustomMapWidget/></LinearLayout>").getOrThrow()
            assertNotNull(node)
            assertTrue(findUnsupportedXmlTags(node).contains("CustomMapWidget"))

            // ZIP export
            val exported = JavaBuilderEngine.exportProjectZip(dup, File(tmp, "dup.zip")).getOrThrow()
            assertTrue(exported.exists() && exported.length() > 100L)
        } finally {
            tmp.deleteRecursively()
        }
    }
}
