package com.niamo.nmanager.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.niamo.nmanager.security.BiometricAuthHelper
import com.niamo.nmanager.security.BiometricModality
import com.niamo.nmanager.settings.LauncherIconCatalog
import com.niamo.nmanager.settings.NManagerSettings
import com.niamo.nmanager.settings.SettingsPreferencesRepository
import com.niamo.nmanager.settings.SplashAnimationStyle
import kotlinx.coroutines.delay

@Composable
fun NManagerLogoImage(
    logoId: String,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val design = LauncherIconCatalog.findByIdOrNull(logoId)
    if (design != null) {
        Image(
            painter = painterResource(id = design.drawableRes),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Android,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxSize(0.58f)
            )
        }
    }
}

@Composable
fun SplashScreenOverlay(
    settings: NManagerSettings,
    onFinished: () -> Unit,
    previewOnly: Boolean = false
) {
    val logo = LauncherIconCatalog.findByIdOrNull(settings.selectedLogoId)
    val bgColor = if (settings.splashUseLogoBackground && logo != null) {
        Color(logo.splashBgHex)
    } else {
        Color(settings.splashBackgroundHex)
    }
    val accentColor = logo?.let { Color(it.accentHex) } ?: MaterialTheme.colorScheme.primary

    val progress = remember(settings.splashAnimation, settings.splashDurationMs) { Animatable(0f) }

    LaunchedEffect(settings.splashAnimation, settings.splashDurationMs, previewOnly) {
        progress.snapTo(0f)
        val animMs = (settings.splashDurationMs * 0.65f).toInt().coerceIn(250, 1500)
        progress.animateTo(1f, tween(durationMillis = animMs, easing = FastOutSlowInEasing))
        if (!previewOnly) {
            delay((settings.splashDurationMs - animMs).coerceAtLeast(180).toLong())
            onFinished()
        }
    }

    val p = progress.value
    val logoModifier = when (settings.splashAnimation) {
        SplashAnimationStyle.FADE -> Modifier.alpha(p)
        SplashAnimationStyle.SCALE -> Modifier.alpha(p).scale(0.65f + 0.35f * p)
        SplashAnimationStyle.SLIDE_UP -> Modifier.alpha(p).graphicsLayer { translationY = (1f - p) * 90f }
        SplashAnimationStyle.PULSE -> {
            val s = if (p < 0.7f) 0.78f + (p / 0.7f) * 0.30f else 1.08f - ((p - 0.7f) / 0.3f) * 0.08f
            Modifier.alpha(p).scale(s)
        }
        SplashAnimationStyle.SPIN_IN -> Modifier.alpha(p).scale(0.6f + 0.4f * p).graphicsLayer { rotationZ = (1f - p) * -28f }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .clickable(enabled = previewOnly) { onFinished() }
            .testTag("splash_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = logoModifier
        ) {
            NManagerLogoImage(
                logoId = settings.selectedLogoId,
                contentDescription = "N Manager Splash Logo",
                modifier = Modifier
                    .size(settings.splashLogoSizeDp.dp)
                    .clip(RoundedCornerShape(24.dp))
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "N MANAGER",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp
                )
                Text(
                    text = logo?.title ?: "Default Edition",
                    color = accentColor,
                    fontSize = 12.sp,
                    letterSpacing = 1.5.sp
                )
            }
        }
        if (previewOnly) {
            Text(
                text = "Tap anywhere to close preview",
                color = Color.White.copy(alpha = 0.65f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 36.dp)
            )
        }
    }
}

@Composable
fun AppLockOverlay(
    expectedPinHash: String,
    fingerprintEnabled: Boolean = false,
    faceEnabled: Boolean = false,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fpCap = remember(context, fingerprintEnabled) {
        if (fingerprintEnabled) BiometricAuthHelper.checkCapability(context, BiometricModality.FINGERPRINT) else null
    }
    val faceCap = remember(context, faceEnabled) {
        if (faceEnabled) BiometricAuthHelper.checkCapability(context, BiometricModality.FACE) else null
    }

    fun launchBiometric(modality: BiometricModality) {
        val act = activity ?: run {
            errorMsg = "Biometric prompt is unavailable in this screen."
            return
        }
        BiometricAuthHelper.promptAuthenticate(
            activity = act,
            title = "Unlock N Manager",
            subtitle = "Confirm with ${modality.label.lowercase()} biometric",
            negativeButtonText = "Use PIN",
            onSuccess = onUnlocked,
            onError = { msg -> errorMsg = msg }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("app_lock_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                }
                Text("N Manager Locked", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    if (fingerprintEnabled || faceEnabled) "Enter your PIN or use biometric unlock to continue."
                    else "Enter your local PIN to continue.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it.filter(Char::isDigit).take(8); errorMsg = null },
                    label = { Text("PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth().testTag("app_lock_pin_input")
                )
                Button(
                    onClick = {
                        if (SettingsPreferencesRepository.hashPin(pinInput) == expectedPinHash) {
                            onUnlocked()
                        } else {
                            errorMsg = "Incorrect PIN. Try again."
                            pinInput = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("app_lock_unlock_btn")
                ) {
                    Text("Unlock with PIN")
                }
                if ((fpCap?.canPrompt == true) || (faceCap?.canPrompt == true)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (fpCap?.canPrompt == true) {
                            OutlinedButton(
                                onClick = { launchBiometric(BiometricModality.FINGERPRINT) },
                                modifier = Modifier.weight(1f).testTag("app_lock_fingerprint_btn")
                            ) {
                                Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Fingerprint", maxLines = 1)
                            }
                        }
                        if (faceCap?.canPrompt == true) {
                            OutlinedButton(
                                onClick = { launchBiometric(BiometricModality.FACE) },
                                modifier = Modifier.weight(1f).testTag("app_lock_face_btn")
                            ) {
                                Icon(Icons.Default.Face, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Face", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
