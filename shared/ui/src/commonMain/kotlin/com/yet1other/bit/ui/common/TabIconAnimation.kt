package com.yet1other.bit.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.scale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The animatable parts of one tab icon. All in the icon's own units: degrees, dp, 0..1. */
internal class TabIconAnimation(initialFill: Float) {
    val scale = Animatable(1f)
    val turn = Animatable(0f)
    val lift = Animatable(0f)
    val fill = Animatable(initialFill)
    val reply = Animatable(1f)

    suspend fun snapTo(selected: Boolean) {
        snapShapeToRest()
        fill.snapTo(if (selected) 1f else 0f)
    }

    /** Everything but [fill] at rest: reduce motion snaps the shape and leaves the fill to its fade. */
    private suspend fun snapShapeToRest() {
        scale.snapTo(1f)
        turn.snapTo(0f)
        lift.snapTo(0f)
        reply.snapTo(1f)
    }

    suspend fun playDeselect(motion: AppMotion) = coroutineScope {
        launch { fill.animateTo(0f, motion.fastEffects()) }
        launch { scale.animateTo(1f, motion.fastSpatial()) }
        launch { turn.animateTo(0f, motion.fastSpatial()) }
        launch { lift.animateTo(0f, motion.fastSpatial()) }
        launch { reply.animateTo(1f, motion.fastSpatial()) }
    }

    suspend fun playSelect(icon: TabIconMotion, motion: AppMotion) = coroutineScope {
        launch { fill.animateTo(1f, motion.fastEffects()) }
        if (motion.reduceMotion) {
            snapShapeToRest()
            return@coroutineScope
        }
        when (icon) {
            TabIconMotion.Chats -> {
                turn.snapTo(-12f)
                scale.snapTo(0.86f)
                reply.snapTo(0.2f)
                launch { turn.animateTo(0f, motion.fastSpatial(), initialVelocity = 240f) }
                launch { scale.animateTo(1f, motion.fastSpatial()) }
                launch {
                    delay(ChatsReplyDelayMillis)
                    reply.animateTo(1f, motion.fastSpatial())
                }
            }
            TabIconMotion.People -> {
                scale.snapTo(0.88f)
                launch { scale.animateTo(1f, motion.fastSpatial()) }
                launch { lift.animateTo(0f, motion.fastSpatial(), initialVelocity = -160f) }
            }
            TabIconMotion.Outbox -> {
                lift.snapTo(3f)
                scale.snapTo(0.9f)
                launch { lift.animateTo(0f, motion.fastSpatial(), initialVelocity = -220f) }
                launch { scale.animateTo(1f, motion.fastSpatial()) }
            }
            TabIconMotion.Settings -> {
                scale.snapTo(0.9f)
                turn.snapTo(0f)
                launch { scale.animateTo(1f, motion.defaultSpatial()) }
                launch {
                    turn.animateTo(180f, motion.defaultSpatial())
                    // A gear is the same after half a turn: snap back so the next play starts from 0.
                    turn.snapTo(0f)
                }
            }
        }
    }
}

private const val ChatsReplyDelayMillis = 80L
