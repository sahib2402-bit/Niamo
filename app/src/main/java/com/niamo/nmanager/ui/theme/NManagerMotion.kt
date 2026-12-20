package com.niamo.nmanager.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

val LocalReduceAnimations = staticCompositionLocalOf { false }

/**
 * Adaptive lightweight motion specs targeting 60 FPS on supported hardware while respecting
 * Android's system animator scale, low-RAM device flags, and the user's Reduce Animations setting.
 */
object NManagerMotion {
    const val FAST_MS = 150
    const val STANDARD_MS = 220

    fun shouldReduceAnimations(context: Context, userReduceSetting: Boolean): Boolean {
        if (userReduceSetting) return true
        val scale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        if (scale <= 0.05f) return true
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return runCatching { am?.isLowRamDevice ?: false }.getOrDefault(false)
    }

    @Composable
    fun isReduced(): Boolean = LocalReduceAnimations.current

    fun <T> snappySpring(reduced: Boolean): AnimationSpec<T> =
        if (reduced) tween(durationMillis = 0)
        else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)

    fun <T> fastTween(reduced: Boolean): TweenSpec<T> =
        tween(durationMillis = if (reduced) 0 else FAST_MS)

    fun <T> standardTween(reduced: Boolean): TweenSpec<T> =
        tween(durationMillis = if (reduced) 0 else STANDARD_MS)

    fun pageTransition(reduced: Boolean) = if (reduced) {
        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
    } else {
        (fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(180))) togetherWith
            (fadeOut(tween(120)) + scaleOut(targetScale = 0.99f, animationSpec = tween(120)))
    }

    fun expandableEnter(reduced: Boolean) = if (reduced) {
        fadeIn(tween(0))
    } else {
        fadeIn(tween(FAST_MS)) + slideInVertically(tween(FAST_MS)) { -it / 10 }
    }

    fun expandableExit(reduced: Boolean) = if (reduced) {
        fadeOut(tween(0))
    } else {
        fadeOut(tween(110)) + slideOutVertically(tween(110)) { -it / 10 }
    }

    @Composable
    fun rememberLowRamFlag(): Boolean {
        val ctx = LocalContext.current
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return runCatching { am?.isLowRamDevice ?: false }.getOrDefault(false)
    }
}
