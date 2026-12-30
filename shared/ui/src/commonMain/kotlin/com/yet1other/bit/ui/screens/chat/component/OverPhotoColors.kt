package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * What lies on a photo looks the same in both themes: light on a dark, slightly transparent pill, readable over a white
 * photo too.
 */
internal object OverPhotoColors {
    val container = Color.Black.copy(alpha = 0.6f)
    val content = Color.White

    fun read(scheme: ColorScheme): Color = lighter(scheme.primary, scheme.inversePrimary)

    fun failed(scheme: ColorScheme): Color = lighter(scheme.error, scheme.errorContainer)

    private fun lighter(a: Color, b: Color): Color = if (a.luminance() >= b.luminance()) a else b
}
