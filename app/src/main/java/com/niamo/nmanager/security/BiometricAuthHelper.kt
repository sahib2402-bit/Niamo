package com.niamo.nmanager.security

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricModality(val label: String) {
    FINGERPRINT("Fingerprint"),
    FACE("Face")
}

enum class BiometricAvailability {
    READY,
    NONE_ENROLLED,
    NO_HARDWARE,
    HARDWARE_UNAVAILABLE,
    SECURITY_UPDATE_REQUIRED,
    UNSUPPORTED
}

data class BiometricCapability(
    val overall: BiometricAvailability,
    val strongAvailability: BiometricAvailability = overall,
    val weakAvailability: BiometricAvailability = overall,
    val deviceCredentialReady: Boolean = false,
    val hasFingerprintHardware: Boolean,
    val hasFaceHardware: Boolean,
    val statusMessage: String,
    val diagnosticsSummary: String = statusMessage
) {
    val canPrompt: Boolean
        get() = overall == BiometricAvailability.READY || deviceCredentialReady
    val canPromptBiometricOnly: Boolean
        get() = overall == BiometricAvailability.READY
}

/**
 * Wraps AndroidX BiometricManager and BiometricPrompt.
 *
 * N Manager never captures, stores, or transmits raw fingerprint or face biometric data.
 * All verification happens inside the Android OS biometric subsystem.
 */
object BiometricAuthHelper {
    const val REQUIRED_CONFIRMATION_STEPS = 3

    fun mapBiometricResult(code: Int): BiometricAvailability = when (code) {
        BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.READY
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.HARDWARE_UNAVAILABLE
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> BiometricAvailability.SECURITY_UPDATE_REQUIRED
        else -> BiometricAvailability.UNSUPPORTED
    }

    fun statusLabel(availability: BiometricAvailability, modality: BiometricModality): String = when (availability) {
        BiometricAvailability.READY -> "${modality.label} / device biometric ready"
        BiometricAvailability.NONE_ENROLLED -> "No biometric enrolled in Android Settings"
        BiometricAvailability.NO_HARDWARE -> "No biometric sensor reported by this device"
        BiometricAvailability.HARDWARE_UNAVAILABLE -> "Biometric sensor is currently unavailable (try again later)"
        BiometricAvailability.SECURITY_UPDATE_REQUIRED -> "A system security update is required before using biometrics"
        BiometricAvailability.UNSUPPORTED -> "Biometric authentication is not supported on this Android version"
    }

    fun checkCapability(context: Context, modality: BiometricModality = BiometricModality.FINGERPRINT): BiometricCapability {
        val pm = context.packageManager
        val hasFp = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            pm.hasSystemFeature(PackageManager.FEATURE_FACE)
        } else {
            false
        }
        val manager = BiometricManager.from(context)
        val strong = mapBiometricResult(manager.canAuthenticate(BIOMETRIC_STRONG))
        val weak = mapBiometricResult(manager.canAuthenticate(BIOMETRIC_WEAK))
        val credReady = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.canAuthenticate(DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            false
        }

        // Prefer WEAK or STRONG if either is READY so Face Unlock implementations classified as Class 2 (WEAK) work seamlessly.
        val availability = when {
            strong == BiometricAvailability.READY -> BiometricAvailability.READY
            weak == BiometricAvailability.READY -> BiometricAvailability.READY
            strong == BiometricAvailability.NONE_ENROLLED || weak == BiometricAvailability.NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
            strong == BiometricAvailability.HARDWARE_UNAVAILABLE || weak == BiometricAvailability.HARDWARE_UNAVAILABLE -> BiometricAvailability.HARDWARE_UNAVAILABLE
            strong == BiometricAvailability.SECURITY_UPDATE_REQUIRED || weak == BiometricAvailability.SECURITY_UPDATE_REQUIRED -> BiometricAvailability.SECURITY_UPDATE_REQUIRED
            else -> weak
        }

        val msg = when {
            modality == BiometricModality.FACE && availability == BiometricAvailability.READY && hasFace ->
                "Face / device biometric is ready via Android BiometricPrompt."
            modality == BiometricModality.FACE && availability == BiometricAvailability.READY && !hasFace ->
                "Biometric ready via Android BiometricPrompt (device does not expose a separate FEATURE_FACE flag; OS will select your enrolled Face/Biometric)."
            modality == BiometricModality.FACE && availability == BiometricAvailability.NONE_ENROLLED ->
                "No Face or biometric credential is enrolled yet. Add one in Android Security Settings."
            modality == BiometricModality.FACE && availability == BiometricAvailability.NO_HARDWARE && credReady ->
                "Device reports no biometric sensor for Face Unlock; Device Credential (PIN/Pattern/Password) fallback is available."
            modality == BiometricModality.FACE && !hasFace && availability != BiometricAvailability.READY ->
                "This device does not report Face Unlock hardware via Android Biometric API."
            modality == BiometricModality.FINGERPRINT && !hasFp && availability == BiometricAvailability.READY ->
                "Device biometric sensor ready via Android BiometricPrompt."
            else -> statusLabel(availability, modality)
        }

        val diagnostics = "Strong: $strong | Weak: $weak | DeviceCredential: ${if (credReady) "READY" else "UNAVAILABLE"} | FeatureFP: $hasFp | FeatureFace: $hasFace"
        return BiometricCapability(
            overall = availability,
            strongAvailability = strong,
            weakAvailability = weak,
            deviceCredentialReady = credReady,
            hasFingerprintHardware = hasFp,
            hasFaceHardware = hasFace,
            statusMessage = msg,
            diagnosticsSummary = diagnostics
        )
    }

    fun promptAuthenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String = "Cancel",
        allowDeviceCredentialFallback: Boolean = false,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val useDeviceCred = allowDeviceCredentialFallback && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val authenticators = if (useDeviceCred) {
            BIOMETRIC_STRONG or BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        } else {
            BIOMETRIC_STRONG or BIOMETRIC_WEAK
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val friendly = when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED -> "Verification canceled."
                        BiometricPrompt.ERROR_LOCKOUT -> "Too many attempts. Biometric locked temporarily — try PIN or wait 30s."
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> "Biometric locked permanently until device screen lock is entered."
                        BiometricPrompt.ERROR_NO_BIOMETRICS -> "No biometric enrolled in Android Settings."
                        BiometricPrompt.ERROR_HW_NOT_PRESENT -> "Biometric hardware not reported on this device."
                        BiometricPrompt.ERROR_HW_UNAVAILABLE -> "Biometric hardware is temporarily unavailable."
                        else -> errString.toString().ifBlank { "Biometric verification failed." }
                    }
                    onError(friendly)
                }

                override fun onAuthenticationFailed() {
                    // System keeps the prompt open and lets the user retry.
                }
            }
        )
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setConfirmationRequired(false)
            .setAllowedAuthenticators(authenticators)
        // Android forbids setting negative button text when DEVICE_CREDENTIAL is included.
        if (!useDeviceCred) {
            builder.setNegativeButtonText(negativeButtonText)
        }
        runCatching { prompt.authenticate(builder.build()) }
            .onFailure { onError(it.message ?: "Unable to start biometric prompt.") }
    }

    fun buildEnrollIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BIOMETRIC_STRONG or BIOMETRIC_WEAK
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }
}
