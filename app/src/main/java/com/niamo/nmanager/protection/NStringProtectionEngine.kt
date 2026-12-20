package com.niamo.nmanager.protection

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.niamo.nmanager.security.AppProtectionEngine
import com.niamo.nmanager.security.VaultKeyProvider
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object StringVaultKeyStoreProvider : VaultKeyProvider {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "nmanager_protected_strings_key_v1"

    override fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }
}

data class ProtectedConfigResult(
    val outputFile: File,
    val entryCount: Int,
    val plaintextSha256: String,
    val roundTripVerified: Boolean,
    val kotlinHelperSnippet: String,
)

/**
 * Real authenticated AES-256-GCM string & configuration protection engine.
 * - Never treats Base64 encoding as encryption.
 * - Uses Android Keystore hardware-backed AES-256-GCM keys on device.
 * - Validates decrypted plaintext against SHA-256 integrity hash and fails safely on corruption.
 */
class NStringProtectionEngine(
    private val keyProvider: VaultKeyProvider = StringVaultKeyStoreProvider,
) {
    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val IV_BYTES = 12
        private const val MAGIC = "NSCFG1:"

        fun defaultConfigFile(context: Context, name: String): File {
            val safe = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dir = File(context.filesDir, "protected_strings").apply { mkdirs() }
            return File(dir, if (safe.endsWith(".nscfg")) safe else "$safe.nscfg")
        }

        fun generateKotlinDecryptHelper(): String = """
            // Drop into your own app module (requires minSdk >= 23)
            // Uses Android Keystore AES-256-GCM authenticated decryption — never Base64!
            import android.security.keystore.KeyGenParameterSpec
            import android.security.keystore.KeyProperties
            import android.util.Base64
            import org.json.JSONObject
            import java.security.KeyStore
            import javax.crypto.Cipher
            import javax.crypto.SecretKey
            import javax.crypto.spec.GCMParameterSpec

            object ProtectedConfigReader {
                private const val MAGIC = "NSCFG1:"
                private const val KEY_ALIAS = "nmanager_protected_strings_key_v1"

                fun readConfig(blob: String): Result<JSONObject> = runCatching {
                    require(blob.startsWith(MAGIC)) { "Invalid protected config header." }
                    val raw = Base64.decode(blob.removePrefix(MAGIC), Base64.NO_WRAP)
                    val iv = raw.copyOfRange(0, 12)
                    val ct = raw.copyOfRange(12, raw.size)
                    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                    val key = ks.getKey(KEY_ALIAS, null) as SecretKey
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    val json = JSONObject(cipher.doFinal(ct).toString(Charsets.UTF_8))
                    json.getJSONObject("entries")
                }
            }
        """.trimIndent()
    }

    fun encryptAndVerify(
        outputFile: File,
        entries: Map<String, String>,
    ): Result<ProtectedConfigResult> = runCatching {
        require(entries.isNotEmpty()) { "Provide at least one key/value string entry to protect." }
        val entriesObj = JSONObject()
        entries.toSortedMap().forEach { (k, v) -> entriesObj.put(k, v) }
        val payloadJson = entriesObj.toString()
        val plaintextSha = AppProtectionEngine.sha256Hex(payloadJson.toByteArray(Charsets.UTF_8))

        val envelope = JSONObject()
            .put("sha256", plaintextSha)
            .put("entries", entriesObj)
            .toString()
            .toByteArray(Charsets.UTF_8)

        val key = keyProvider.getOrCreateKey()
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(envelope)
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        val blob = MAGIC + Base64.encodeToString(combined, Base64.NO_WRAP)

        outputFile.parentFile?.mkdirs()
        outputFile.writeText(blob, Charsets.UTF_8)

        // Immediate real round-trip validation
        val decrypted = decryptAndValidate(outputFile).getOrThrow()
        val verified = decrypted == entries

        ProtectedConfigResult(
            outputFile = outputFile,
            entryCount = entries.size,
            plaintextSha256 = plaintextSha,
            roundTripVerified = verified,
            kotlinHelperSnippet = generateKotlinDecryptHelper(),
        )
    }

    fun decryptAndValidate(inputFile: File): Result<Map<String, String>> = runCatching {
        require(inputFile.isFile) { "Protected config file not found." }
        val blob = inputFile.readText(Charsets.UTF_8)
        require(blob.startsWith(MAGIC)) { "Corrupted or unrecognized .nscfg header." }
        val raw = Base64.decode(blob.removePrefix(MAGIC), Base64.NO_WRAP)
        require(raw.size > IV_BYTES + 16) { "Encrypted config payload is truncated." }
        val iv = raw.copyOfRange(0, IV_BYTES)
        val ct = raw.copyOfRange(IV_BYTES, raw.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyProvider.getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val envelope = JSONObject(cipher.doFinal(ct).toString(Charsets.UTF_8))
        val expectedSha = envelope.getString("sha256")
        val entriesObj = envelope.getJSONObject("entries")
        val actualSha = AppProtectionEngine.sha256Hex(entriesObj.toString().toByteArray(Charsets.UTF_8))
        require(expectedSha.equals(actualSha, ignoreCase = true)) { "SHA-256 integrity validation failed." }

        val map = linkedMapOf<String, String>()
        entriesObj.keys().forEach { key -> map[key] = entriesObj.getString(key) }
        map
    }
}
