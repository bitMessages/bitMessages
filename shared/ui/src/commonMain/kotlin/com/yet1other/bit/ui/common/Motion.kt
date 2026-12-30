package com.yet1other.bit.ui.common

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import com.yet1other.bit.resources.LocalReduceMotion
import com.yet1other.bit.resources.ReducedMotionScheme

/**
 * True when the platform asks for less motion: Android "Remove animations" (animator duration scale 0), iOS Reduce
 * Motion. Follows the setting while the app runs. Call it once (App.kt) and pass it to AppTheme; components read
 * [rememberAppMotion] instead.
 */
@Composable internal expect fun rememberReduceMotion(): Boolean

/**
 * Animation specs from MaterialTheme.motionScheme that also honour reduce motion (A11y-motion canvas): spatial motion
 * snaps, effects become linear fades of 150 ms or less, enter/exit transitions fade only.
 */
@Immutable
internal class AppMotion(val reduceMotion: Boolean, private val scheme: MotionScheme) {

    fun <T> fastSpatial(): FiniteAnimationSpec<T> = if (reduceMotion) snap() else scheme.fastSpatialSpec()

    fun <T> defaultSpatial(): FiniteAnimationSpec<T> = if (reduceMotion) snap() else scheme.defaultSpatialSpec()

    fun <T> slowSpatial(): FiniteAnimationSpec<T> = if (reduceMotion) snap() else scheme.slowSpatialSpec()

    fun <T> fastEffects(): FiniteAnimationSpec<T> =
        if (reduceMotion) reducedFade(ReducedMotionScheme.FastFadeMillis) else scheme.fastEffectsSpec()

    fun <T> defaultEffects(): FiniteAnimationSpec<T> = if (reduceMotion) reducedFade() else scheme.defaultEffectsSpec()

    fun <T> slowEffects(): FiniteAnimationSpec<T> = if (reduceMotion) reducedFade() else scheme.slowEffectsSpec()

    /** A state change that must still be seen (status icon swap): instant under reduce motion. */
    fun <T> stateChange(): FiniteAnimationSpec<T> = if (reduceMotion) snap() else scheme.fastEffectsSpec()

    /** Plain fade in (expressive fast effects); 150 ms linear under reduce motion. */
    fun fadeEnter(): EnterTransition =
        fadeIn(if (reduceMotion) reducedFade<Float>() else scheme.fastEffectsSpec<Float>())

    fun fadeExit(): ExitTransition =
        fadeOut(if (reduceMotion) reducedFade<Float>() else scheme.fastEffectsSpec<Float>())

    /** Reaction pop: scale 0.4 to 1 on the expressive fast spring, with a fade. */
    fun popEnter(): EnterTransition =
        if (reduceMotion) {
            fadeIn(reducedFade())
        } else {
            scaleIn(scheme.fastSpatialSpec(), initialScale = 0.4f) + fadeIn(scheme.fastEffectsSpec())
        }

    fun popExit(): ExitTransition =
        if (reduceMotion) {
            fadeOut(reducedFade())
        } else {
            scaleOut(scheme.fastSpatialSpec(), targetScale = 0.4f) + fadeOut(scheme.fastEffectsSpec())
        }

    /** A new message rises [offsetPx] from below (expressive default spatial) and fades in. */
    fun riseEnter(offsetPx: Int): EnterTransition =
        if (reduceMotion) {
            fadeIn(reducedFade())
        } else {
            slideInVertically(scheme.defaultSpatialSpec<IntOffset>()) { offsetPx } +
                scaleIn(scheme.defaultSpatialSpec(), initialScale = 0.96f) +
                fadeIn(scheme.defaultEffectsSpec())
        }

    /** Snackbar and toast: enter from 16 dp ([offsetPx]) lower with a fade. */
    fun snackEnter(offsetPx: Int): EnterTransition =
        if (reduceMotion) {
            fadeIn(reducedFade())
        } else {
            slideInVertically(scheme.defaultSpatialSpec<IntOffset>()) { offsetPx } + fadeIn(scheme.defaultEffectsSpec())
        }

    fun snackExit(offsetPx: Int): ExitTransition =
        if (reduceMotion) {
            fadeOut(reducedFade())
        } else {
            slideOutVertically(scheme.fastSpatialSpec<IntOffset>()) { offsetPx } + fadeOut(scheme.fastEffectsSpec())
        }

    /** Menus and dialogs: scale 0.85 to 1 from the anchor with a fade; 100 ms fade under reduce motion. */
    fun menuEnter(): EnterTransition =
        if (reduceMotion) {
            fadeIn(reducedFade(ReducedMotionScheme.FastFadeMillis))
        } else {
            scaleIn(scheme.fastSpatialSpec(), initialScale = 0.85f) + fadeIn(scheme.fastEffectsSpec())
        }

    fun menuExit(): ExitTransition =
        if (reduceMotion) {
            fadeOut(reducedFade(ReducedMotionScheme.FastFadeMillis))
        } else {
            scaleOut(scheme.fastSpatialSpec(), targetScale = 0.85f) + fadeOut(scheme.fastEffectsSpec())
        }

    private fun <T> reducedFade(millis: Int = ReducedMotionScheme.FadeMillis): FiniteAnimationSpec<T> =
        tween(millis, easing = LinearEasing)
}

/** The [AppMotion] for the current theme. Cheap: reads AppTheme's reduce-motion flag, no platform calls. */
@Composable
internal fun rememberAppMotion(): AppMotion {
    val reduce = LocalReduceMotion.current
    val scheme = MaterialTheme.motionScheme
    return remember(reduce, scheme) { AppMotion(reduce, scheme) }
}
