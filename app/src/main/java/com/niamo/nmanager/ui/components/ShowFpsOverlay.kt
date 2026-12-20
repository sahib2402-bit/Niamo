package com.niamo.nmanager.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.niamo.nmanager.performance.PerformanceMonitor
import com.niamo.nmanager.settings.NManagerSettings
import kotlin.math.roundToInt
import kotlin.math.sin

enum class FpsRgbMode(val label: String) {
    RAINBOW("RGB Rainbow"),
    FLOW("RGB Flow"),
    PULSE("RGB Pulse"),
    STATIC("Static Color"),
    CUSTOM("Custom RGB")
}

enum class FpsPositionPreset(val label: String) {
    TOP_LEFT("Top Left"),
    TOP_CENTER("Top Center"),
    TOP_RIGHT("Top Right"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_RIGHT("Bottom Right")
}

val MinecraftPixelFont = FontFamily(Font(R.font.press_start_2p, FontWeight.Normal))
val SilkscreenPixelFont = FontFamily(Font(R.font.silkscreen, FontWeight.Normal))

/**
 * Lightweight, draggable Minecraft-inspired RGB floating FPS overlay rendered inside N Manager.
 * Displays strictly real measurements from [PerformanceMonitor]. Zero overhead when disabled.
 */
@Composable
fun ShowFpsOverlay(settings: NManagerSettings, currentScreenName: String) {
    if (!settings.showFpsEnabled) return
    if (settings.fpsHideDuringBuild && PerformanceMonitor.isBuildingApk()) return
    val allowedScreens = remember(settings.fpsSelectedScreensCsv) {
        settings.fpsSelectedScreensCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    if (allowedScreens.isNotEmpty() && currentScreenName !in allowedScreens) return

    val snap by PerformanceMonitor.snapshot.collectAsStateWithLifecycle()
    val rgbMode = remember(settings.fpsRgbMode) {
        runCatching { FpsRgbMode.valueOf(settings.fpsRgbMode) }.getOrDefault(FpsRgbMode.RAINBOW)
    }
    val preset = remember(settings.fpsPositionPreset) {
        runCatching { FpsPositionPreset.valueOf(settings.fpsPositionPreset) }.getOrDefault(FpsPositionPreset.TOP_RIGHT)
    }

    val phase = if (rgbMode == FpsRgbMode.RAINBOW || rgbMode == FpsRgbMode.FLOW || rgbMode == FpsRgbMode.PULSE) {
        val inf = rememberInfiniteTransition(label = "fps_rgb")
        val anim by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (rgbMode == FpsRgbMode.FLOW) 3200 else 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "fps_rgb_phase"
        )
        anim
    } else 0f

    val glowColor = remember(rgbMode, phase, settings.fpsStaticColorHex, settings.fpsGlowIntensity) {
        val base = when (rgbMode) {
            FpsRgbMode.RAINBOW -> Color.hsv((phase * 360f) % 360f, 0.85f, 1f)
            FpsRgbMode.FLOW -> Color.hsv(((phase * 360f) + 210f) % 360f, 0.72f, 1f)
            FpsRgbMode.PULSE -> {
                val baseC = Color(settings.fpsStaticColorHex)
                val pulse = 0.55f + 0.45f * ((sin(phase * Math.PI * 2.0) + 1.0) / 2.0).toFloat()
                baseC.copy(alpha = pulse)
            }
            FpsRgbMode.STATIC, FpsRgbMode.CUSTOM -> Color(settings.fpsStaticColorHex)
        }
        base
    }

    val secondColor = remember(rgbMode, phase, glowColor) {
        when (rgbMode) {
            FpsRgbMode.RAINBOW, FpsRgbMode.FLOW -> Color.hsv(((phase * 360f) + 110f) % 360f, 0.78f, 1f)
            else -> glowColor.copy(alpha = 0.92f)
        }
    }

    val glowRadius = (settings.fpsGlowIntensity * 12f).coerceIn(0f, 16f)
    val shape = if (settings.fpsPixelFrame) RoundedCornerShape(3.dp) else RoundedCornerShape(10.dp)
    val fontSize = settings.fpsTextSizeSp.coerceIn(7, 16).sp
    val bgAlpha = settings.fpsBgAlpha.coerceIn(0.25f, 0.95f)

    val alignment = when (preset) {
        FpsPositionPreset.TOP_LEFT -> Alignment.TopStart
        FpsPositionPreset.TOP_CENTER -> Alignment.TopCenter
        FpsPositionPreset.TOP_RIGHT -> Alignment.TopEnd
        FpsPositionPreset.BOTTOM_LEFT -> Alignment.BottomStart
        FpsPositionPreset.BOTTOM_RIGHT -> Alignment.BottomEnd
    }

    var dragOffset by remember(preset) { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }

        Column(
            modifier = Modifier
                .align(alignment)
                .padding(horizontal = 12.dp, vertical = 56.dp)
                .offset {
                    IntOffset(
                        dragOffset.x.roundToInt().coerceIn(-maxW.toInt() + 80, maxW.toInt() - 80),
                        dragOffset.y.roundToInt().coerceIn(-maxH.toInt() + 80, maxH.toInt() - 80)
                    )
                }
                .pointerInput(preset) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        dragOffset += dragAmount
                    }
                }
                .shadow(elevation = (glowRadius * 0.5f).dp, shape = shape, ambientColor = glowColor, spotColor = glowColor)
                .background(Color(0xFF0E0B1A).copy(alpha = bgAlpha), shape)
                .border(width = if (settings.fpsPixelFrame) 2.dp else 1.25.dp, color = glowColor.copy(alpha = 0.85f), shape = shape)
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag("show_fps_overlay"),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "FPS: ${snap.currentFps}",
                style = TextStyle(
                    fontFamily = MinecraftPixelFont,
                    fontSize = fontSize,
                    color = glowColor,
                    shadow = Shadow(
                        color = glowColor.copy(alpha = 0.85f),
                        offset = Offset.Zero,
                        blurRadius = glowRadius
                    )
                )
            )
            Text(
                text = "AVG:${snap.averageFps} MIN:${snap.minFps} MAX:${snap.maxFps}",
                style = TextStyle(
                    fontFamily = SilkscreenPixelFont,
                    fontSize = (settings.fpsTextSizeSp - 1).coerceIn(7, 13).sp,
                    color = secondColor.copy(alpha = 0.92f)
                )
            )
            if (snap.isPaused) {
                Text(
                    text = "PAUSED",
                    style = TextStyle(
                        fontFamily = SilkscreenPixelFont,
                        fontSize = 8.sp,
                        color = Color(0xFFFFD54F)
                    )
                )
            }
        }
    }
}
