package com.yet1other.bit.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.LocalDarkTheme

/**
 * Floating bars (canvas G3): controls float over edge-to-edge content with no bar background. Each piece is opaque
 * surface-container-high (circle buttons are tonal), elevation level 2, and a 1 dp outline-variant border in dark
 * theme. Visual margins and gaps are 8 dp: every control sits in a 48 dp slot.
 */
internal object FloatingBarDefaults {
    val ShadowElevation: Dp = AppTokens.Elevation.level2

    /** 40 dp visual controls inside 48 dp slots leave 4 dp; this padding makes the 8 dp visual margin. */
    val BarPadding: Dp = 4.dp

    val containerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh

    /** 1 dp outline-variant in dark theme, where the shadow does not show. */
    @Composable
    fun border(): BorderStroke? =
        if (LocalDarkTheme.current) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null

    val topWindowInsets: WindowInsets
        @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    /** Includes the keyboard (safeDrawing has the IME), so the composer rides on top of it. */
    val bottomWindowInsets: WindowInsets
        @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
}
