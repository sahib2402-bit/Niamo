package com.niamo.nmanager.utilities

import com.niamo.nmanager.apk.ApkInspectionReport
import com.niamo.nmanager.dex.DexSummary
import com.niamo.nmanager.filesystem.FileEntry
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.HashAndCryptoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.math.min

enum class DiffLineType { SAME, ADDED, REMOVED }

data class DiffLine(
    val leftLineNum: Int?,
    val rightLineNum: Int?,
    val type: DiffLineType,
    val text: String
)

data class BinaryDiffByteRow(
    val offset: Long,
    val leftByte: Byte?,
    val rightByte: Byte?,
    val differs: Boolean
)

data class BinaryCompareSummary(
    val leftSize: Long,
    val rightSize: Long,
    val totalDifferingBytes: Long,
    val firstDiffOffset: Long?,
    val sampleRows: List<BinaryDiffByteRow>
)

object ComparisonEngine {

    fun diffLines(leftText: String, rightText: String): List<DiffLine> {
        val a = leftText.lines()
        val b = rightText.lines()
        val n = a.size
        val m = b.size

        // Guard memory on huge inputs by falling back to line-indexed diff over 2500 lines
        if (n * m > 2_500_000) {
            val max = maxOf(n, m)
            val out = mutableListOf<DiffLine>()
            for (i in 0 until max) {
                val la = a.getOrNull(i)
                val rb = b.getOrNull(i)
                when {
                    la == rb && la != null -> out += DiffLine(i + 1, i + 1, DiffLineType.SAME, la)
                    else -> {
                        if (la != null) out += DiffLine(i + 1, null, DiffLineType.REMOVED, la)
                        if (rb != null) out += DiffLine(null, i + 1, DiffLineType.ADDED, rb)
                    }
                }
            }
            return out
        }

        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }

        val out = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> {
                    out += DiffLine(i + 1, j + 1, DiffLineType.SAME, a[i])
                    i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    out += DiffLine(i + 1, null, DiffLineType.REMOVED, a[i])
                    i++
                }
                else -> {
                    out += DiffLine(null, j + 1, DiffLineType.ADDED, b[j])
                    j++
                }
            }
        }
        while (i < n) {
            out += DiffLine(i + 1, null, DiffLineType.REMOVED, a[i])
            i++
        }
        while (j < m) {
            out += DiffLine(null, j + 1, DiffLineType.ADDED, b[j])
            j++
        }
        return out
    }

    suspend fun compareBinaryFiles(left: File, right: File, maxSampleRows: Int = 512): Result<BinaryCompareSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val leftSize = left.length()
                val rightSize = right.length()
                val maxLen = maxOf(leftSize, rightSize)
                var diffCount = 0L
                var firstDiff: Long? = null
                val samples = mutableListOf<BinaryDiffByteRow>()

                FileInputStream(left).buffered().use { lIn ->
                    FileInputStream(right).buffered().use { rIn ->
                        val lBuf = ByteArray(32 * 1024)
                        val rBuf = ByteArray(32 * 1024)
                        var offset = 0L
                        while (offset < maxLen) {
                            val lr = lIn.read(lBuf)
                            val rr = rIn.read(rBuf)
                            val chunkLen = maxOf(lr.coerceAtLeast(0), rr.coerceAtLeast(0))
                            if (chunkLen == 0) break
                            for (k in 0 until chunkLen) {
                                val lb = if (k < lr) lBuf[k] else null
                                val rb = if (k < rr) rBuf[k] else null
                                val differs = lb != rb
                                if (differs) {
                                    diffCount++
                                    if (firstDiff == null) firstDiff = offset + k
                                }
                                if (samples.size < maxSampleRows && (differs || offset + k < 128)) {
                                    samples += BinaryDiffByteRow(offset + k, lb, rb, differs)
                                }
                            }
                            offset += chunkLen
                        }
                    }
                }
                BinaryCompareSummary(leftSize, rightSize, diffCount, firstDiff, samples)
            }
        }

    suspend fun compareMetadata(left: FileEntry, right: FileEntry): List<Triple<String, String, String>> {
        val lFile = File(left.path)
        val rFile = File(right.path)
        val lHash = if (!left.isDirectory && lFile.exists()) HashAndCryptoUtils.computeChecksums(lFile).sha256 else "—"
        val rHash = if (!right.isDirectory && rFile.exists()) HashAndCryptoUtils.computeChecksums(rFile).sha256 else "—"
        return listOf(
            Triple("Name", left.name, right.name),
            Triple("Size", FileManagerRepository.formatSize(left.sizeBytes), FileManagerRepository.formatSize(right.sizeBytes)),
            Triple("Modified", FileManagerRepository.formatDate(left.lastModifiedMillis), FileManagerRepository.formatDate(right.lastModifiedMillis)),
            Triple("MIME Type", left.mimeType, right.mimeType),
            Triple("SHA-256", lHash.take(24) + "…", rHash.take(24) + "…")
        )
    }

    fun compareApkReports(left: ApkInspectionReport, right: ApkInspectionReport): List<Triple<String, String, String>> {
        return listOf(
            Triple("Package", left.manifest.packageName, right.manifest.packageName),
            Triple("Version Name", left.manifest.versionName, right.manifest.versionName),
            Triple("Version Code", left.manifest.versionCode?.toString() ?: "—", right.manifest.versionCode?.toString() ?: "—"),
            Triple("Min / Target SDK", "${left.manifest.minSdk ?: "?"} / ${left.manifest.targetSdk ?: "?"}", "${right.manifest.minSdk ?: "?"} / ${right.manifest.targetSdk ?: "?"}"),
            Triple("APK Size", FileManagerRepository.formatSize(left.fileSizeBytes), FileManagerRepository.formatSize(right.fileSizeBytes)),
            Triple("Permissions", left.manifest.permissions.size.toString(), right.manifest.permissions.size.toString()),
            Triple("DEX Files", left.dexFiles.size.toString(), right.dexFiles.size.toString()),
            Triple("Native ABIs", left.nativeAbis.joinToString(), right.nativeAbis.joinToString()),
            Triple("Signature Verified", left.signature.isVerified.toString(), right.signature.isVerified.toString()),
            Triple("Resource Entries", (left.arscTable?.entries?.size ?: 0).toString(), (right.arscTable?.entries?.size ?: 0).toString())
        )
    }

    fun compareDexSummaries(left: List<DexSummary>, right: List<DexSummary>): List<Triple<String, String, String>> {
        val count = min(left.size, right.size)
        val rows = mutableListOf<Triple<String, String, String>>()
        rows += Triple("Total DEX Files", left.size.toString(), right.size.toString())
        rows += Triple("Total Classes", left.sumOf { it.classCount }.toString(), right.sumOf { it.classCount }.toString())
        rows += Triple("Total Methods", left.sumOf { it.methodCount }.toString(), right.sumOf { it.methodCount }.toString())
        rows += Triple("Total Fields", left.sumOf { it.fieldCount }.toString(), right.sumOf { it.fieldCount }.toString())
        rows += Triple("Total Strings", left.sumOf { it.stringCount }.toString(), right.sumOf { it.stringCount }.toString())
        for (i in 0 until count) {
            rows += Triple(
                "${left[i].dexName} Classes/Methods",
                "${left[i].classCount} / ${left[i].methodCount}",
                "${right[i].classCount} / ${right[i].methodCount}"
            )
        }
        return rows
    }
}
