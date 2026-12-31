package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.yet1other.bit.ui.common.AppMotion

/**
 * Where the points of the gradient background are: one step further with each message you send ([sent] of them so far),
 * and still otherwise. The result is meant to be read while drawing.
 */
@Composable
internal fun rememberWallStep(sent: Int, moves: Boolean, motion: AppMotion): () -> Float {
    val step =
        animateFloatAsState(
            targetValue = wallStepOf(sent, moves, motion.reduceMotion).toFloat(),
            animationSpec = if (motion.reduceMotion) snap() else tween(STEP_MILLIS, easing = FastOutSlowInEasing),
            label = "wall",
        )
    return remember(step) { { step.value } }
}

/** [moves]: the background has points to move. Under reduce motion they stay in their first place. */
internal fun wallStepOf(sent: Int, moves: Boolean, reduceMotion: Boolean): Int = if (moves && !reduceMotion) sent else 0

private const val STEP_MILLIS = 600
