package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.archive.ArchiveEngine
import com.niamo.nmanager.archive.ArchiveFormat
import com.niamo.nmanager.database.SqliteEditorEngine
import com.niamo.nmanager.editor.HexEditorEngine
import com.niamo.nmanager.editor.TextEditorEngine
import com.niamo.nmanager.filesystem.HashAndCryptoUtils
import com.niamo.nmanager.ui.NManagerRoot
import com.niamo.nmanager.utilities.ComparisonEngine
import com.niamo.nmanager.utilities.DiffLineType
import com.niamo.nmanager.utilities.RegexToolkitEngine
import com.niamo.nmanager.utilities.TerminalEngine
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NManagerCoreTests {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun appBrandingAndRootRender() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("N Manager", context.getString(R.string.app_name))

        composeRule.setContent { NManagerRoot() }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("N Manager").onFirst().assertExists()
    }

    @Test
    fun checksumsEncodingAndSignaturesWork() = runBlocking {
        val tmp = File.createTempFile("nmanager_hash", ".txt")
        tmp.deleteOnExit()
        tmp.writeText("N Manager Checksum Payload")

        val sums = HashAndCryptoUtils.computeChecksums(tmp)
        assertEquals(32, sums.md5.length)
        assertEquals(40, sums.sha1.length)
        assertEquals(64, sums.sha256.length)
        assertEquals(128, sums.sha512.length)

        val utf16Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 'A'.code.toByte(), 0x00)
        assertEquals("UTF-16LE", HashAndCryptoUtils.detectEncoding(utf16Le).charsetName)

        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        assertTrue(HashAndCryptoUtils.inspectSignature(zipHeader).detectedFormat.contains("ZIP"))

        val b64 = HashAndCryptoUtils.encodeBase64("Niamo")
        assertEquals("Niamo", HashAndCryptoUtils.decodeBase64(b64).getOrThrow())
    }

    @Test
    fun archiveCreateInspectAndExtractZipAndTarGz() = runBlocking {
        val workDir = kotlin.io.path.createTempDirectory("nmanager_arch").toFile()
        try {
            val src = File(workDir, "hello.txt").apply { writeText("Hello from N Manager Archive!") }
            val zipOut = File(workDir, "test_aes.zip")
            ArchiveEngine.createArchive(listOf(src), zipOut, ArchiveFormat.ZIP, 5, "secret123").toList()
            assertTrue(zipOut.exists() && zipOut.length() > 0)

            val (info, entries) = ArchiveEngine.inspectArchive(zipOut, "secret123").getOrThrow()
            assertEquals(1, info.entryCount)
            assertEquals("hello.txt", entries.first().name)

            val extractDir = File(workDir, "extracted")
            ArchiveEngine.extractArchive(zipOut, extractDir, null, "secret123").toList()
            val extractedFile = File(extractDir, "hello.txt")
            assertTrue(extractedFile.exists())
            assertEquals("Hello from N Manager Archive!", extractedFile.readText())

            val tgzOut = File(workDir, "test.tar.gz")
            ArchiveEngine.createArchive(listOf(src), tgzOut, ArchiveFormat.TAR_GZ, 5, null).toList()
            val (_, tgzEntries) = ArchiveEngine.inspectArchive(tgzOut).getOrThrow()
            assertEquals("hello.txt", tgzEntries.first().name)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun textAndHexEditorAtomicOperationsWork() = runBlocking {
        val tmp = File.createTempFile("nmanager_edit", ".kt")
        tmp.deleteOnExit()
        tmp.writeText("val x = 1\nval y = 2")

        val tab = TextEditorEngine.loadFile(tmp).getOrThrow()
        val edited = TextEditorEngine.applyTextChange(tab, "val x = 10\nval y = 20")
        assertTrue(edited.isDirty)
        val undone = TextEditorEngine.undo(edited)
        assertEquals("val x = 1\nval y = 2", undone.text)

        TextEditorEngine.saveFileAtomically(tmp, edited.text, "UTF-8").getOrThrow()
        assertEquals("val x = 10\nval y = 20", tmp.readText())

        // Hex page, search, and atomic patch
        val bin = File.createTempFile("nmanager_hex", ".bin")
        bin.deleteOnExit()
        bin.writeBytes(byteArrayOf(0x10, 0x20, 0x30, 0x40))
        val page = HexEditorEngine.readPage(bin, 0L).getOrThrow()
        assertArrayEquals(byteArrayOf(0x10, 0x20, 0x30, 0x40), page.bytes)
        val hit = HexEditorEngine.searchBytes(bin, byteArrayOf(0x30, 0x40)).getOrThrow()
        assertEquals(2L, hit)
        HexEditorEngine.applyEditsAtomically(bin, mapOf(1L to 0x7F.toByte())).getOrThrow()
        assertEquals(0x7F.toByte(), bin.readBytes()[1])
    }

    @Test
    fun sqliteInspectQueryInsertAndCsvExportWork() = runBlocking {
        val dbFile = File.createTempFile("nmanager_test", ".db")
        dbFile.deleteOnExit()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL)")
            db.execSQL("INSERT INTO notes (title) VALUES ('First Note')")
        }

        val summary = SqliteEditorEngine.inspectDatabase(dbFile, readOnly = false).getOrThrow()
        assertEquals(1, summary.tables.size)
        assertEquals("notes", summary.tables.first().name)

        val rowId = SqliteEditorEngine.insertRow(dbFile, "notes", mapOf("title" to "Second Note")).getOrThrow()
        assertTrue(rowId > 0)

        val rows = SqliteEditorEngine.queryTableRows(dbFile, "notes").getOrThrow()
        assertEquals(2, rows.rows.size)
        val csv = SqliteEditorEngine.exportToCsv(rows)
        assertTrue(csv.contains("Second Note"))
    }

    @Test
    fun compareRegexAndTerminalWork() = runBlocking {
        val diff = ComparisonEngine.diffLines("a\nb\nc", "a\nx\nc")
        assertTrue(diff.any { it.type == DiffLineType.REMOVED && it.text == "b" })
        assertTrue(diff.any { it.type == DiffLineType.ADDED && it.text == "x" })

        val rx = RegexToolkitEngine.evaluate("(\\w+)=(\\d+)", "port=8080", "$1:$2", false, false, false)
        assertTrue(rx.isValid)
        assertEquals(1, rx.matches.size)
        assertEquals("port:8080", rx.replacedText)

        val dir = kotlin.io.path.createTempDirectory("nmanager_term").toFile()
        try {
            val (nextDir, lines) = TerminalEngine.executeCommand("pwd", dir)
            assertEquals(dir.absolutePath, nextDir.absolutePath)
            assertNotNull(lines.firstOrNull())
        } finally {
            dir.deleteRecursively()
        }
    }
}
