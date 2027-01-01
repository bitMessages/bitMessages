package com.yet1other.bit.ui.screens.call.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

/** The edge around whoever speaks. */
@Composable
internal fun Modifier.speakingEdge(speaking: Boolean, shape: Shape): Modifier {
    val color = MaterialTheme.colorScheme.primary
    val alpha =
        animateFloatAsState(
            targetValue = if (speaking) 1f else 0f,
            animationSpec = tween(FADE_MILLIS),
        )
    return drawWithContent {
        drawContent()
        if (alpha.value == 0f) return@drawWithContent
        val width = EdgeWidth.toPx()
        val inside = shape.createOutline(Size(size.width - width, size.height - width), layoutDirection, this)
        translate(width / 2, width / 2) { drawOutline(inside, color, alpha.value, Stroke(width)) }
    }
}

private val EdgeWidth = 4.dp
private const val FADE_MILLIS = 150
