package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.converter.BitWidthOption
import com.niamo.nmanager.converter.ConversionParseResult
import com.niamo.nmanager.converter.NConverterEngine
import com.niamo.nmanager.converter.NumberBase
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.sleep.BedtimeSchedule
import com.niamo.nmanager.sleep.FocusSchedule
import com.niamo.nmanager.sleep.NSleepEngine
import com.niamo.nmanager.sleep.SleepGoalConfig
import com.niamo.nmanager.ui.components.LocalMembershipStatus
import com.niamo.nmanager.ui.components.NManagerAboutMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NManagerFeaturesAndCrashFixTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    // -------------------------------------------------------------------------
    // Part 1: Critical Startup Crash Fix — NManagerStorage
    // -------------------------------------------------------------------------

    @Test
    fun storage_allSubfoldersValid_andIdempotent() {
        val tempRoot = Files.createTempDirectory("nm_storage_ok_").toFile()
        try {
            val first = NManagerStorage.ensureStructureAt(tempRoot, isPublic = false)
            val second = NManagerStorage.ensureStructureAt(tempRoot, isPublic = false)

            assertEquals(NManagerStorage.Subfolder.entries.size, first.subfolders.size)
            assertEquals(NManagerStorage.Subfolder.entries.size, second.subfolders.size)
            assertTrue(first.rejectedDirectories.isEmpty())
            assertTrue(second.rejectedDirectories.isEmpty())
            NManagerStorage.Subfolder.entries.forEach { sf ->
                val dir = first.subfolders[sf]
                assertNotNull("Missing subdir $sf", dir)
                assertTrue("Expected directory to exist: $sf", dir!!.exists() && dir.isDirectory)
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun storage_ensureStructureSafe_returnsReadyWithoutCrashing() {
        val state = NManagerStorage.ensureStructureSafe(context)
        assertTrue("Expected Ready state, got $state", state is NManagerStorage.StorageInitState.Ready)
        val ready = state as NManagerStorage.StorageInitState.Ready
        assertTrue(ready.layout.rejectedDirectories.isEmpty())
        assertTrue(ready.layout.rootDir.exists())
    }

    @Test
    fun storage_rejectsTraversalAbsoluteAndInvalidSubfolderNames() {
        val tempRoot = Files.createTempDirectory("nm_storage_sec_").toFile()
        try {
            val badNames = listOf(
                "",
                "   ",
                " APK",
                "APK ",
                ".",
                "..",
                "../evil",
                "APK/../evil",
                "a/b",
                "a\\b",
                "/abs/path",
                "APK\u0000bad",
                "C:\\Windows",
            )
            badNames.forEach { bad ->
                val rejected = runCatching {
                    NManagerStorage.resolveSafeSubdirName(tempRoot, bad)
                }.isFailure
                assertTrue("Expected resolveSafeSubdirName to reject: '$bad'", rejected)
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun storage_rejectsSymlinkEscapingRoot() {
        val tempRoot = Files.createTempDirectory("nm_symlink_root_").toFile()
        val outsideDir = Files.createTempDirectory("nm_symlink_outside_").toFile()
        try {
            val linkFile = File(tempRoot, "Escaped")
            val created = runCatching {
                Files.createSymbolicLink(linkFile.toPath(), outsideDir.toPath())
                true
            }.getOrDefault(false)
            if (created) {
                val rejected = runCatching {
                    NManagerStorage.resolveSafeSubdirName(tempRoot, "Escaped")
                }.isFailure
                assertTrue("Expected symlink escape to be rejected", rejected)
            }
        } finally {
            tempRoot.deleteRecursively()
            outsideDir.deleteRecursively()
        }
    }

    // -------------------------------------------------------------------------
    // Part 2: N Converter
    // -------------------------------------------------------------------------

    @Test
    fun converter_decimal5000_exactMatchesAllBasesAndSmali() {
        val res = NConverterEngine.convert("5000", NumberBase.DECIMAL, NumberBase.HEX, BitWidthOption.BIT_16)
        assertTrue(res is ConversionParseResult.Success)
        val out = (res as ConversionParseResult.Success).output
        assertEquals("5000", out.decimal)
        assertEquals("1388", out.hex)
        assertEquals("1001110001000", out.binary)
        assertEquals("11610", out.octal)
        assertEquals("1388", out.twosComplementHex)
        assertNull(out.twosComplementError)
        assertTrue(out.smaliConstHint.contains("const/16"))
    }

    @Test
    fun converter_negativeTwosComplement_andPrefixes() {
        val neg = (NConverterEngine.convert("-42", NumberBase.DECIMAL, NumberBase.HEX, BitWidthOption.BIT_8)
            as ConversionParseResult.Success).output
        assertEquals("D6", neg.twosComplementHex)
        assertEquals("11010110", neg.twosComplementBinary)

        val hexPrefixed = (NConverterEngine.convert("0xFF", NumberBase.HEX, NumberBase.DECIMAL)
            as ConversionParseResult.Success).output
        assertEquals("255", hexPrefixed.decimal)

        val binPrefixed = (NConverterEngine.convert("0b1010", NumberBase.BINARY, NumberBase.DECIMAL)
            as ConversionParseResult.Success).output
        assertEquals("10", binPrefixed.decimal)

        val octPrefixed = (NConverterEngine.convert("0o755", NumberBase.OCTAL, NumberBase.DECIMAL)
            as ConversionParseResult.Success).output
        assertEquals("493", octPrefixed.decimal)
    }

    @Test
    fun converter_overflow_invalidInput_leadingZeros_andBigInteger() {
        val overflow = (NConverterEngine.convert("5000", NumberBase.DECIMAL, NumberBase.HEX, BitWidthOption.BIT_8)
            as ConversionParseResult.Success).output
        assertNotNull(overflow.twosComplementError)

        val invalid = NConverterEngine.convert("102", NumberBase.BINARY, NumberBase.DECIMAL)
        assertTrue(invalid is ConversionParseResult.Error)

        val padded = (NConverterEngine.convert("10", NumberBase.DECIMAL, NumberBase.HEX, BitWidthOption.BIT_16, preserveLeadingZeros = true)
            as ConversionParseResult.Success).output
        assertEquals("000A", padded.hex)

        val hugeStr = "123456789012345678901234567890"
        val huge = (NConverterEngine.convert(hugeStr, NumberBase.DECIMAL, NumberBase.HEX, BitWidthOption.AUTO)
            as ConversionParseResult.Success).output
        assertEquals(hugeStr, huge.decimal)
        assertTrue(huge.minimumUnsignedBits > 64)
    }

    // -------------------------------------------------------------------------
    // Part 3: N Sleep Digital Wellbeing
    // -------------------------------------------------------------------------

    @Test
    fun nSleep_usageSnapshotWithoutPermission_neverFabricatesData() {
        val engine = NSleepEngine(context)
        engine.resetAllData()
        val snap = engine.queryUsageSnapshot()
        if (!snap.hasUsageAccess) {
            assertEquals(0L, snap.totalTodayMs)
            assertEquals(0, snap.todayUnlocks)
            assertTrue(snap.apps.isEmpty())
            assertTrue(snap.weeklyPoints.isEmpty())
        }
    }

    @Test
    fun nSleep_crudPersistence_goals_achievements_andExports() {
        val engine = NSleepEngine(context)
        engine.resetAllData()

        // Timers CRUD
        var store = engine.upsertTimer("com.example.video", "Video App", 45, 80)
        assertEquals(1, store.timers.size)
        val tid = store.timers.first().id
        store = engine.toggleTimerPaused(tid)
        assertTrue(store.timers.first().isPaused)

        // Focus sessions & schedules
        store = engine.recordFocusSession("Study", 25, completed = true)
        assertEquals(1, store.focusSessions.size)
        store = engine.upsertFocusSchedule(
            FocusSchedule("sched1", "Morning", 8, 0, 11, 0, setOf(1, 2, 3, 4, 5), true)
        )
        assertEquals(1, store.focusSchedules.size)

        // Bedtime & goals
        store = engine.updateBedtime(BedtimeSchedule(enabled = true, bedtimeHour = 23, bedtimeMinute = 0, wakeHour = 7, wakeMinute = 0, windDownMinutes = 30, reminderEnabled = false))
        assertTrue(store.bedtime.enabled)
        store = engine.updateGoals(SleepGoalConfig(dailyScreenLimitMinutes = 120, targetFocusSessionsPerWeek = 1, maxUnlocksPerDay = 40))
        assertEquals(120, store.goals.dailyScreenLimitMinutes)

        // Achievements reflect real recorded state
        val snap = engine.queryUsageSnapshot()
        val achievements = engine.computeAchievements(store, snap)
        assertTrue(achievements.first { it.id == "first_focus" }.unlocked)
        assertTrue(achievements.first { it.id == "weekly_focus" }.unlocked)
        assertTrue(achievements.first { it.id == "bedtime_ready" }.unlocked)
        assertTrue(achievements.first { it.id == "timer_guard" }.unlocked)

        // Real CSV & JSON exports
        val csv = engine.exportReportCsv(snap, store).getOrThrow()
        val json = engine.exportReportJson(snap, store).getOrThrow()
        assertTrue(csv.exists() && csv.readText().contains("Video App"))
        assertTrue(json.exists() && json.readText().contains("\"timersCount\": 1"))

        // Clean removal
        store = engine.removeFocusSchedule("sched1")
        assertTrue(store.focusSchedules.isEmpty())
        store = engine.removeTimer(tid)
        assertTrue(store.timers.isEmpty())
        engine.resetAllData()
    }

    // -------------------------------------------------------------------------
    // Part 4: Premium About & Owner Dialog Metadata
    // -------------------------------------------------------------------------

    @Test
    fun aboutMetadata_readsRealVersion_andHonestNonVipStatus() {
        val info = NManagerAboutMetadata.readInstalledVersion(context)
        assertEquals(context.packageName, info.packageName)
        assertTrue(info.versionName.isNotBlank())
        assertEquals(LocalMembershipStatus.FREE_USER, NManagerAboutMetadata.resolveMembershipStatus())
        assertEquals("Free User", NManagerAboutMetadata.resolveMembershipStatus().label)
        assertFalse(NManagerAboutMetadata.resolveMembershipStatus().label.contains("VIP", ignoreCase = true))
        assertTrue(NManagerAboutMetadata.CONFIGURED_SUPPORT_EMAIL.isEmpty())
        assertTrue(NManagerAboutMetadata.CONFIGURED_WEBSITE_URL.isEmpty())
    }
}
