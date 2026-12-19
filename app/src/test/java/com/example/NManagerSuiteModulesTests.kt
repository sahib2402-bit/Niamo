package com.example

import com.niamo.nmanager.cleaner.CleanerFileCategory
import com.niamo.nmanager.cleaner.CleanupHistoryEntry
import com.niamo.nmanager.cleaner.NCleanerEngine
import com.niamo.nmanager.games.NGameId
import com.niamo.nmanager.games.NGamesCodec
import com.niamo.nmanager.music.NMusicCodec
import com.niamo.nmanager.music.NMusicTrack
import com.niamo.nmanager.security.NThreatScannerEngine
import com.niamo.nmanager.security.ProtectionTechModule
import com.niamo.nmanager.security.ScanHistoryRecord
import com.niamo.nmanager.security.ThreatRiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NManagerSuiteModulesTests {

    @Test
    fun cleanerClassifiesExtensionsCorrectly() {
        assertEquals(CleanerFileCategory.IMAGES, NCleanerEngine.classifyExtension("photo.JPG"))
        assertEquals(CleanerFileCategory.VIDEOS, NCleanerEngine.classifyExtension("clip.mp4"))
        assertEquals(CleanerFileCategory.AUDIO, NCleanerEngine.classifyExtension("song.flac"))
        assertEquals(CleanerFileCategory.APKS, NCleanerEngine.classifyExtension("app.apk"))
        assertEquals(CleanerFileCategory.ARCHIVES, NCleanerEngine.classifyExtension("backup.zip"))
        assertEquals(CleanerFileCategory.DOCUMENTS, NCleanerEngine.classifyExtension("notes.pdf"))
        assertEquals(CleanerFileCategory.OTHER, NCleanerEngine.classifyExtension("data.bin"))
    }

    @Test
    fun cleanerHammingDistanceAndTempFileDetectionWork() {
        assertEquals(0, NCleanerEngine.hammingDistance(0L, 0L))
        assertEquals(2, NCleanerEngine.hammingDistance(0b1010L, 0b1001L))
        assertTrue(NCleanerEngine.isTempFile(File("/tmp/cache.tmp")))
        assertTrue(NCleanerEngine.isTempFile(File("/tmp/test.bak")))
        assertFalse(NCleanerEngine.isTempFile(File("/tmp/report.pdf")))
    }

    @Test
    fun cleanerHistoryRoundTripsCleanly() {
        val original = listOf(
            CleanupHistoryEntry(
                timestampMs = 1_700_000_000_000L,
                actionTitle = "Smart Cleanup",
                deletedCount = 12,
                failedCount = 1,
                freedBytes = 4_096_000L,
                backedUp = true
            )
        )
        val encoded = NCleanerEngine.encodeHistory(original)
        val decoded = NCleanerEngine.decodeHistory(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun scannerRiskLevelsAndHashDbAreConsistent() {
        assertEquals(ThreatRiskLevel.CLEAN, NThreatScannerEngine.riskLevelForScore(0))
        assertEquals(ThreatRiskLevel.LOW, NThreatScannerEngine.riskLevelForScore(20))
        assertEquals(ThreatRiskLevel.MEDIUM, NThreatScannerEngine.riskLevelForScore(45))
        assertEquals(ThreatRiskLevel.HIGH, NThreatScannerEngine.riskLevelForScore(70))
        assertEquals(ThreatRiskLevel.CRITICAL, NThreatScannerEngine.riskLevelForScore(95))
        // Harmless standard EICAR test string SHA-256 must be present
        val eicarSha256 = "275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f"
        assertTrue(NThreatScannerEngine.BUILT_IN_MALWARE_HASHES.containsKey(eicarSha256))
    }

    @Test
    fun scannerHistoryAndStringListRoundTrip() {
        val records = listOf(
            ScanHistoryRecord(
                timestampMs = 1_700_000_123_000L,
                modeLabel = "Quick Scan",
                filesScanned = 48,
                appsScanned = 12,
                suspiciousCount = 2,
                maxRiskScore = 65
            )
        )
        val decodedRecords = NThreatScannerEngine.decodeHistory(NThreatScannerEngine.encodeHistory(records))
        assertEquals(records, decodedRecords)

        val hashes = listOf("abc123", "def456")
        assertEquals(hashes, NThreatScannerEngine.decodeStringList(NThreatScannerEngine.encodeStringList(hashes)))
    }

    @Test
    fun musicPlaylistCodecRoundTripsSafely() {
        val tracks = listOf(
            NMusicTrack(id = "t1", uriString = "content://media/1", title = "Violet Sky", durationMs = 185_000L),
            NMusicTrack(id = "t2", uriString = "content://media/2", title = "Night Drive", durationMs = 210_000L)
        )
        val encoded = NMusicCodec.encodePlaylist(tracks)
        assertEquals(tracks, NMusicCodec.decodePlaylist(encoded))
        assertTrue(NMusicCodec.decodePlaylist("invalid-json").isEmpty())
    }

    @Test
    fun gamesCatalogHasAllTenOfflineGamesAndCodecWorks() {
        assertEquals(10, NGameId.entries.size)
        val scores = mapOf("snake" to 120, "game2048" to 2048, "puzzle15" to 42)
        assertEquals(scores, NGamesCodec.decodeScores(NGamesCodec.encodeScores(scores)))
        assertEquals("02:05", NGamesCodec.formatDuration(125L))
        assertEquals("1:01:01", NGamesCodec.formatDuration(3661L))
    }

    @Test
    fun protectionModulesReflectHonestCapabilities() {
        val ids = ProtectionTechModule.entries.map { it.name }.toSet()
        assertEquals(setOf("VMP", "DEX2C", "DEX2CPP", "DEX2SHELL", "DEX2PY", "R8"), ids)
        assertTrue(ProtectionTechModule.R8.supportedLocally)
        assertFalse(ProtectionTechModule.VMP.supportedLocally)
        assertFalse(ProtectionTechModule.DEX2C.supportedLocally)
        assertFalse(ProtectionTechModule.DEX2CPP.supportedLocally)
        assertFalse(ProtectionTechModule.DEX2SHELL.supportedLocally)
        assertFalse(ProtectionTechModule.DEX2PY.supportedLocally)
    }
}
