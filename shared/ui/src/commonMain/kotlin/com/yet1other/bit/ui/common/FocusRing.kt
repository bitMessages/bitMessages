package com.yet1other.bit.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import com.yet1other.bit.resources.AppTokens

/**
 * The design's focus-visible ring: a [width] outline in [color] (primary), [offset] outside the [shape]. Put it before
 * any clip in the chain. Clickables only take focus from a keyboard or switch access, so "focused" is "focus visible"
 * there; text fields show it whenever they have focus (CSS :focus-within).
 */
internal fun Modifier.focusRing(
    visible: Boolean,
    shape: Shape,
    color: Color,
    width: Dp = AppTokens.Size.focusRingWidth,
    offset: Dp = AppTokens.Size.focusRingOffset,
): Modifier =
    if (!visible) {
        this
    } else {
        drawWithContent {
            drawContent()
            val strokePx = width.toPx()
            val inset = offset.toPx() + strokePx / 2
            val outline =
                shape.createOutline(
                    Size(size.width + inset * 2, size.height + inset * 2),
                    layoutDirection,
                    this,
                )
            translate(-inset, -inset) {
                drawOutline(outline, color, style = Stroke(strokePx))
            }
        }
    }
