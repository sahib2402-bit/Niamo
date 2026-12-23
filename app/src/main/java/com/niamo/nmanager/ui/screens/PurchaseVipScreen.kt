package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.vip.VipActivationResult
import com.niamo.nmanager.vip.VipManager
import com.niamo.nmanager.vip.VipMembershipState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val VipViolet = Color(0xFF7C3AED)
private val VipVioletSoft = Color(0xFF8B5CF6)
private val VipVioletGlow = Color(0xFFC4B5FD)
private val VipDarkCard = Color(0xFF171422)
private val VipDarkCardElevated = Color(0xFF211C31)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseVipScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit
) {
    BackHandler {
        VipManager.clearUnlockPrompt()
        onBack()
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by VipManager.status.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val codeFocusRequester = remember { FocusRequester() }

    var codeInput by remember { mutableStateOf("") }
    var maskCode by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }

    LaunchedEffect(context) {
        VipManager.loadStatus(context)
    }

    val isVipActive = status.state == VipMembershipState.VIP_ACTIVE && VipManager.isVipActiveNow(status)
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.45f || isSystemInDarkTheme()

    val heroBgBrush = if (isDarkSurface) {
        Brush.linearGradient(listOf(Color(0xFF1B162C), Color(0xFF2C1E4F)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFF5F1FF), Color(0xFFEAE1FF)))
    }
    val heroText = if (isDarkSurface) Color(0xFFF5F3FF) else Color(0xFF1E1636)
    val heroSub = if (isDarkSurface) Color(0xFFC4B5FD) else Color(0xFF5B4A8A)
    val heroBorder = if (isVipActive) VipVioletSoft.copy(alpha = 0.65f) else VipViolet.copy(alpha = 0.30f)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            VipManager.clearUnlockPrompt()
                            onBack()
                        },
                        modifier = Modifier.testTag("vip_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            if (isVipActive) "N Manager VIP" else "Purchase VIP",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = status.state.displayLabel +
                                if (isVipActive) " • ${status.tierName}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isVipActive) VipVioletSoft else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("vip_topbar_status")
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Contextual locked-feature banner when Free User tapped a VIP feature
            if (!isVipActive && status.lockedPromptFeature != null) {
                item(key = "locked_banner") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VipViolet.copy(alpha = if (isDarkSurface) 0.22f else 0.10f),
                        border = BorderStroke(1.dp, VipVioletSoft.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vip_locked_feature_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = VipVioletSoft,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${status.lockedPromptFeature} is VIP-Exclusive",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = VipManager.LOCKED_FEATURE_MESSAGE,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // White & Violet Membership Hero Card (replaces harsh blue gradient)
            item(key = "hero_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, heroBorder),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(heroBgBrush)
                            .padding(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isVipActive) VipViolet.copy(alpha = 0.25f)
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when (status.state) {
                                            VipMembershipState.VIP_ACTIVE -> Icons.Filled.Verified
                                            VipMembershipState.VIP_EXPIRED,
                                            VipMembershipState.ACTIVATION_REQUIRED -> Icons.Filled.Warning
                                            VipMembershipState.FREE -> Icons.Filled.Star
                                        },
                                        contentDescription = "Membership status",
                                        tint = if (isVipActive) VipVioletSoft else heroSub,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when (status.state) {
                                            VipMembershipState.VIP_ACTIVE -> "N Manager VIP Active"
                                            VipMembershipState.VIP_EXPIRED -> "VIP Membership Expired"
                                            VipMembershipState.ACTIVATION_REQUIRED -> "Activation Required"
                                            VipMembershipState.FREE -> "N Manager VIP"
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = heroText,
                                        modifier = Modifier.testTag("vip_hero_title")
                                    )
                                    Text(
                                        text = when (status.state) {
                                            VipMembershipState.VIP_ACTIVE -> "Thanks For Purchase VIP • ${status.tierName}"
                                            VipMembershipState.VIP_EXPIRED -> "Renew with the owner to restore VIP access"
                                            VipMembershipState.ACTIVATION_REQUIRED -> "Previous record unverified — please activate"
                                            VipMembershipState.FREE -> "Status: Free User • Upgrade anytime"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = heroSub
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isVipActive) VipViolet else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = if (isVipActive) "VIP ACTIVE" else status.state.badgeLabel.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isVipActive) Color.White else heroText,
                                    modifier = Modifier
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        .testTag("vip_status_pill")
                                )
                            }

                            if (isVipActive) {
                                val activatedDate = remember(status.activatedAtMs) {
                                    if (status.activatedAtMs > 0L) {
                                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(status.activatedAtMs))
                                    } else "Verified"
                                }
                                val expiryLabel = remember(status.expiresAtMs) {
                                    val exp = status.expiresAtMs
                                    if (exp == null) "Lifetime"
                                    else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(exp))
                                }
                                HorizontalDivider(color = heroBorder.copy(alpha = 0.45f))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("Activated", style = MaterialTheme.typography.labelSmall, color = heroSub)
                                        Text(activatedDate, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = heroText)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Expiration", style = MaterialTheme.typography.labelSmall, color = heroSub)
                                        Text(expiryLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = heroText)
                                    }
                                }
                            } else if (status.lastMessage.isNotBlank()) {
                                Text(
                                    text = status.lastMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            // Dedicated State Card: VIP ACTIVE vs FREE/EXPIRED/ACTIVATION_REQUIRED
            if (isVipActive) {
                item(key = "active_membership_card") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDarkSurface) VipDarkCard else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(1.dp, VipVioletSoft.copy(alpha = 0.40f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Membership Verified",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isDarkSurface) VipVioletGlow else VipViolet
                            )
                            Text(
                                text = "Thanks For Purchase VIP! Every VIP-exclusive tool, theme, logo, font, animation pack, music player, and game is unlocked on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {},
                                    enabled = false,
                                    colors = ButtonDefaults.buttonColors(
                                        disabledContainerColor = VipViolet.copy(alpha = 0.18f),
                                        disabledContentColor = if (isDarkSurface) VipVioletGlow else VipViolet
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("vip_already_purchased_btn")
                                ) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Already Purchased", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val opened = VipManager.openExternalUrl(context, VipManager.OWNER_TELEGRAM_URL)
                                        if (!opened) onMessage("Visit ${VipManager.OWNER_TELEGRAM_URL} in your browser.")
                                    },
                                    border = BorderStroke(1.dp, VipVioletSoft.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("vip_contact_owner_btn")
                                ) {
                                    Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Contact Owner", maxLines = 1)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isDarkSurface) VipDarkCardElevated else VipViolet.copy(alpha = 0.08f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.Verified, contentDescription = null, tint = VipVioletSoft, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "VIP Active • Tier: ${status.tierName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.testTag("vip_active_summary_badge")
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Free / Expired / Activation Required Actions
                item(key = "purchase_activation_card") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDarkSurface) VipDarkCard else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Get or Activate VIP",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            listState.animateScrollToItem(1)
                                            runCatching { codeFocusRequester.requestFocus() }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VipViolet,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("vip_buy_now_btn")
                                ) {
                                    Icon(Icons.Filled.ShoppingCartCheckout, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Buy Now", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val opened = VipManager.openExternalUrl(context, VipManager.OWNER_TELEGRAM_URL)
                                        if (!opened) onMessage("Visit ${VipManager.OWNER_TELEGRAM_URL} in your browser.")
                                    },
                                    border = BorderStroke(1.dp, VipVioletSoft.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("vip_contact_owner_btn")
                                ) {
                                    Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Contact Owner", maxLines = 1)
                                }
                            }

                            OutlinedTextField(
                                value = codeInput,
                                onValueChange = {
                                    codeInput = it
                                    feedback = null
                                },
                                label = { Text("Activation Code") },
                                singleLine = true,
                                visualTransformation = if (maskCode) PasswordVisualTransformation() else VisualTransformation.None,
                                trailingIcon = {
                                    IconButton(onClick = { maskCode = !maskCode }) {
                                        Icon(
                                            imageVector = Icons.Filled.LockOpen,
                                            contentDescription = "Toggle code visibility"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(codeFocusRequester)
                                    .testTag("vip_code_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        when (val res = VipManager.activateWithCode(context, codeInput)) {
                                            is VipActivationResult.Activated -> {
                                                codeInput = ""
                                                feedbackIsError = false
                                                feedback = res.status.lastMessage
                                                onMessage("VIP activated! Welcome to N Manager VIP.")
                                            }
                                            is VipActivationResult.Error -> {
                                                feedbackIsError = true
                                                feedback = res.reason
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VipViolet,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("vip_activate_btn")
                                ) {
                                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Activate VIP", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val restored = VipManager.restoreVip(context)
                                        feedbackIsError = !restored.isActive
                                        feedback = restored.lastMessage
                                        onMessage(restored.lastMessage)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("vip_restore_btn")
                                ) {
                                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Restore VIP", maxLines = 1)
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    val opened = VipManager.openExternalUrl(context, VipManager.OWNER_TELEGRAM_URL)
                                    if (!opened) onMessage("Open ${VipManager.OWNER_TELEGRAM_URL} to purchase from the owner.")
                                },
                                border = BorderStroke(1.dp, VipVioletSoft.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("vip_purchase_from_owner_btn")
                            ) {
                                Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Purchase from Owner (${VipManager.OWNER_TELEGRAM_HANDLE})")
                            }

                            AnimatedVisibility(visible = feedback != null) {
                                feedback?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (feedbackIsError) MaterialTheme.colorScheme.error else VipVioletSoft,
                                        modifier = Modifier.testTag("vip_feedback_text")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Benefits Comparison Card
            item(key = "benefits_card") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDarkSurface) VipDarkCard else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isVipActive) "Your Unlocked VIP Benefits" else "VIP-Exclusive Features",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isDarkSurface) VipVioletGlow else VipViolet
                        )
                        VipManager.vipExclusiveFeatures.forEach { feat ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isVipActive) Icons.Filled.CheckCircle else Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = if (isDarkSurface) VipVioletGlow else VipViolet,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(feat, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "Always Free Core Features",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        VipManager.alwaysFreeFeatures.forEach { feat ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(feat, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            // Honest verification note
            item(key = "verification_note") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Verification Note: N Manager does not process in-app card payments or fake payment confirmations. Obtain an activation code directly from the owner (${VipManager.OWNER_TELEGRAM_HANDLE}). Offline verification checks a salted SHA-256 digest with an integrity proof stored via Android Keystore encryption where available; for full tamper resistance against APK modification, server-side or signed license tokens are recommended.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}
