package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlin.math.abs

/**
 * Three dots in an incoming bubble at the bottom of the list while the peer types (handoff task 7), besides "typing…"
 * in the header. It is not a message: no tap, no menu, not selected, not counted. The dots pulse one after another and
 * stay still under reduce motion. Screen readers skip it: the header already says "typing…".
 */
@Composable
internal fun TypingBubble(modifier: Modifier = Modifier) {
    val motion = rememberAppMotion()
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            modifier.fillMaxWidth().padding(horizontal = 16.dp).clearAndSetSemantics { testTag = TYPING_BUBBLE_TAG },
    ) {
        Row(
            modifier =
                Modifier.clip(BubbleDefaults.shape(mine = false, joined = false))
                    .background(BubbleDefaults.containerColor(mine = false))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val progress: State<Float>? =
                if (motion.reduceMotion) {
                    null
                } else {
                    rememberInfiniteTransition(label = "typing")
                        .animateFloat(
                            initialValue = 0f,
                            targetValue = 1f,
                            animationSpec =
                                infiniteRepeatable(
                                    tween(TYPING_CYCLE_MILLIS, easing = LinearEasing),
                                    RepeatMode.Restart,
                                ),
                            label = "typing dots",
                        )
                }
            repeat(TYPING_DOTS) { dot ->
                val dotModifier =
                    remember(progress) {
                        // The alpha is read in the draw phase, so the pulse redraws the dots without recomposing them.
                        Modifier.graphicsLayer {
                            alpha = progress?.let { typingDotAlpha(it.value, dot) } ?: TYPING_DOT_STILL_ALPHA
                        }
                    }
                Box(
                    dotModifier.size(6.dp).clip(CircleShape).background(colors.onSurfaceVariant),
                )
            }
        }
    }
}

/** For tests of where the bubble stands: it says nothing to a screen reader. */
internal const val TYPING_BUBBLE_TAG = "typing-bubble"

internal const val TYPING_DOTS = 3
internal const val TYPING_CYCLE_MILLIS = 1_200
internal const val TYPING_DOT_STILL_ALPHA = 0.6f
private const val TYPING_DOT_LOW_ALPHA = 0.3f

/**
 * The alpha of [dot] (0 to 2) at [progress] (0 to 1) of one cycle: each dot rises to full and falls back in its own
 * third of the cycle, one after another, and rests at 0.3 otherwise.
 */
internal fun typingDotAlpha(progress: Float, dot: Int): Float {
    val center = (dot + 0.5f) / TYPING_DOTS
    val width = 1f / TYPING_DOTS
    val distance = abs(progress - center)
    val wrapped = minOf(distance, 1f - distance)
    val rise = (1f - wrapped / width).coerceIn(0f, 1f)
    return TYPING_DOT_LOW_ALPHA + (1f - TYPING_DOT_LOW_ALPHA) * rise
}
