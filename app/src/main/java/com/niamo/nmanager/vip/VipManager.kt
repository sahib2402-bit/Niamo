package com.niamo.nmanager.vip

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.niamo.nmanager.navigation.ActiveViewer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class VipMembershipState(val badgeLabel: String, val displayLabel: String) {
    FREE("Free User", "Free User"),
    VIP_ACTIVE("VIP Active", "VIP Active"),
    VIP_EXPIRED("VIP Expired", "VIP Expired"),
    ACTIVATION_REQUIRED("Activation Required", "Activation Required")
}

enum class VipFeature(val title: String, val category: String) {
    N_APK_EDITOR("N APK Editor", "APK & Dev"),
    JAVA_BUILDER("Java Builder", "APK & Dev"),
    PREMIUM_THEMES("Premium Themes", "Customization"),
    PREMIUM_LOGOS("Premium Logos", "Customization"),
    N_FONT("N Font", "Customization"),
    PREMIUM_ANIMATIONS("Premium Animations", "Customization"),
    N_MUSIC("N Music System", "Entertainment"),
    N_GAMES("N Games", "Entertainment")
}

data class VipStatus(
    val state: VipMembershipState = VipMembershipState.FREE,
    val isActive: Boolean = false,
    val tierName: String = "Free",
    val activatedAtMs: Long = 0L,
    val expiresAtMs: Long? = null,
    val proofValid: Boolean = false,
    val lastMessage: String = "",
    val lockedPromptFeature: String? = null,
    val pendingThankYouPopup: Boolean = false
)

sealed class VipActivationResult {
    data class Activated(val status: VipStatus) : VipActivationResult()
    data class Error(val reason: String) : VipActivationResult()
}

/**
 * Single source of truth for N Manager VIP membership state, integrity proof validation,
 * and real feature-access gating.
 *
 * Security notes:
 * - Activation codes are never stored or logged in plaintext anywhere in source or resources.
 * - Verification computes a salted SHA-256 digest and compares it in constant time.
 * - Persisted v2 payloads include a SHA-256 integrity proof binding the membership fields
 *   to the expected digest so unverified/legacy/tampered records are rejected and migrated
 *   back to Free / Activation Required.
 * - Honest limitation: purely offline hash checks cannot stop a determined reverse engineer
 *   who patches the binary. For full production tamper resistance, use server-side verification
 *   or asymmetric signed license tokens (Ed25519 / ECDSA).
 */
object VipManager {
    private const val PREFS_NAME = "nmanager_vip_secure"
    private const val KEY_ALIAS = "nmanager_vip_aes_key"
    private const val KEY_BLOB = "vip_state_blob"
    private const val KEY_PLAIN_FALLBACK = "vip_state_fallback"
    private const val KEY_LEGACY_EXPIRES = "vip_expires_ms"
    private const val PAYLOAD_VERSION = "2"

    private const val CODE_SALT = "nmanager_vip_salt_9f3c7a2e41b8d605"
    private const val EXPECTED_CODE_SHA256_HEX =
        "a43ded63294dc0cb784fc7c96cf2801e48b944a5d5e1c47261d661e650275a30"

    const val OWNER_TELEGRAM_HANDLE = "@Niamo19"
    const val OWNER_TELEGRAM_URL = "https://t.me/Niamo19"
    const val TELEGRAM_CHANNEL_HANDLE = "@niamomodder"
    const val TELEGRAM_CHANNEL_URL = "https://t.me/niamomodder"

    const val LOCKED_FEATURE_MESSAGE = "Unlock this premium feature with N Manager VIP."

    // Core themes that remain free forever (including default White & Violet and Dark Carbon).
    val FREE_THEME_IDS: Set<String> = setOf(
        "white_violet",
        "dark_carbon",
        "arctic_white",
        "amoled_black",
        "midnight_blue",
        "minimal_light",
        "lavender",
        "pearl_violet"
    )

    // Core logos that remain free forever.
    val FREE_LOGO_IDS: Set<String> = setOf(
        "default",
        "minimal",
        "glass",
        "crystal",
        "violet_core"
    )

    // Core animation effects that remain free forever.
    val FREE_ANIMATION_STYLE_NAMES: Set<String> = setOf(
        "WAVE_FLOW",
        "RIPPLE_EXPAND",
        "PULSE_GLOW",
        "SHIMMER_FLOW"
    )

    val vipExclusiveFeatures: List<String> = listOf(
        "N APK Editor (binary patcher, package ID & icon editor)",
        "Java Android Builder (native Java + XML IDE)",
        "Premium Themes, Exclusive App Logos & Animation Packs",
        "N Font Studio (custom & styled typography packs)",
        "N Music System & Dynamic Island Player",
        "N Games Hub (10 offline mini-games)",
        "VIP Badge & Direct Priority Owner Support"
    )

    val alwaysFreeFeatures: List<String> = listOf(
        "Dual-Pane File Manager, Archives & Storage Tools",
        "Standard APK Viewer, Inspector, Signer & Clone Engine",
        "DEX & Smali, Manifest, ARSC, XML & HEX Editors",
        "Offline OCR, N Cleaner, N Threat Scanner & Protection Engine",
        "HTML-to-APK Builder, N Converter, N Sleep & Web Preview",
        "155+ Language Manager, Core Themes, Core Logos & Settings"
    )

    private val _status = MutableStateFlow(VipStatus())
    val status: StateFlow<VipStatus> = _status.asStateFlow()

    fun computeCodeDigestHex(input: String): String {
        val trimmed = input.trim()
        val salted = "$CODE_SALT::$trimmed"
        val digest = MessageDigest.getInstance("SHA-256").digest(salted.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun computeProofHex(
        active: Boolean,
        tier: String,
        activatedAtMs: Long,
        expiresAtMs: Long?
    ): String {
        val canonical = "$CODE_SALT|$EXPECTED_CODE_SHA256_HEX|v=$PAYLOAD_VERSION|$active|$tier|$activatedAtMs|${expiresAtMs ?: -1L}"
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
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

    /**
     * Loads and cryptographically validates the persisted membership record.
     * Always preserves any in-memory transient popup flag only when state remains VIP_ACTIVE.
     */
    fun loadStatus(context: Context): VipStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val decrypted = runCatching {
            val blob = prefs.getString(KEY_BLOB, null) ?: return@runCatching null
            decryptPayload(blob)
        }.getOrNull() ?: prefs.getString(KEY_PLAIN_FALLBACK, null)

        val current = _status.value
        val loaded = if (decrypted != null) {
            val parsed = parseAndVerifyPayload(decrypted)
            if (parsed.state == VipMembershipState.ACTIVATION_REQUIRED) {
                // Clean up unverified legacy / tampered record so it cannot stay active.
                prefs.edit().remove(KEY_BLOB).remove(KEY_PLAIN_FALLBACK).remove(KEY_LEGACY_EXPIRES).apply()
            }
            parsed
        } else {
            // Check for stray legacy expiry key with no proof.
            if (prefs.contains(KEY_LEGACY_EXPIRES)) {
                prefs.edit().remove(KEY_LEGACY_EXPIRES).apply()
            }
            VipStatus(
                state = VipMembershipState.FREE,
                isActive = false,
                tierName = "Free",
                proofValid = false
            )
        }

        val merged = loaded.copy(
            lockedPromptFeature = if (loaded.isActive) null else current.lockedPromptFeature,
            pendingThankYouPopup = if (loaded.isActive) current.pendingThankYouPopup else false
        )
        _status.value = merged
        return merged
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
            state = VipMembershipState.VIP_ACTIVE,
            isActive = true,
            tierName = "VIP Lifetime",
            activatedAtMs = System.currentTimeMillis(),
            expiresAtMs = null,
            proofValid = true,
            lastMessage = "VIP membership activated successfully.",
            lockedPromptFeature = null,
            pendingThankYouPopup = true
        )
        persistStatus(context, activated)
        _status.value = activated
        return VipActivationResult.Activated(activated)
    }

    fun restoreVip(context: Context): VipStatus {
        val restored = loadStatus(context)
        val msg = when (restored.state) {
            VipMembershipState.VIP_ACTIVE ->
                restored.copy(lastMessage = "Verified VIP membership restored from secure storage.")
            VipMembershipState.VIP_EXPIRED ->
                restored.copy(lastMessage = "Your previous VIP membership has expired. Renew with the owner.")
            VipMembershipState.ACTIVATION_REQUIRED ->
                restored.copy(lastMessage = "Stored VIP record could not be verified. Please re-activate with a valid code.")
            VipMembershipState.FREE ->
                restored.copy(lastMessage = "No verified VIP license found on this device.")
        }
        _status.value = msg
        return msg
    }

    fun consumeThankYouPopup() {
        val cur = _status.value
        if (cur.pendingThankYouPopup) {
            _status.value = cur.copy(pendingThankYouPopup = false)
        }
    }

    fun requestUnlockForFeature(feature: VipFeature) {
        val cur = _status.value
        _status.value = cur.copy(
            lockedPromptFeature = feature.title,
            lastMessage = LOCKED_FEATURE_MESSAGE
        )
    }

    fun clearUnlockPrompt() {
        val cur = _status.value
        if (cur.lockedPromptFeature != null) {
            _status.value = cur.copy(lockedPromptFeature = null)
        }
    }

    fun canAccess(feature: VipFeature): Boolean = isVipActiveNow(_status.value)

    fun isVipActiveNow(s: VipStatus = _status.value): Boolean {
        if (!s.isActive || !s.proofValid || s.state != VipMembershipState.VIP_ACTIVE) return false
        val exp = s.expiresAtMs ?: return true
        return exp > System.currentTimeMillis()
    }

    fun requiredFeatureForViewer(viewer: ActiveViewer): VipFeature? = when (viewer) {
        is ActiveViewer.NApkEditor -> VipFeature.N_APK_EDITOR
        is ActiveViewer.JavaAndroidBuilder -> VipFeature.JAVA_BUILDER
        is ActiveViewer.NFontManager -> VipFeature.N_FONT
        is ActiveViewer.NMusicSettings -> VipFeature.N_MUSIC
        is ActiveViewer.NGamesHub -> VipFeature.N_GAMES
        else -> null
    }

    fun isViewerAllowed(viewer: ActiveViewer): Boolean {
        val req = requiredFeatureForViewer(viewer) ?: return true
        return canAccess(req)
    }

    fun isThemeLocked(themeId: String): Boolean {
        if (themeId.startsWith("custom:")) return false
        if (themeId in FREE_THEME_IDS) return false
        return !canAccess(VipFeature.PREMIUM_THEMES)
    }

    fun isLogoLocked(logoId: String): Boolean {
        if (logoId in FREE_LOGO_IDS) return false
        return !canAccess(VipFeature.PREMIUM_LOGOS)
    }

    fun isAnimationStyleLocked(styleName: String): Boolean {
        if (styleName.uppercase() in FREE_ANIMATION_STYLE_NAMES) return false
        return !canAccess(VipFeature.PREMIUM_ANIMATIONS)
    }

    fun deactivateForTesting(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_BLOB).remove(KEY_PLAIN_FALLBACK).remove(KEY_LEGACY_EXPIRES).apply()
        _status.value = VipStatus(
            state = VipMembershipState.FREE,
            isActive = false,
            tierName = "Free",
            proofValid = false,
            lockedPromptFeature = null,
            pendingThankYouPopup = false
        )
    }

    /**
     * Writes a signed/proven payload with an explicit expiration timestamp for automated tests.
     */
    fun persistTimedVipForTesting(
        context: Context,
        activatedAtMs: Long,
        expiresAtMs: Long?,
        tierName: String = "VIP Timed"
    ) {
        val s = VipStatus(
            state = VipMembershipState.VIP_ACTIVE,
            isActive = true,
            tierName = tierName,
            activatedAtMs = activatedAtMs,
            expiresAtMs = expiresAtMs,
            proofValid = true
        )
        persistStatus(context, s)
        loadStatus(context)
    }

    /**
     * Writes a raw unverified legacy payload (simulating old v1 or tampered prefs) for migration tests.
     */
    fun writeRawLegacyPayloadForTesting(context: Context, rawPayload: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_BLOB).putString(KEY_PLAIN_FALLBACK, rawPayload).apply()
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
        val proof = computeProofHex(
            active = status.isActive,
            tier = status.tierName,
            activatedAtMs = status.activatedAtMs,
            expiresAtMs = status.expiresAtMs
        )
        val payload = "v=$PAYLOAD_VERSION|active=${status.isActive}|tier=${status.tierName}|ts=${status.activatedAtMs}|exp=${status.expiresAtMs ?: -1L}|proof=$proof"
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = runCatching { encryptPayload(payload) }.getOrNull()
        prefs.edit().apply {
            if (encrypted != null) {
                putString(KEY_BLOB, encrypted)
                remove(KEY_PLAIN_FALLBACK)
            } else {
                putString(KEY_PLAIN_FALLBACK, payload)
            }
            remove(KEY_LEGACY_EXPIRES)
            apply()
        }
    }

    private fun parseAndVerifyPayload(payload: String): VipStatus {
        val map = payload.split('|').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i) to part.substring(i + 1)
        }.toMap()

        val version = map["v"]
        val activeClaim = map["active"]?.toBooleanStrictOrNull() == true
        val tier = map["tier"]?.ifBlank { null } ?: "Free"
        val ts = map["ts"]?.toLongOrNull() ?: 0L
        val expRaw = map["exp"]?.toLongOrNull() ?: -1L
        val exp = if (expRaw > 0L) expRaw else null
        val proof = map["proof"]

        // Legacy v1 or missing/invalid integrity proof must NEVER grant VIP access.
        if (version != PAYLOAD_VERSION || proof.isNullOrBlank()) {
            return VipStatus(
                state = if (activeClaim) VipMembershipState.ACTIVATION_REQUIRED else VipMembershipState.FREE,
                isActive = false,
                tierName = "Free",
                activatedAtMs = 0L,
                expiresAtMs = null,
                proofValid = false,
                lastMessage = if (activeClaim) {
                    "Unverified legacy VIP record was reset. Please activate with a valid code."
                } else ""
            )
        }

        val expectedProof = computeProofHex(activeClaim, tier, ts, exp)
        val proofMatches = MessageDigest.isEqual(
            proof.toByteArray(Charsets.US_ASCII),
            expectedProof.toByteArray(Charsets.US_ASCII)
        )
        if (!proofMatches) {
            return VipStatus(
                state = VipMembershipState.ACTIVATION_REQUIRED,
                isActive = false,
                tierName = "Free",
                activatedAtMs = 0L,
                expiresAtMs = null,
                proofValid = false,
                lastMessage = "Membership record verification failed. Please re-activate VIP."
            )
        }

        if (!activeClaim) {
            return VipStatus(
                state = VipMembershipState.FREE,
                isActive = false,
                tierName = "Free",
                activatedAtMs = 0L,
                expiresAtMs = null,
                proofValid = false
            )
        }

        if (exp != null && exp <= System.currentTimeMillis()) {
            return VipStatus(
                state = VipMembershipState.VIP_EXPIRED,
                isActive = false,
                tierName = tier,
                activatedAtMs = ts,
                expiresAtMs = exp,
                proofValid = false,
                lastMessage = "Your VIP membership has expired."
            )
        }

        return VipStatus(
            state = VipMembershipState.VIP_ACTIVE,
            isActive = true,
            tierName = tier.ifBlank { "VIP Lifetime" },
            activatedAtMs = ts,
            expiresAtMs = exp,
            proofValid = true
        )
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
