package com.yet1other.bit.ui.common

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Room the floating tab bar takes above the system navigation inset, for the content under it. [room] is what a list
 * adds to its end padding so its last row can scroll above the bar (bar and gap: 72 dp, and 56 dp more for the closed
 * search field of a tab that has one; the list keeps its own 16 dp of air on top). [current] follows the bar as it
 * hides and shows ([room] or 0), for things that ride on it such as a snackbar. Both are 0 where the rail is shown
 * instead, and while a subpage covers the tab.
 */
@Immutable
internal class FloatingBarInsets(val room: Dp, val current: Dp) {
    companion object {
        val None = FloatingBarInsets(0.dp, 0.dp)
    }
}

internal val LocalFloatingBarInsets = compositionLocalOf { FloatingBarInsets.None }
