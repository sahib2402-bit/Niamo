package com.niamo.nmanager.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ArchivePasswordEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val archiveName: String = "",
    val password: String,
    val notes: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Injectable AES-256 key supplier so Android uses AndroidKeyStore hardware-backed keys
 * and JVM/Robolectric unit tests can supply an in-memory SecretKey cleanly.
 */
interface VaultKeyProvider {
    fun getOrCreateKey(): SecretKey
}

object AndroidKeyStoreVaultKeyProvider : VaultKeyProvider {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "nmanager_archive_vault_key_v1"

    override fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}

/**
 * Local offline encrypted vault storing archive passwords using AES-256-GCM.
 * Uses org.json so serialization never depends on reflection or compiler plugins.
 * Never logs plaintext passwords.
 */
class ArchivePasswordVault(
    private val vaultFile: File,
    private val keyProvider: VaultKeyProvider = AndroidKeyStoreVaultKeyProvider,
) {
    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val IV_BYTES = 12
        private const val MAGIC = "NMV1:"

        fun defaultVault(context: Context): ArchivePasswordVault {
            val dir = File(context.filesDir, "archive_vault").apply { mkdirs() }
            return ArchivePasswordVault(File(dir, "passwords.enc"))
        }
    }

    fun loadEntries(): Result<List<ArchivePasswordEntry>> = runCatching {
        if (!vaultFile.exists()) return@runCatching emptyList()
        val payload = vaultFile.readText(Charsets.UTF_8)
        if (!payload.startsWith(MAGIC)) {
            error("Vault format unrecognized or corrupted.")
        }
        val raw = Base64.decode(payload.removePrefix(MAGIC), Base64.NO_WRAP)
        require(raw.size > IV_BYTES + 16) { "Encrypted vault payload is truncated." }
        val iv = raw.copyOfRange(0, IV_BYTES)
        val ciphertext = raw.copyOfRange(IV_BYTES, raw.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyProvider.getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
        decodeEntries(plaintext)
    }

    fun saveEntries(entries: List<ArchivePasswordEntry>): Result<Unit> = runCatching {
        vaultFile.parentFile?.mkdirs()
        val plaintext = encodeEntries(entries).toByteArray(Charsets.UTF_8)
        val key = keyProvider.getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        val encoded = MAGIC + Base64.encodeToString(combined, Base64.NO_WRAP)
        val temp = File(vaultFile.parentFile, "${vaultFile.name}.tmp")
        temp.writeText(encoded, Charsets.UTF_8)
        if (!temp.renameTo(vaultFile)) {
            vaultFile.writeText(encoded, Charsets.UTF_8)
            temp.delete()
        }
    }

    fun upsert(entry: ArchivePasswordEntry): Result<List<ArchivePasswordEntry>> {
        val current = loadEntries().getOrElse { return Result.failure(it) }.toMutableList()
        val idx = current.indexOfFirst { it.id == entry.id }
        val updated = entry.copy(updatedAtMillis = System.currentTimeMillis())
        if (idx >= 0) current[idx] = updated else current.add(0, updated)
        return saveEntries(current).map { current }
    }

    fun delete(id: String): Result<List<ArchivePasswordEntry>> {
        val current = loadEntries().getOrElse { return Result.failure(it) }.filterNot { it.id == id }
        return saveEntries(current).map { current }
    }

    private fun encodeEntries(entries: List<ArchivePasswordEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("label", entry.label)
                    .put("archiveName", entry.archiveName)
                    .put("password", entry.password)
                    .put("notes", entry.notes)
                    .put("updatedAtMillis", entry.updatedAtMillis),
            )
        }
        return array.toString()
    }

    private fun decodeEntries(jsonText: String): List<ArchivePasswordEntry> {
        val array = JSONArray(jsonText)
        return List(array.length()) { i ->
            val obj = array.getJSONObject(i)
            ArchivePasswordEntry(
                id = obj.optString("id", UUID.randomUUID().toString()),
                label = obj.optString("label", ""),
                archiveName = obj.optString("archiveName", ""),
                password = obj.optString("password", ""),
                notes = obj.optString("notes", ""),
                updatedAtMillis = obj.optLong("updatedAtMillis", 0L),
            )
        }
    }
}
