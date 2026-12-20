package com.niamo.nmanager.apk

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object SelfSignedCertGenerator {

    fun generate(distinguishedName: String, keyPair: KeyPair): X509Certificate {
        val now = Date(System.currentTimeMillis() - 5L * 60L * 1000L) // small clock-skew buffer
        val expiry = Date(now.time + 25L * 365L * 24L * 60L * 60L * 1000L) // 25 years
        val serial = BigInteger(64, SecureRandom()).abs().max(BigInteger.ONE)

        val tbsCert = buildTbsCertificate(distinguishedName, serial, now, expiry, keyPair.public.encoded)
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(keyPair.private)
        sig.update(tbsCert)
        val sigBytes = sig.sign()

        val certBytes = derSequence(
            tbsCert,
            sha256WithRsaAlgId(),
            derBitString(sigBytes)
        )
        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(certBytes)) as X509Certificate
    }

    private fun buildTbsCertificate(
        dn: String,
        serial: BigInteger,
        notBefore: Date,
        notAfter: Date,
        spkiEncoded: ByteArray
    ): ByteArray {
        val version = derTagged(0, derInteger(BigInteger.valueOf(2))) // v3
        val serialDer = derInteger(serial)
        val sigAlg = sha256WithRsaAlgId()
        val nameDer = buildName(dn)
        val validity = derSequence(derAsn1Time(notBefore), derAsn1Time(notAfter))
        return derSequence(
            version,
            serialDer,
            sigAlg,
            nameDer,
            validity,
            nameDer,
            spkiEncoded
        )
    }

    private fun buildName(dn: String): ByteArray {
        val parts = dn.split(",").map { it.trim() }.filter { it.contains("=") }
        val rdns = parts.map { part ->
            val (k, v) = part.split("=", limit = 2).map { it.trim() }
            val oid = when (k.uppercase(Locale.US)) {
                "CN" -> byteArrayOf(0x55, 0x04, 0x03)
                "O" -> byteArrayOf(0x55, 0x04, 0x0A)
                "OU" -> byteArrayOf(0x55, 0x04, 0x0B)
                else -> byteArrayOf(0x55, 0x04, 0x03)
            }
            derSet(derSequence(derOid(oid), derUtf8String(v)))
        }
        return derSequence(*rdns.toTypedArray())
    }

    private fun sha256WithRsaAlgId(): ByteArray {
        // OID 1.2.840.113549.1.1.11 + NULL
        val oid = byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)
        return derSequence(derOid(oid), byteArrayOf(0x05, 0x00))
    }

    /**
     * RFC 5280 requires UTCTime (0x17) through 2049 and GeneralizedTime (0x18) for 2050+.
     * Encoding 2051 as UTCTime ("51...") causes X.509 parsers to read it as 1951 (expired).
     */
    private fun derAsn1Time(date: Date): ByteArray {
        val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = date }
        val year = cal.get(java.util.Calendar.YEAR)
        return if (year in 1950..2049) {
            val sdf = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            derTag(0x17, sdf.format(date).toByteArray(Charsets.US_ASCII))
        } else {
            val sdf = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            derTag(0x18, sdf.format(date).toByteArray(Charsets.US_ASCII))
        }
    }

    private fun derInteger(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())
    private fun derBitString(bytes: ByteArray): ByteArray = derTag(0x03, byteArrayOf(0x00) + bytes)
    private fun derOid(oidBytes: ByteArray): ByteArray = derTag(0x06, oidBytes)
    private fun derUtf8String(s: String): ByteArray = derTag(0x0C, s.toByteArray(Charsets.UTF_8))
    private fun derSequence(vararg items: ByteArray): ByteArray = derTag(0x30, concat(*items))
    private fun derSet(vararg items: ByteArray): ByteArray = derTag(0x31, concat(*items))
    private fun derTagged(tagNo: Int, content: ByteArray): ByteArray = derTag(0xA0 or tagNo, content)

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        when {
            len < 128 -> out.write(len)
            len <= 0xFF -> {
                out.write(0x81)
                out.write(len)
            }
            else -> {
                out.write(0x82)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        arrays.forEach { out.write(it) }
        return out.toByteArray()
    }
}
