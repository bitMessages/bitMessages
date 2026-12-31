package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.yet1other.bit.feature.chat.main.ChatComponent.Model
import com.yet1other.bit.ui.common.AppMotion

/**
 * Where the points of the gradient background are: one step further with each message you send, and still otherwise.
 * Under reduce motion they stay where they are. The result is meant to be read while drawing.
 */
@Composable
internal fun rememberWallStep(model: Model, moves: Boolean, motion: AppMotion): () -> Float {
    val sent = remember { SentMessages() }
    var steps by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(model.items, model.loaded, model.hasNewer) {
        val sentNow = sent.follow(model.items, atEnd = model.loaded && !model.hasNewer)
        if (sentNow && moves && !motion.reduceMotion) steps++
    }
    val step = animateFloatAsState(steps.toFloat(), tween(STEP_MILLIS, easing = FastOutSlowInEasing), label = "wall")
    return remember(step) { { step.value } }
}

private const val STEP_MILLIS = 600
