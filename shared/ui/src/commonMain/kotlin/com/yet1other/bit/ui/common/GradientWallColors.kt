package com.yet1other.bit.ui.common

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * What the gradient background is painted with, made from the theme's own roles as [WallColors] are.
 *
 * In a light theme the line drawing is a darker shade over the gradient. In a dark one it is the other way round: the
 * gradient is covered with a dark colour and shows only through the lines, so the bubbles stay the brightest shapes.
 */
internal data class GradientWallColors(
    /** The colours of the four points the gradient flows between. */
    val points: List<Color>,
    /** What is drawn over the gradient: the lines, or everything but the lines when [throughLines]. */
    val cover: Color,
    /** How strongly the lines stand out, 0 to 1. */
    val lines: Float,
    val throughLines: Boolean,
)

internal fun gradientWallColors(scheme: ColorScheme, dark: Boolean, pureBlack: Boolean): GradientWallColors {
    // A theme without a hue has its containers the other way round: dark ones in light, light ones in dark.
    fun container(color: Color) = if (color.luminance() < 0.3f == dark) color else scheme.secondaryContainer
    val pc = container(scheme.primaryContainer)
    val tc = container(scheme.tertiaryContainer)
    val p = scheme.primary
    val t = scheme.tertiary
    return if (dark) {
        GradientWallColors(
            points = listOf(p, mix(t, 0.80f, p), mix(p, 0.60f, pc), t),
            cover = if (pureBlack) Color.Black else mix(pc, 0.18f, scheme.surface),
            lines = if (pureBlack) 0.31f else 0.34f,
            throughLines = true,
        )
    } else {
        GradientWallColors(
            // The containers are the bubbles' colours too, so every point is some way from them.
            points =
                listOf(
                    mix(p, 0.30f, pc),
                    mix(mix(p, 0.50f, t), 0.18f, mix(tc, 0.75f, pc)),
                    mix(p, 0.18f, pc),
                    mix(t, 0.24f, tc),
                ),
            cover = p,
            lines = 0.22f,
            throughLines = false,
        )
    }
}
