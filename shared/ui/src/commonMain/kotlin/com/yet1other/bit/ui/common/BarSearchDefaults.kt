package com.yet1other.bit.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp

internal object BarSearchDefaults {
    /** The Close circle, and the field's height at the usual text sizes. */
    val Circle = 48.dp
    val Gap = 8.dp

    /** The field leaves the page's margin at both sides and stops growing on a wide window. */
    val MaxWidth = 480.dp

    /** What the closed field adds over the tabs. */
    val Room = Circle + Gap
}
