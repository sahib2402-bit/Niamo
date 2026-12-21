package com.niamo.nmanager.converter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigInteger
import java.util.Locale
import java.util.UUID

enum class NumberBase(
    val radix: Int,
    val displayName: String,
    val shortName: String,
    val prefix: String,
    val placeholder: String
) {
    DECIMAL(10, "Decimal (Base 10)", "DEC", "", "e.g. 5000 or -42"),
    HEX(16, "Hexadecimal (Base 16)", "HEX", "0x", "e.g. 1388 or 0x1388"),
    BINARY(2, "Binary (Base 2)", "BIN", "0b", "e.g. 1001110001000 or 0b1010"),
    OCTAL(8, "Octal (Base 8)", "OCT", "0o", "e.g. 11610 or 0o755")
}

enum class BitWidthOption(val bits: Int?, val label: String) {
    AUTO(null, "Auto"),
    BIT_8(8, "8-bit"),
    BIT_16(16, "16-bit"),
    BIT_32(32, "32-bit"),
    BIT_64(64, "64-bit")
}

data class ConversionOutput(
    val value: BigInteger,
    val sourceBase: NumberBase,
    val targetBase: NumberBase,
    val targetResult: String,
    val decimal: String,
    val hex: String,
    val binary: String,
    val octal: String,
    val twosComplementHex: String,
    val twosComplementBinary: String,
    val selectedBitWidth: Int,
    val isBitWidthAuto: Boolean,
    val twosComplementError: String? = null,
    val minimumSignedBits: Int,
    val minimumUnsignedBits: Int,
    val smaliConstHint: String
) {
    fun formatCopyAll(): String = buildString {
        appendLine("Decimal: $decimal")
        appendLine("Hexadecimal: $hex")
        if (twosComplementError == null) {
            appendLine("Signed 2's Complement: $twosComplementHex ($selectedBitWidth-bit)")
        } else {
            appendLine("Signed 2's Complement: Error ($twosComplementError)")
        }
        appendLine("Binary: $binary")
        appendLine("Octal: $octal")
    }.trim()
}

data class ConversionHistoryEntry(
    val id: String,
    val input: String,
    val fromBase: NumberBase,
    val toBase: NumberBase,
    val result: String,
    val bitWidth: Int,
    val isFavorite: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

sealed interface ConversionParseResult {
    data class Success(val output: ConversionOutput) : ConversionParseResult
    data class Error(val message: String) : ConversionParseResult
    data object Empty : ConversionParseResult
}

/**
 * Real arbitrary-precision mathematical number-system converter using [BigInteger].
 * Supports Decimal, Hexadecimal, Binary, Octal, signed 2's complement (8/16/32/64/Auto),
 * prefixes (0x, 0b, 0o), negative values, leading zeros for fixed widths, and bit-width calculation.
 */
object NConverterEngine {

    private const val STORE_FILE = "n_converter_store.json"
    private const val MAX_HISTORY = 80

    fun convert(
        rawInput: String,
        fromBase: NumberBase,
        toBase: NumberBase,
        widthOption: BitWidthOption = BitWidthOption.AUTO,
        preserveLeadingZeros: Boolean = false
    ): ConversionParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ConversionParseResult.Empty

        val parsed = parseSignedBigInteger(trimmed, fromBase)
            ?: return ConversionParseResult.Error(invalidInputMessage(trimmed, fromBase))

        val minSigned = minimumSignedBitWidth(parsed)
        val minUnsigned = minimumUnsignedBitWidth(parsed)
        val autoWidth = chooseStandardWidth(minSigned)
        val effectiveWidth = widthOption.bits ?: autoWidth

        val twosError = if (widthOption.bits != null && !fitsInSignedWidth(parsed, widthOption.bits)) {
            val (minV, maxV) = signedRange(widthOption.bits)
            "${widthOption.bits}-bit signed cannot represent $parsed (range: $minV to $maxV)"
        } else null

        val twosHex: String
        val twosBin: String
        if (twosError == null) {
            val masked = toTwosComplementUnsigned(parsed, effectiveWidth)
            val hexDigits = effectiveWidth / 4
            val rawHex = masked.toString(16).uppercase(Locale.ROOT)
            twosHex = if (widthOption.bits != null || preserveLeadingZeros) {
                rawHex.padStart(hexDigits, '0')
            } else {
                rawHex
            }
            val rawBin = masked.toString(2)
            twosBin = if (widthOption.bits != null || preserveLeadingZeros) {
                rawBin.padStart(effectiveWidth, '0')
            } else {
                rawBin
            }
        } else {
            twosHex = "—"
            twosBin = "—"
        }

        val decimalStr = parsed.toString(10)
        val hexStr = formatMagnitudeWithSign(parsed, 16, uppercase = true).let {
            if (preserveLeadingZeros && widthOption.bits != null && parsed >= BigInteger.ZERO && twosError == null) {
                it.padStart(widthOption.bits / 4, '0')
            } else it
        }
        val binStr = formatMagnitudeWithSign(parsed, 2, uppercase = false).let {
            if (preserveLeadingZeros && widthOption.bits != null && parsed >= BigInteger.ZERO && twosError == null) {
                it.padStart(widthOption.bits, '0')
            } else it
        }
        val octStr = formatMagnitudeWithSign(parsed, 8, uppercase = false).let {
            if (preserveLeadingZeros && widthOption.bits != null && parsed >= BigInteger.ZERO && twosError == null) {
                it.padStart((widthOption.bits + 2) / 3, '0')
            } else it
        }

        val targetResult = when (toBase) {
            NumberBase.DECIMAL -> decimalStr
            NumberBase.HEX -> hexStr
            NumberBase.BINARY -> binStr
            NumberBase.OCTAL -> octStr
        }

        val smaliHint = buildSmaliConstantHint(parsed)

        return ConversionParseResult.Success(
            ConversionOutput(
                value = parsed,
                sourceBase = fromBase,
                targetBase = toBase,
                targetResult = targetResult,
                decimal = decimalStr,
                hex = hexStr,
                binary = binStr,
                octal = octStr,
                twosComplementHex = twosHex,
                twosComplementBinary = twosBin,
                selectedBitWidth = effectiveWidth,
                isBitWidthAuto = widthOption.bits == null,
                twosComplementError = twosError,
                minimumSignedBits = minSigned,
                minimumUnsignedBits = minUnsigned,
                smaliConstHint = smaliHint
            )
        )
    }

    fun parseSignedBigInteger(rawInput: String, base: NumberBase): BigInteger? {
        var s = rawInput.trim().replace("_", "").replace(" ", "")
        if (s.isEmpty()) return null

        var negative = false
        when {
            s.startsWith("-") -> {
                negative = true
                s = s.substring(1)
            }
            s.startsWith("+") -> s = s.substring(1)
        }
        if (s.isEmpty()) return null

        val lower = s.lowercase(Locale.ROOT)
        s = when (base) {
            NumberBase.HEX -> when {
                lower.startsWith("0x") -> s.substring(2)
                else -> s
            }
            NumberBase.BINARY -> when {
                lower.startsWith("0b") -> s.substring(2)
                else -> s
            }
            NumberBase.OCTAL -> when {
                lower.startsWith("0o") -> s.substring(2)
                else -> s
            }
            NumberBase.DECIMAL -> s
        }
        if (s.isEmpty()) return null

        val valid = when (base) {
            NumberBase.DECIMAL -> s.all { it in '0'..'9' }
            NumberBase.HEX -> s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            NumberBase.BINARY -> s.all { it == '0' || it == '1' }
            NumberBase.OCTAL -> s.all { it in '0'..'7' }
        }
        if (!valid) return null

        return runCatching {
            val mag = BigInteger(s, base.radix)
            if (negative) mag.negate() else mag
        }.getOrNull()
    }

    private fun invalidInputMessage(raw: String, base: NumberBase): String = when (base) {
        NumberBase.DECIMAL -> "Invalid decimal number '$raw'. Use digits 0–9 (optional +/-)."
        NumberBase.HEX -> "Invalid hexadecimal number '$raw'. Use 0–9, A–F (optional 0x prefix)."
        NumberBase.BINARY -> "Invalid binary number '$raw'. Use only 0 and 1 (optional 0b prefix)."
        NumberBase.OCTAL -> "Invalid octal number '$raw'. Use digits 0–7 (optional 0o prefix)."
    }

    private fun formatMagnitudeWithSign(value: BigInteger, radix: Int, uppercase: Boolean): String {
        val raw = if (value < BigInteger.ZERO) "-${value.negate().toString(radix)}" else value.toString(radix)
        return if (uppercase) raw.uppercase(Locale.ROOT) else raw
    }

    fun minimumSignedBitWidth(value: BigInteger): Int {
        // BigInteger.bitLength() returns minimum bits excluding sign bit for two's complement!
        return (value.bitLength() + 1).coerceAtLeast(1)
    }

    fun minimumUnsignedBitWidth(value: BigInteger): Int {
        return if (value < BigInteger.ZERO) 0 else value.bitLength().coerceAtLeast(1)
    }

    fun chooseStandardWidth(minSignedBits: Int): Int = when {
        minSignedBits <= 8 -> 8
        minSignedBits <= 16 -> 16
        minSignedBits <= 32 -> 32
        minSignedBits <= 64 -> 64
        else -> ((minSignedBits + 7) / 8) * 8
    }

    fun signedRange(bits: Int): Pair<BigInteger, BigInteger> {
        val min = BigInteger.ONE.shiftLeft(bits - 1).negate()
        val max = BigInteger.ONE.shiftLeft(bits - 1).subtract(BigInteger.ONE)
        return min to max
    }

    fun fitsInSignedWidth(value: BigInteger, bits: Int): Boolean {
        val (min, max) = signedRange(bits)
        return value >= min && value <= max
    }

    fun toTwosComplementUnsigned(value: BigInteger, bits: Int): BigInteger {
        val mask = BigInteger.ONE.shiftLeft(bits).subtract(BigInteger.ONE)
        return value.and(mask)
    }

    private fun buildSmaliConstantHint(value: BigInteger): String {
        val hex = formatMagnitudeWithSign(value, 16, uppercase = false)
        return when {
            fitsInSignedWidth(value, 4) -> "const/4 v0, ${if (value < BigInteger.ZERO) "-0x${value.negate().toString(16)}" else "0x${value.toString(16)}"}"
            fitsInSignedWidth(value, 16) -> "const/16 v0, ${if (value < BigInteger.ZERO) "-0x${value.negate().toString(16)}" else "0x${value.toString(16)}"}"
            fitsInSignedWidth(value, 32) -> "const v0, ${if (value < BigInteger.ZERO) "-0x${value.negate().toString(16)}" else "0x${value.toString(16)}"}"
            fitsInSignedWidth(value, 64) -> "const-wide v0, ${if (value < BigInteger.ZERO) "-0x${value.negate().toString(16)}L" else "0x${value.toString(16)}L"}"
            else -> "Exceeds 64-bit Dalvik const-wide ($hex)"
        }
    }

    // --- Local JSON Persistence (offline, zero cloud) ---
    private fun storeFile(context: Context): File = File(context.filesDir, STORE_FILE)

    fun loadHistory(context: Context): List<ConversionHistoryEntry> {
        val file = storeFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val from = runCatching { NumberBase.valueOf(o.optString("fromBase")) }.getOrDefault(NumberBase.DECIMAL)
                    val to = runCatching { NumberBase.valueOf(o.optString("toBase")) }.getOrDefault(NumberBase.HEX)
                    add(
                        ConversionHistoryEntry(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            input = o.optString("input"),
                            fromBase = from,
                            toBase = to,
                            result = o.optString("result"),
                            bitWidth = o.optInt("bitWidth", 16),
                            isFavorite = o.optBoolean("isFavorite", false),
                            timestampMs = o.optLong("timestampMs", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.timestampMs }
        }.getOrDefault(emptyList())
    }

    fun saveHistory(context: Context, entries: List<ConversionHistoryEntry>) {
        runCatching {
            val arr = JSONArray()
            for (e in entries.take(MAX_HISTORY)) {
                arr.put(
                    JSONObject().apply {
                        put("id", e.id)
                        put("input", e.input)
                        put("fromBase", e.fromBase.name)
                        put("toBase", e.toBase.name)
                        put("result", e.result)
                        put("bitWidth", e.bitWidth)
                        put("isFavorite", e.isFavorite)
                        put("timestampMs", e.timestampMs)
                    }
                )
            }
            storeFile(context).writeText(arr.toString(2))
        }
    }

    fun recordConversion(context: Context, output: ConversionOutput, input: String): List<ConversionHistoryEntry> {
        val current = loadHistory(context).toMutableList()
        current.removeAll { it.input == input.trim() && it.fromBase == output.sourceBase && it.toBase == output.targetBase && !it.isFavorite }
        current.add(
            0,
            ConversionHistoryEntry(
                id = UUID.randomUUID().toString().take(8),
                input = input.trim(),
                fromBase = output.sourceBase,
                toBase = output.targetBase,
                result = output.targetResult,
                bitWidth = output.selectedBitWidth
            )
        )
        val trimmed = current.take(MAX_HISTORY)
        saveHistory(context, trimmed)
        return trimmed
    }

    fun toggleFavorite(context: Context, id: String): List<ConversionHistoryEntry> {
        val updated = loadHistory(context).map {
            if (it.id == id) it.copy(isFavorite = !it.isFavorite) else it
        }
        saveHistory(context, updated)
        return updated
    }

    fun clearHistory(context: Context, keepFavorites: Boolean = true): List<ConversionHistoryEntry> {
        val kept = if (keepFavorites) loadHistory(context).filter { it.isFavorite } else emptyList()
        saveHistory(context, kept)
        return kept
    }
}
