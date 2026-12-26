package com.niamo.nmanager.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.cos
import kotlin.math.sin

private val DeepVioletCharcoal = Color(0xFF14111E)
private val SoftVioletAccent = Color(0xFF8B5CF6)
private val LightVioletAccent = Color(0xFFC4B5FD)
private val MutedSilver = Color(0xFFB4B0C2)

@Composable
fun VipPurchaseSuccessDialog(
    onDismiss: () -> Unit
) {
    val perfPolicy = com.niamo.nmanager.performance.LocalPerformancePolicy.current
    val entrance = remember { Animatable(if (perfPolicy.reduceAnimations) 1f else 0f) }
    LaunchedEffect(perfPolicy.reduceAnimations) {
        if (perfPolicy.reduceAnimations) entrance.snapTo(1f)
        else entrance.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
    }

    val phase = if (perfPolicy.disableParticles) {
        0f
    } else {
        val shimmerTransition = rememberInfiniteTransition(label = "vip_success_particles")
        val animated by shimmerTransition.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vip_particle_phase"
        )
        animated
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = DeepVioletCharcoal,
            border = BorderStroke(1.dp, SoftVioletAccent.copy(alpha = 0.45f)),
            shadowElevation = if (perfPolicy.disableBlurAndShadows) 0.dp else 18.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .alpha(entrance.value)
                .scale(0.90f + 0.10f * entrance.value)
                .testTag("vip_purchase_success_dialog")
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // Soft ambient light & subtle drifting particles (skipped in Smart/Extreme Performance Mode)
                if (!perfPolicy.disableParticles) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    SoftVioletAccent.copy(alpha = 0.22f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.20f),
                                radius = size.minDimension * 0.72f
                            )
                        )
                        val seeds = listOf(
                            Triple(0.14f, 0.16f, 2.8f),
                            Triple(0.84f, 0.18f, 3.2f),
                            Triple(0.22f, 0.42f, 2.2f),
                            Triple(0.80f, 0.46f, 2.5f),
                            Triple(0.12f, 0.72f, 2.0f),
                            Triple(0.88f, 0.76f, 2.8f),
                            Triple(0.38f, 0.12f, 1.9f),
                            Triple(0.64f, 0.14f, 2.2f)
                        )
                        seeds.forEachIndexed { idx, (fx, fy, r) ->
                            val angle = phase + idx * 0.9f
                            val dx = cos(angle) * 6f
                            val dy = sin(angle) * 5f
                            val alpha = 0.28f + 0.26f * ((sin(angle * 1.5f) + 1f) * 0.5f)
                            drawCircle(
                                color = if (idx % 2 == 0) LightVioletAccent.copy(alpha = alpha) else Color.White.copy(alpha = alpha * 0.7f),
                                radius = r.dp.toPx(),
                                center = Offset(size.width * fx + dx, size.height * fy + dy)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .testTag("vip_success_close_x_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close thank you dialog",
                        tint = MutedSilver
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(SoftVioletAccent.copy(alpha = 0.35f), Color.White.copy(alpha = 0.14f))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Verified,
                            contentDescription = "VIP Activated",
                            tint = LightVioletAccent,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Text(
                        text = "Thanks For Purchasing N Manager VIP!",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = 26.sp,
                        modifier = Modifier.testTag("vip_success_title")
                    )

                    Text(
                        text = "Thank you for standing beside N Manager and supporting its journey. Your support means a lot and helps us continue improving N Manager with new features and better experiences. Welcome to the VIP family!",
                        color = MutedSilver,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SoftVioletAccent.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, LightVioletAccent.copy(alpha = 0.28f))
                    ) {
                        Text(
                            text = "-𝐍𝐢𝐚𝐦𝐨-| 💮",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SoftVioletAccent,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("vip_success_confirm_btn")
                    ) {
                        Text("Explore VIP Features", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
