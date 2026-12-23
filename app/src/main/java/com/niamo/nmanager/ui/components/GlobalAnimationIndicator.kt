package com.niamo.nmanager.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.settings.ProgressbarAnimationStyle
import com.niamo.nmanager.ui.theme.LocalReduceAnimations
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class GlobalAnimationConfig(
    val style: ProgressbarAnimationStyle = ProgressbarAnimationStyle.WAVE_FLOW,
    val speed: Float = 1.0f,
    val intensity: Float = 0.85f,
    val colorHex: Long = 0xFF7C3AED
)

val LocalGlobalAnimationConfig = compositionLocalOf { GlobalAnimationConfig() }

/**
 * Shared global animated progress bar rendered consistently across APK extraction, analysis,
 * signing, protection, rebuilding, OCR, cleaner, and settings previews.
 *
 * Implements 10 genuinely distinct visual animations driven by [GlobalAnimationConfig].
 */
@Composable
fun GlobalAnimationBar(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    height: Dp = 10.dp,
    styleOverride: ProgressbarAnimationStyle? = null,
    speedOverride: Float? = null,
    intensityOverride: Float? = null,
    colorOverride: Color? = null
) {
    val cfg = LocalGlobalAnimationConfig.current
    val reduceMotion = LocalReduceAnimations.current
    val style = styleOverride ?: cfg.style
    val speed = (speedOverride ?: cfg.speed).coerceIn(0.3f, 3.0f)
    val intensity = (intensityOverride ?: cfg.intensity).coerceIn(0.15f, 1.0f)
    val accent = colorOverride ?: Color(cfg.colorHex)
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    val phase = if (reduceMotion) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "global_anim_bar")
        val durationMs = (1400f / speed).toInt().coerceIn(320, 4200)
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "global_anim_phase"
        )
        p
    }

    val clampedProgress = progress?.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val fillW = if (clampedProgress != null) (w * clampedProgress).coerceAtLeast(if (clampedProgress > 0f) h else 0f) else w
        val radius = CornerRadius(h, h)

        // Track
        drawRoundRect(color = trackColor, size = Size(w, h), cornerRadius = radius)
        if (fillW <= 0f && clampedProgress != null) return@Canvas

        when (style) {
            ProgressbarAnimationStyle.WAVE_FLOW -> {
                val path = Path()
                val amp = h * 0.34f * intensity
                val steps = 28
                for (i in 0..steps) {
                    val x = (i.toFloat() / steps) * fillW
                    val y = cy + sin((i.toFloat() / steps * 4f * PI + phase * 2f * PI)).toFloat() * amp
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = accent,
                    style = Stroke(width = (h * 0.42f).coerceAtLeast(3f), cap = StrokeCap.Round)
                )
            }

            ProgressbarAnimationStyle.RIPPLE_EXPAND -> {
                val count = 3
                for (i in 0 until count) {
                    val t = (phase + i.toFloat() / count) % 1f
                    val ringW = fillW * (0.15f + 0.85f * t)
                    drawRoundRect(
                        color = accent.copy(alpha = ((1f - t) * intensity).coerceIn(0.08f, 1f)),
                        topLeft = Offset((fillW - ringW) / 2f, 0f),
                        size = Size(ringW, h),
                        cornerRadius = radius
                    )
                }
            }

            ProgressbarAnimationStyle.PULSE_GLOW -> {
                val pulse = 0.35f + 0.65f * abs(sin(phase * PI)).toFloat()
                drawRoundRect(
                    color = accent.copy(alpha = (0.35f * pulse * intensity).coerceIn(0.1f, 0.55f)),
                    size = Size(fillW, h),
                    cornerRadius = radius
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(accent.copy(alpha = 0.55f), accent, accent.copy(alpha = 0.55f))
                    ),
                    topLeft = Offset(0f, h * (1f - pulse) * 0.25f),
                    size = Size(fillW, (h * (0.5f + 0.5f * pulse)).coerceAtLeast(2f)),
                    cornerRadius = radius
                )
            }

            ProgressbarAnimationStyle.LIQUID_MOTION -> {
                val blobs = 5
                val blobSpacing = fillW / blobs
                for (i in 0..blobs) {
                    val bx = (i * blobSpacing + phase * fillW) % fillW.coerceAtLeast(1f)
                    val br = h * (0.45f + 0.25f * sin(phase * 2f * PI + i).toFloat()) * intensity
                    drawCircle(
                        color = if (i % 2 == 0) accent else accent.copy(alpha = 0.72f),
                        radius = br.coerceAtLeast(2f),
                        center = Offset(bx, cy)
                    )
                }
            }

            ProgressbarAnimationStyle.RGB_FLOW -> {
                val colors = listOf(
                    Color(0xFFFF3B6B), Color(0xFFFFB020), Color(0xFF22C55E),
                    Color(0xFF06B6D4), Color(0xFF7C3AED), Color(0xFFFF3B6B)
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = colors,
                        startX = -w * phase,
                        endX = w * (2f - phase)
                    ),
                    size = Size(fillW, h),
                    cornerRadius = radius,
                    alpha = intensity
                )
            }

            ProgressbarAnimationStyle.AURORA_WAVE -> {
                val aurora = listOf(
                    Color(0xFF7C3AED), Color(0xFF00E5FF),
                    Color(0xFF34D399), Color(0xFFA78BFA), Color(0xFF7C3AED)
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = aurora,
                        startX = -w * phase * 1.4f,
                        endX = w * (1.8f - phase)
                    ),
                    size = Size(fillW, h),
                    cornerRadius = radius,
                    alpha = (0.65f + 0.35f * sin(phase * 2f * PI).toFloat()) * intensity
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.35f * intensity),
                    radius = h * 1.1f,
                    center = Offset(fillW * phase, cy)
                )
            }

            ProgressbarAnimationStyle.PARTICLE_FLOW -> {
                drawRoundRect(
                    color = accent.copy(alpha = 0.25f),
                    size = Size(fillW, h),
                    cornerRadius = radius
                )
                val count = 8
                for (i in 0 until count) {
                    val t = (phase + i.toFloat() / count) % 1f
                    val px = t * fillW
                    val py = cy + sin(t * 6f * PI + i).toFloat() * (h * 0.28f)
                    val pr = (h * (0.22f + 0.26f * abs(cos(t * PI)).toFloat())) * intensity
                    drawCircle(
                        color = accent.copy(alpha = (0.5f + 0.5f * (1f - t)).coerceIn(0.2f, 1f)),
                        radius = pr.coerceAtLeast(2f),
                        center = Offset(px, py)
                    )
                }
            }

            ProgressbarAnimationStyle.NEON_SWEEP -> {
                val beamW = (w * 0.30f).coerceAtLeast(h * 2f)
                val startX = (fillW + beamW) * phase - beamW
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, accent.copy(alpha = 0.55f), Color.White, accent, Color.Transparent),
                        startX = startX,
                        endX = startX + beamW
                    ),
                    size = Size(fillW, h),
                    cornerRadius = radius,
                    alpha = intensity
                )
            }

            ProgressbarAnimationStyle.SOFT_BOUNCE -> {
                val dots = 5
                val step = fillW / (dots + 1)
                for (i in 1..dots) {
                    val bounce = abs(sin((phase * 2f * PI) - i * 0.55)).toFloat()
                    val r = (h * (0.28f + 0.26f * bounce) * intensity).coerceAtLeast(2.2f)
                    drawCircle(
                        color = accent.copy(alpha = (0.45f + 0.55f * bounce).coerceIn(0.2f, 1f)),
                        radius = r,
                        center = Offset(step * i, cy - bounce * h * 0.14f)
                    )
                }
            }

            ProgressbarAnimationStyle.SHIMMER_FLOW -> {
                drawRoundRect(
                    color = accent.copy(alpha = 0.38f * intensity),
                    size = Size(fillW, h),
                    cornerRadius = radius
                )
                val shimmerStart = (fillW * 1.4f) * phase - fillW * 0.4f
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            accent.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.72f),
                            accent.copy(alpha = 0.85f),
                            Color.Transparent
                        ),
                        startX = shimmerStart,
                        endX = shimmerStart + fillW * 0.4f
                    ),
                    size = Size(fillW, h),
                    cornerRadius = radius
                )
            }
        }
    }
}

/**
 * Compact circular/radial animated loader driven by the active [GlobalAnimationConfig].
 * Replaces generic CircularProgressIndicator spinners throughout N Manager.
 */
@Composable
fun GlobalAnimationLoader(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    styleOverride: ProgressbarAnimationStyle? = null,
    colorOverride: Color? = null
) {
    val cfg = LocalGlobalAnimationConfig.current
    val reduceMotion = LocalReduceAnimations.current
    val style = styleOverride ?: cfg.style
    val speed = cfg.speed.coerceIn(0.3f, 3.0f)
    val intensity = cfg.intensity.coerceIn(0.2f, 1.0f)
    val accent = colorOverride ?: Color(cfg.colorHex)

    val phase = if (reduceMotion) {
        0.25f
    } else {
        val transition = rememberInfiniteTransition(label = "global_anim_loader")
        val durationMs = (1200f / speed).toInt().coerceIn(300, 3600)
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "global_loader_phase"
        )
        p
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val c = Offset(w / 2f, h / 2f)
            val r = minOf(w, h) / 2f - 4f
            val strokeW = (minOf(w, h) * 0.11f).coerceIn(2.5f, 6f)

            when (style) {
                ProgressbarAnimationStyle.RIPPLE_EXPAND,
                ProgressbarAnimationStyle.PULSE_GLOW -> {
                    for (i in 0 until 2) {
                        val t = (phase + i * 0.5f) % 1f
                        drawCircle(
                            color = accent.copy(alpha = ((1f - t) * intensity).coerceIn(0.1f, 1f)),
                            radius = (r * (0.28f + 0.72f * t)).coerceAtLeast(2f),
                            center = c,
                            style = Stroke(width = strokeW)
                        )
                    }
                    drawCircle(color = accent, radius = r * 0.22f, center = c)
                }

                ProgressbarAnimationStyle.PARTICLE_FLOW,
                ProgressbarAnimationStyle.SOFT_BOUNCE,
                ProgressbarAnimationStyle.LIQUID_MOTION -> {
                    val count = 6
                    for (i in 0 until count) {
                        val angle = (i.toFloat() / count) * 2f * PI + phase * 2f * PI
                        val px = c.x + cos(angle).toFloat() * (r * 0.72f)
                        val py = c.y + sin(angle).toFloat() * (r * 0.72f)
                        val dotScale = 0.45f + 0.55f * ((i.toFloat() / count))
                        drawCircle(
                            color = accent.copy(alpha = (dotScale * intensity).coerceIn(0.2f, 1f)),
                            radius = (strokeW * dotScale * 0.95f).coerceAtLeast(2f),
                            center = Offset(px, py)
                        )
                    }
                }

                ProgressbarAnimationStyle.RGB_FLOW,
                ProgressbarAnimationStyle.AURORA_WAVE -> {
                    val sweepBrush = Brush.sweepGradient(
                        listOf(
                            Color(0xFF7C3AED), Color(0xFF06B6D4),
                            Color(0xFF10B981), Color(0xFFF59E0B),
                            Color(0xFFF43F5E), Color(0xFF7C3AED)
                        ),
                        center = c
                    )
                    drawArc(
                        brush = sweepBrush,
                        startAngle = phase * 360f,
                        sweepAngle = 250f,
                        useCenter = false,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }

                else -> {
                    drawCircle(
                        color = accent.copy(alpha = 0.2f),
                        radius = r,
                        center = c,
                        style = Stroke(width = strokeW)
                    )
                    drawArc(
                        color = accent,
                        startAngle = phase * 360f,
                        sweepAngle = 115f + 45f * abs(sin(phase * 2f * PI)).toFloat(),
                        useCenter = false,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}
