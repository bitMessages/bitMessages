package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity

/**
 * Hides the [FloatingTabBar] on downward scroll and shows it again (design N6, "Scroll"): it hides after 24 dp of
 * downward scroll and shows on any upward scroll, at the top of the list, on tab change and when focus enters the bar.
 * A list that fits the screen never scrolls, so the bar stays. Attach [nestedScroll] above the tab content.
 * [keepVisible] (screen reader on) overrides everything. While [pinned] (search open, the bar holds the field and its
 * Close button) scrolling never hides the bar, and unpinning shows it again, so closing search over a short list that
 * cannot scroll never leaves the tabs off screen.
 */
@Stable
internal class FloatingTabBarState(private val hideAfterPx: Float) {
    private var scrolledAway by mutableStateOf(false)
    private var downward = 0f

    /** Set while a screen reader runs: the bar never hides then. */
    var keepVisible by mutableStateOf(false)

    private var pinnedState by mutableStateOf(false)

    /** Set while search is open in the bar: scrolling the results leaves the bar where it is. */
    var pinned: Boolean
        get() = pinnedState
        set(value) {
            if (pinnedState == value) return
            pinnedState = value
            show()
        }

    val visible: Boolean
        get() = keepVisible || pinnedState || !scrolledAway

    fun show() {
        downward = 0f
        scrolledAway = false
    }

    fun hide() {
        scrolledAway = true
    }

    val nestedScroll: NestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (pinnedState) return Offset.Zero
                when {
                    consumed.y < 0f -> {
                        downward += -consumed.y
                        if (downward >= hideAfterPx) hide()
                    }
                    consumed.y > 0f -> show()
                }
                // At the top of the list a pull down is left over: the list cannot scroll up any more.
                if (available.y > 0f) show()
                return Offset.Zero
            }
        }
}

@Composable
internal fun rememberFloatingTabBarState(): FloatingTabBarState {
    val density = LocalDensity.current
    return remember(density) { FloatingTabBarState(with(density) { FloatingTabBarDefaults.HideAfterScroll.toPx() }) }
}
