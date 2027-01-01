package com.yet1other.bit.ui.screens.call.component

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.yet1other.bit.ui.common.rememberAppMotion

/**
 * The avatar of a call between two rings of [color]. [loudness], 0 to 1, moves the outer one while they talk; it is
 * read in the drawing phase only. Nothing moves under reduce motion.
 */
@Composable
internal fun CallHalo(
    color: Color,
    motion: HaloMotion,
    loudness: () -> Float,
    modifier: Modifier = Modifier,
    avatar: @Composable () -> Unit,
) {
    val still = motion == HaloMotion.Still || rememberAppMotion().reduceMotion
    Box(modifier.size(OuterRing), contentAlignment = Alignment.Center) {
        when {
            still -> Ring(color, OuterRing, Modifier.alpha(OUTER_ALPHA))
            motion == HaloMotion.Ringing -> RingingRing(color)
            else ->
                Ring(
                    color,
                    OuterRing,
                    Modifier.graphicsLayer {
                        val size = lerp(QUIET_SIZE, LOUD_SIZE, loudness().coerceIn(0f, 1f))
                        scaleX = size
                        scaleY = size
                        alpha = OUTER_ALPHA
                    },
                )
        }
        Ring(color, InnerRing)
        avatar()
    }
}

@Composable
private fun RingingRing(color: Color) {
    val progress =
        rememberInfiniteTransition()
            .animateFloat(0f, 1f, infiniteRepeatable(tween(RINGING_MILLIS, easing = LinearOutSlowInEasing)))
    Ring(
        color,
        OuterRing,
        Modifier.graphicsLayer {
            val size = lerp(RINGING_FROM, RINGING_TO, progress.value)
            scaleX = size
            scaleY = size
            alpha = lerp(RINGING_ALPHA_FROM, RINGING_ALPHA_TO, progress.value)
        },
    )
}

@Composable
private fun Ring(color: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(color, CircleShape))
}

private val OuterRing = 232.dp
private val InnerRing = 184.dp
private const val OUTER_ALPHA = 0.45f
private const val QUIET_SIZE = 0.94f
private const val LOUD_SIZE = 1.12f
private const val RINGING_MILLIS = 1600
private const val RINGING_FROM = 0.82f
private const val RINGING_TO = 1.12f
private const val RINGING_ALPHA_FROM = 0.55f
private const val RINGING_ALPHA_TO = 0.1f
