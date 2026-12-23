package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.vip.VipActivationResult
import com.niamo.nmanager.vip.VipManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseVipScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val status by VipManager.status.collectAsStateWithLifecycle()

    var codeInput by remember { mutableStateOf("") }
    var showCodeField by remember { mutableStateOf(false) }
    var maskCode by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }

    LaunchedEffect(context) {
        VipManager.loadStatus(context)
    }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("vip_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Purchase VIP", fontWeight = FontWeight.Bold)
                        Text(
                            if (status.isActive) "Active: ${status.tierName}" else "Membership & Activation",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Premium White & Violet Hero Status Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.linearGradient(listOf(primary, secondary)))
                            .padding(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(
                                    imageVector = if (status.isActive) Icons.Default.Verified else Icons.Default.Star,
                                    contentDescription = "VIP badge",
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                                Column {
                                    Text(
                                        text = if (status.isActive) "N Manager VIP Active" else "Unlock N Manager VIP",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = if (status.isActive) status.tierName else "All existing core tools remain free forever",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.9f)
                                    )
                                }
                            }
                            if (status.isActive) {
                                val activatedDate = remember(status.activatedAtMs) {
                                    if (status.activatedAtMs > 0L) {
                                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(status.activatedAtMs))
                                    } else "Verified"
                                }
                                Text(
                                    "Activated: $activatedDate  •  Expiration: ${if (status.expiresAtMs == null) "Lifetime" else "Active"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Primary Actions
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Activation & Purchase", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showCodeField = true },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("vip_buy_now_btn")
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Buy Now")
                            }
                            OutlinedButton(
                                onClick = {
                                    val opened = VipManager.openExternalUrl(context, VipManager.OWNER_TELEGRAM_URL)
                                    if (!opened) onMessage("Visit ${VipManager.OWNER_TELEGRAM_URL} in your browser.")
                                },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("vip_contact_owner_btn")
                            ) {
                                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Contact Owner")
                            }
                        }

                        if (showCodeField || !status.isActive) {
                            OutlinedTextField(
                                value = codeInput,
                                onValueChange = {
                                    codeInput = it
                                    feedback = null
                                },
                                label = { Text("Enter Activation Code") },
                                singleLine = true,
                                visualTransformation = if (maskCode) PasswordVisualTransformation() else VisualTransformation.None,
                                trailingIcon = {
                                    IconButton(onClick = { maskCode = !maskCode }) {
                                        Icon(Icons.Default.LockOpen, contentDescription = "Toggle code visibility")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("vip_code_input")
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        when (val res = VipManager.activateWithCode(context, codeInput)) {
                                            is VipActivationResult.Activated -> {
                                                codeInput = ""
                                                feedbackIsError = false
                                                feedback = res.status.lastMessage
                                                onMessage("VIP activated!")
                                            }
                                            is VipActivationResult.Error -> {
                                                feedbackIsError = true
                                                feedback = res.reason
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("vip_activate_btn")
                                ) {
                                    Text("Activate VIP")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val restored = VipManager.restoreVip(context)
                                        feedbackIsError = !restored.isActive
                                        feedback = restored.lastMessage
                                        onMessage(restored.lastMessage)
                                    },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("vip_restore_btn")
                                ) {
                                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Restore VIP")
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val opened = VipManager.openExternalUrl(context, VipManager.OWNER_TELEGRAM_URL)
                                if (!opened) onMessage("Open ${VipManager.OWNER_TELEGRAM_URL} to purchase from the owner.")
                            },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("vip_purchase_from_owner_btn")
                        ) {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Purchase from Owner (${VipManager.OWNER_TELEGRAM_HANDLE})")
                        }

                        feedback?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (feedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // VIP Benefits
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("VIP-Exclusive Benefits", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = primary)
                        VipManager.vipExclusiveFeatures.forEach { feat ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = primary, modifier = Modifier.size(18.dp))
                                Text(feat, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Always Free Core Features", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        VipManager.alwaysFreeFeatures.forEach { feat ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                                Text(feat, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            // Honest offline verification disclosure
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Payment Note: N Manager does not process in-app card payments or fake payment confirmations. Contact the owner on Telegram (${VipManager.OWNER_TELEGRAM_HANDLE}) to obtain an activation code. Offline code verification uses salted SHA-256 hashing stored with Android Keystore encryption where available; for full tamper resistance against APK modification, server-side or signed license tokens are recommended.",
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
