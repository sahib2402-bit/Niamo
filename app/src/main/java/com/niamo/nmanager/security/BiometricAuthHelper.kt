package com.niamo.nmanager.security

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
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
    UNSUPPORTED
}

data class BiometricCapability(
    val overall: BiometricAvailability,
    val hasFingerprintHardware: Boolean,
    val hasFaceHardware: Boolean,
    val statusMessage: String
) {
    val canPrompt: Boolean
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
        else -> BiometricAvailability.UNSUPPORTED
    }

    fun statusLabel(availability: BiometricAvailability, modality: BiometricModality): String = when (availability) {
        BiometricAvailability.READY -> "${modality.label} / device biometric ready"
        BiometricAvailability.NONE_ENROLLED -> "No biometric enrolled in Android Settings"
        BiometricAvailability.NO_HARDWARE -> "No biometric sensor reported by this device"
        BiometricAvailability.HARDWARE_UNAVAILABLE -> "Biometric sensor is currently unavailable"
        BiometricAvailability.UNSUPPORTED -> "Biometric authentication is not supported on this device"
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
        val allowed = if (modality == BiometricModality.FACE) {
            BIOMETRIC_STRONG or BIOMETRIC_WEAK
        } else {
            BIOMETRIC_STRONG or BIOMETRIC_WEAK
        }
        val availability = mapBiometricResult(manager.canAuthenticate(allowed))
        val msg = when {
            modality == BiometricModality.FACE && !hasFace && availability == BiometricAvailability.READY ->
                "Device has no dedicated Face hardware flag; Android BiometricPrompt will use the enrolled biometric."
            modality == BiometricModality.FACE && !hasFace ->
                "Face unlock hardware is not available on this device."
            modality == BiometricModality.FINGERPRINT && !hasFp && availability == BiometricAvailability.READY ->
                "Device biometric sensor ready via Android BiometricPrompt."
            else -> statusLabel(availability, modality)
        }
        return BiometricCapability(
            overall = availability,
            hasFingerprintHardware = hasFp,
            hasFaceHardware = hasFace,
            statusMessage = msg
        )
    }

    fun promptAuthenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String = "Cancel",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        onError(errString.toString())
                    } else {
                        onError("Verification canceled.")
                    }
                }

                override fun onAuthenticationFailed() {
                    // System keeps the prompt open and lets the user retry.
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(BIOMETRIC_STRONG or BIOMETRIC_WEAK)
            .build()
        runCatching { prompt.authenticate(info) }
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
