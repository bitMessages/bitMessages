package com.yet1other.bit.ui.common

import androidx.compose.runtime.getValue

/** Fill of a [CircleIconButton]. */
internal enum class CircleIconButtonStyle {
    /** secondary-container: the design's default for bar buttons (back, more, mic, scroll down). */
    Tonal,

    /** surface-container-high, like the title pill. */
    Surface,

    /** primary: Send. */
    Filled,
}
