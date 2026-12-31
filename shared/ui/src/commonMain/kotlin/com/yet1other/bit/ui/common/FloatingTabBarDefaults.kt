package com.yet1other.bit.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Sizes from design N6. */
internal object FloatingTabBarDefaults {
    val SlotWidth = 72.dp
    val SlotHeight = 56.dp
    val Padding = 4.dp
    val Height = SlotHeight + Padding * 2
    val PillWidth = 64.dp
    val PillHeight = 44.dp

    /** Between the bar and the system navigation inset. */
    val BottomGap = 8.dp

    /** The bottom haze band ends this far over the bar, and 16 dp over the inset when the bar hides. */
    val BandAboveBar = 40.dp
    val BandAboveInsetHidden = 16.dp

    val HideAfterScroll = 24.dp
    const val HoldMillis = 400L

    /**
     * The bar and its gap: [FloatingBarInsets.room], and [FloatingBarInsets.current] while the bar shows. [withField]
     * adds the closed search field over the tabs; the open one is in their row.
     */
    fun room(withField: Boolean): Dp = Height + BottomGap + if (withField) BarSearchDefaults.Room else 0.dp
}
