package com.niamo.nmanager.vip

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class VipStatus(
    val isActive: Boolean = false,
    val tierName: String = "Free",
    val activatedAtMs: Long = 0L,
    val expiresAtMs: Long? = null, // null = Lifetime once activated via valid owner code
    val lastMessage: String = ""
)

sealed class VipActivationResult {
    data class Activated(val status: VipStatus) : VipActivationResult()
    data class Error(val reason: String) : VipActivationResult()
}

/**
 * Manages N Manager VIP membership state and activation code verification.
 *
 * Security notes:
 * - Activation codes are never stored or logged in plaintext anywhere in source or resources.
 * - Verification computes a salted SHA-256 digest and compares it in constant time.
 * - Activation state is persisted with Android Keystore AES-256-GCM encryption when available
 *   (with a local SharedPreferences fallback strictly when Keystore is unavailable, e.g. JVM tests).
 * - Honest limitation: purely offline hash checks cannot stop a determined reverse engineer who
 *   patches the binary. For production tamper resistance, use server-side verification or
 *   asymmetric signed license tokens (Ed25519 / ECDSA).
 */
object VipManager {
    private const val PREFS_NAME = "nmanager_vip_secure"
    private const val KEY_ALIAS = "nmanager_vip_aes_key"
    private const val KEY_BLOB = "vip_state_blob"
    private const val KEY_PLAIN_FALLBACK = "vip_state_fallback"
    private const val KEY_LEGACY_EXPIRES = "vip_expires_ms"

    private const val CODE_SALT = "nmanager_vip_salt_9f3c7a2e41b8d605"
    private const val EXPECTED_CODE_SHA256_HEX =
        "a43ded63294dc0cb784fc7c96cf2801e48b944a5d5e1c47261d661e650275a30"

    const val OWNER_TELEGRAM_HANDLE = "@Niamo19"
    const val OWNER_TELEGRAM_URL = "https://t.me/Niamo19"
    const val TELEGRAM_CHANNEL_HANDLE = "@niamomodder"
    const val TELEGRAM_CHANNEL_URL = "https://t.me/niamomodder"

    val vipExclusiveFeatures: List<String> = listOf(
        "VIP Badge & Premium White/Violet Member Card",
        "Priority access to upcoming N Ultimate Protection profiles",
        "Advanced Java Builder diagnostic & batch export presets",
        "Extended theme & animation studio presets",
        "Direct priority support via Owner Telegram"
    )

    val alwaysFreeFeatures: List<String> = listOf(
        "Dual-Pane File Manager, Archives & Storage Tools",
        "APK Editor, Signer, Clone & Startup Validator",
        "DEX Editor Plus, Manifest, ARSC, XML & HEX Editors",
        "Offline OCR, N Cleaner, N Threat Scanner & N Tools",
        "HTML-to-APK Builder, N Converter, N Sleep & N Games",
        "155+ Language Manager, N Font & Core Themes"
    )

    private val _status = MutableStateFlow(VipStatus())
    val status: StateFlow<VipStatus> = _status.asStateFlow()

    fun computeCodeDigestHex(input: String): String {
        val trimmed = input.trim()
        val salted = "$CODE_SALT::$trimmed"
        val digest = MessageDigest.getInstance("SHA-256").digest(salted.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Constant-time check against the salted SHA-256 digest of the owner-issued code.
     * Never activates on empty or arbitrary input.
     */
    fun isValidActivationCode(rawCode: String): Boolean {
        val cleaned = rawCode.trim()
        if (cleaned.isEmpty()) return false
        val actual = computeCodeDigestHex(cleaned).toByteArray(Charsets.US_ASCII)
        val expected = EXPECTED_CODE_SHA256_HEX.toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(actual, expected)
    }

    fun loadStatus(context: Context): VipStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val decrypted = runCatching {
            val blob = prefs.getString(KEY_BLOB, null) ?: return@runCatching null
            decryptPayload(blob)
        }.getOrNull() ?: prefs.getString(KEY_PLAIN_FALLBACK, null)

        val loaded = if (decrypted != null) {
            parsePayload(decrypted)
        } else {
            VipStatus(isActive = false, tierName = "Free")
        }
        _status.value = loaded
        return loaded
    }

    fun activateWithCode(context: Context, rawCode: String): VipActivationResult {
        val cleaned = rawCode.trim()
        if (cleaned.isEmpty()) {
            return VipActivationResult.Error("Please enter an activation code.")
        }
        if (!isValidActivationCode(cleaned)) {
            return VipActivationResult.Error("Invalid activation code. Please check the code or contact the owner.")
        }
        val activated = VipStatus(
            isActive = true,
            tierName = "VIP Lifetime",
            activatedAtMs = System.currentTimeMillis(),
            expiresAtMs = null,
            lastMessage = "VIP membership activated successfully."
        )
        persistStatus(context, activated)
        _status.value = activated
        return VipActivationResult.Activated(activated)
    }

    fun restoreVip(context: Context): VipStatus {
        val restored = loadStatus(context)
        val msg = if (restored.isActive) {
            restored.copy(lastMessage = "VIP membership restored from local secure storage.")
        } else {
            restored.copy(lastMessage = "No active VIP license found on this device.")
        }
        _status.value = msg
        return msg
    }

    fun deactivateForTesting(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_BLOB).remove(KEY_PLAIN_FALLBACK).remove(KEY_LEGACY_EXPIRES).apply()
        _status.value = VipStatus(isActive = false, tierName = "Free")
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun persistStatus(context: Context, status: VipStatus) {
        val payload = "active=${status.isActive}|tier=${status.tierName}|ts=${status.activatedAtMs}|exp=${status.expiresAtMs ?: -1L}"
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = runCatching { encryptPayload(payload) }.getOrNull()
        prefs.edit().apply {
            if (encrypted != null) {
                putString(KEY_BLOB, encrypted)
                remove(KEY_PLAIN_FALLBACK)
            } else {
                putString(KEY_PLAIN_FALLBACK, payload)
            }
            apply()
        }
    }

    private fun parsePayload(payload: String): VipStatus {
        val map = payload.split('|').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i) to part.substring(i + 1)
        }.toMap()
        val active = map["active"]?.toBooleanStrictOrNull() == true
        val tier = map["tier"]?.ifBlank { null } ?: if (active) "VIP Lifetime" else "Free"
        val ts = map["ts"]?.toLongOrNull() ?: 0L
        val expRaw = map["exp"]?.toLongOrNull() ?: -1L
        val exp = if (expRaw > 0L) expRaw else null
        val valid = active && (exp == null || exp > System.currentTimeMillis())
        return VipStatus(isActive = valid, tierName = if (valid) tier else "Free", activatedAtMs = ts, expiresAtMs = exp)
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encryptPayload(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptPayload(blob: String): String {
        val combined = Base64.decode(blob, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }
}
