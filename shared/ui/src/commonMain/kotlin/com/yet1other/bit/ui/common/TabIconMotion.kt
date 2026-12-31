package com.yet1other.bit.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * How a tab's icon moves when the tab becomes selected (design N2, "Tab icons"). Each tab has its own small gesture on
 * top of the shared outline-to-filled change.
 */
internal enum class TabIconMotion {
    /** Two bubbles: the big one tips back (-12 deg to 0) and grows from 0.86, the small reply pops in 80 ms later. */
    Chats,

    /** The person grows from 0.88 with a small upward kick from the feet. */
    People,

    /** The tray drops back from 3 dp with an upward kick and grows from 0.9; it fills bottom up. */
    Outbox,

    /** The gear grows from 0.9 and turns half a turn. */
    Settings,
}
