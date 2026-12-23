package com.niamo.nmanager.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.niamo.nmanager.vip.VipManager
import com.niamo.nmanager.vip.VipMembershipState
import com.niamo.nmanager.vip.VipStatus

data class InstalledAppVersionInfo(
    val versionName: String,
    val versionCode: Long,
    val packageName: String,
)

enum class LocalMembershipStatus(val label: String, val detail: String) {
    FREE_USER(
        label = "Free User",
        detail = "Using N Manager Free. Core tools are unlocked; activate VIP to unlock premium editors, customization & entertainment."
    ),
    VIP_ACTIVE(
        label = "VIP Active",
        detail = "Verified N Manager VIP membership is active on this device. Thank you for supporting N Manager!"
    ),
    VIP_EXPIRED(
        label = "VIP Expired",
        detail = "Your previous VIP membership has expired. Renew with the owner to unlock VIP features again."
    ),
    NOT_VERIFIED(
        label = "Activation Required",
        detail = "Stored membership could not be verified. Please activate with a valid owner-issued code."
    ),
}

object NManagerAboutMetadata {
    const val APP_DISPLAY_NAME = "N Manager"
    const val OWNER_NAME = "Niamo"
    const val SHORT_TAGLINE = "Offline-First Android File & APK Engineering Suite"
    const val DESCRIPTION =
        "Native dual-pane Android File Manager, DEX/Smali & Manifest Toolkit, N APK Editor, N Builder, Offline OCR, N Protection Engine, N Converter, and N Sleep Digital Wellbeing."

    // Intentionally blank configurable fields — never invent fake contact emails or websites.
    const val CONFIGURED_SUPPORT_EMAIL = ""
    const val CONFIGURED_WEBSITE_URL = ""

    fun readInstalledVersion(context: Context): InstalledAppVersionInfo {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            InstalledAppVersionInfo(
                versionName = info.versionName.orEmpty().ifBlank { "1.0.0" },
                versionCode = code,
                packageName = context.packageName,
            )
        }.getOrElse {
            InstalledAppVersionInfo(
                versionName = "unknown",
                versionCode = 0L,
                packageName = context.packageName,
            )
        }
    }

    fun resolveMembershipStatus(hasVerifiedLocalEntitlement: Boolean = false): LocalMembershipStatus {
        return if (hasVerifiedLocalEntitlement) LocalMembershipStatus.VIP_ACTIVE else LocalMembershipStatus.FREE_USER
    }

    fun resolveMembershipStatus(vipStatus: VipStatus): LocalMembershipStatus {
        return when (vipStatus.state) {
            VipMembershipState.VIP_ACTIVE -> if (VipManager.isVipActiveNow(vipStatus)) {
                LocalMembershipStatus.VIP_ACTIVE
            } else {
                LocalMembershipStatus.VIP_EXPIRED
            }
            VipMembershipState.VIP_EXPIRED -> LocalMembershipStatus.VIP_EXPIRED
            VipMembershipState.ACTIVATION_REQUIRED -> LocalMembershipStatus.NOT_VERIFIED
            VipMembershipState.FREE -> LocalMembershipStatus.FREE_USER
        }
    }
}

private val AboutBgCharcoal = Color(0xFF14121C)
private val AboutHeaderCharcoal = Color(0xFF1B1726)
private val AboutCardSurface = Color(0xFF1E1A2B)
private val AboutBorderSubtle = Color(0xFF332C4A)
private val AboutVioletAccent = Color(0xFF8B5CF6)
private val AboutVioletSoft = Color(0xFFC4B5FD)
private val AboutSilver = Color(0xFFA7A3B8)
private val AboutOffWhite = Color(0xFFF5F3FF)

@Composable
fun PremiumAboutDialog(
    profileName: String,
    profileLogoPath: String,
    selectedLogoId: String,
    vipStatus: VipStatus = VipManager.status.value,
    onOpenUrlFallback: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val versionInfo = remember(context) { NManagerAboutMetadata.readInstalledVersion(context) }
    val membership = remember(vipStatus) { NManagerAboutMetadata.resolveMembershipStatus(vipStatus) }
    val isVip = membership == LocalMembershipStatus.VIP_ACTIVE

    var aboutExpanded by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val animAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "about_alpha",
    )
    val animScale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.94f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "about_scale",
    )

    val deviceModel = remember {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        listOf(mfg, model).filter { it.isNotEmpty() }.joinToString(" ").ifBlank { "Android Device" }
    }
    val primaryAbi = remember {
        Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AboutBgCharcoal,
            tonalElevation = 0.dp,
            shadowElevation = 16.dp,
            border = BorderStroke(1.dp, if (isVip) AboutVioletAccent.copy(alpha = 0.55f) else AboutBorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .padding(horizontal = 24.dp)
                .alpha(animAlpha)
                .scale(animScale)
                .testTag("premium_about_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                // Deep charcoal & soft White/Violet header (no bright blue/green gradient)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    AboutHeaderCharcoal,
                                    AboutBgCharcoal
                                )
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .testTag("premium_about_close_btn"),
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close About dialog",
                            tint = AboutSilver,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 40.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(AboutVioletAccent.copy(alpha = 0.16f))
                                .border(1.dp, AboutVioletSoft.copy(alpha = 0.35f), CircleShape)
                                .padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ProfileAvatarImage(
                                profileLogoPath = profileLogoPath,
                                fallbackLogoId = selectedLogoId,
                                contentDescription = "N Manager Logo",
                                modifier = Modifier.size(54.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = NManagerAboutMetadata.APP_DISPLAY_NAME,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = AboutOffWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "v${versionInfo.versionName} (Build ${versionInfo.versionCode})",
                                style = MaterialTheme.typography.labelMedium,
                                color = AboutSilver,
                                modifier = Modifier.testTag("about_version_text"),
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isVip) AboutVioletAccent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isVip) AboutVioletSoft.copy(alpha = 0.5f) else AboutBorderSubtle
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isVip) Icons.Filled.Verified else Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = if (isVip) AboutVioletSoft else AboutSilver,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = membership.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isVip) AboutOffWhite else AboutSilver,
                                        modifier = Modifier.testTag("about_membership_badge"),
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = AboutBorderSubtle.copy(alpha = 0.7f))

                // Body section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AboutCardSurface,
                        border = BorderStroke(1.dp, AboutBorderSubtle.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Filled.Person,
                                contentDescription = null,
                                tint = AboutVioletSoft,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profileName.ifBlank { "N Manager User" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AboutOffWhite,
                                )
                                Text(
                                    text = "Owner: ${NManagerAboutMetadata.OWNER_NAME} • ${membership.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AboutSilver,
                                )
                            }
                        }
                    }

                    Text(
                        text = membership.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = AboutSilver,
                    )

                    // Official Telegram Channel & Owner actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val ok = VipManager.openExternalUrl(context, VipManager.TELEGRAM_CHANNEL_URL)
                                if (!ok) onOpenUrlFallback("Open ${VipManager.TELEGRAM_CHANNEL_URL}")
                            },
                            border = BorderStroke(1.dp, AboutBorderSubtle),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AboutOffWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("about_telegram_channel_btn"),
                        ) {
                            Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp), tint = AboutVioletSoft)
                            Spacer(Modifier.width(6.dp))
                            Text("Channel", fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                val ok = VipManager.openExternalUrl(context, VipManager.OWNER_TELEGRAM_URL)
                                if (!ok) onOpenUrlFallback("Open ${VipManager.OWNER_TELEGRAM_URL}")
                            },
                            border = BorderStroke(1.dp, AboutVioletAccent.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AboutVioletSoft),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("about_contact_owner_btn"),
                        ) {
                            Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp), tint = AboutVioletSoft)
                            Spacer(Modifier.width(6.dp))
                            Text("Owner ${VipManager.OWNER_TELEGRAM_HANDLE}", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    HorizontalDivider(color = AboutBorderSubtle.copy(alpha = 0.7f))

                    // Expandable About & Build Info section
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { aboutExpanded = !aboutExpanded }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                            .testTag("about_expand_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            tint = AboutVioletSoft,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "About N Manager & Build Info",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AboutOffWhite,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            if (aboutExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (aboutExpanded) "Collapse details" else "Expand details",
                            tint = AboutSilver,
                        )
                    }

                    AnimatedVisibility(visible = aboutExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AboutCardSurface)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = NManagerAboutMetadata.SHORT_TAGLINE,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = AboutVioletSoft,
                            )
                            Text(
                                text = NManagerAboutMetadata.DESCRIPTION,
                                style = MaterialTheme.typography.bodySmall,
                                color = AboutSilver,
                            )
                            Spacer(Modifier.height(2.dp))
                            AboutMetaRow("Package", versionInfo.packageName)
                            AboutMetaRow("Version", versionInfo.versionName)
                            AboutMetaRow("Build", versionInfo.versionCode.toString())
                            AboutMetaRow("Android", "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                            AboutMetaRow("Device", deviceModel)
                            AboutMetaRow("ABI", primaryAbi)
                            if (NManagerAboutMetadata.CONFIGURED_SUPPORT_EMAIL.isNotBlank()) {
                                AboutMetaRow("Support", NManagerAboutMetadata.CONFIGURED_SUPPORT_EMAIL)
                            }
                            if (NManagerAboutMetadata.CONFIGURED_WEBSITE_URL.isNotBlank()) {
                                AboutMetaRow("Website", NManagerAboutMetadata.CONFIGURED_WEBSITE_URL)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            colors = ButtonDefaults.textButtonColors(contentColor = AboutVioletSoft),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("premium_about_done_btn"),
                        ) {
                            Text("Close", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = AboutSilver,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = AboutOffWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
