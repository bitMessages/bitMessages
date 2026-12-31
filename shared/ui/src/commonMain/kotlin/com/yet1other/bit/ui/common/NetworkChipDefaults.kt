package com.yet1other.bit.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens

internal object NetworkChipDefaults {
    val Padding = 12.dp
    val Gap = 4.dp

    val textStyle: TextStyle
        @Composable get() = MaterialTheme.typography.labelLarge

    /** The whole chip with a text [text] wide. */
    fun width(text: Dp): Dp = Padding * 2 + AppTokens.Size.iconMedium + Gap + text
}
