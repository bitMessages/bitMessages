package com.yet1other.bit.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot

/**
 * A lazy list keeps its first visible row in place, so what is inserted above it stays unseen. When [above] changes
 * while the list is at its top, it stays at the top; a list the user has scrolled keeps its place. Call it before the
 * list.
 */
@Composable
internal fun KeepTopInView(state: LazyListState, above: Any) {
    remember(state, above) {
        // Read without observing: a scroll alone must not come here.
        Snapshot.withoutReadObservation {
            if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) {
                state.requestScrollToItem(0)
            }
        }
    }
}
