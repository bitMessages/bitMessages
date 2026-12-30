package com.yet1other.bit.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_reply
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/** Swipe distance that replies (Motion specimens: 56 dp), and how far the row follows the finger. */
private val Threshold = 56.dp
private val Max = 72.dp

private val IconSize = 32.dp

/**
 * Swipe a message left to reply, as in Telegram: the row follows the finger, a tick at 56 dp, a lift past it replies
 * and the row springs back. Left on the screen also in a right-to-left language. A swipe to the right is never taken,
 * so it stays free for the back gesture.
 *
 * The row's box has [replySwipe] and [ReplySwipeIcon]; what moves has [swipedBy]. Screen readers get Reply as an
 * action.
 */
@Stable
internal class ReplySwipe(
    private val scope: CoroutineScope,
    private val motion: () -> AppMotion,
    private val haptics: HapticFeedback,
    private val onReply: () -> Unit,
) {
    private val moved = Animatable(0f)

    /** How far the row is to the left, in pixels. Read it in layout or draw only. */
    val left: Float
        get() = moved.value

    suspend fun PointerInputScope.detect() {
        val threshold = Threshold.toPx()
        val max = Max.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var distance = left
            var crossed = false

            fun moveBy(amount: Float) {
                distance = (distance - amount).coerceIn(0f, max)
                val target = distance
                scope.launch { moved.snapTo(target) }
                if (!crossed && target >= threshold)
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                crossed = target >= threshold
            }

            val drag =
                awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                    if (over < 0f) {
                        change.consume()
                        moveBy(over)
                    }
                } ?: return@awaitEachGesture
            val lifted =
                horizontalDrag(drag.id) { change ->
                    moveBy(change.positionChange().x)
                    change.consume()
                }
            if (lifted && crossed) onReply()
            scope.launch { moved.animateTo(0f, motion().fastSpatial()) }
        }
    }

    /** 0 at rest, 1 where a lift replies. */
    fun progress(thresholdPx: Float): Float = (left / thresholdPx).coerceIn(0f, 1f)
}

@Composable
internal fun rememberReplySwipe(onReply: () -> Unit): ReplySwipe {
    val motion = rememberUpdatedState(rememberAppMotion())
    val reply = rememberUpdatedState(onReply)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    return remember(haptics) { ReplySwipe(scope, { motion.value }, haptics) { reply.value() } }
}

internal fun Modifier.replySwipe(swipe: ReplySwipe, enabled: Boolean): Modifier =
    if (enabled) pointerInput(swipe) { with(swipe) { detect() } } else this

internal fun Modifier.swipedBy(swipe: ReplySwipe): Modifier = absoluteOffset { IntOffset(-swipe.left.roundToInt(), 0) }

/** Waits outside the right edge and comes in with the row. */
@Composable
internal fun BoxScope.ReplySwipeIcon(swipe: ReplySwipe) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier =
            Modifier.align(AbsoluteAlignment.CenterRight)
                .absoluteOffset { IntOffset((IconSize.toPx() - swipe.left).roundToInt(), 0) }
                .graphicsLayer { alpha = swipe.progress(Threshold.toPx()) }
                .size(IconSize)
                .clip(CircleShape)
                .background(colors.secondaryContainer)
                .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(Res.drawable.ic_reply),
            contentDescription = null,
            tint = colors.onSecondaryContainer,
            modifier = Modifier.size(AppTokens.Size.iconMedium),
        )
    }
}
