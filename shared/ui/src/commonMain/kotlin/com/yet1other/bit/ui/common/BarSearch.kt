package com.yet1other.bit.ui.common

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue

/**
 * Search in the [FloatingTabBar] of a tab that has it (Chats and People): a glass field over the tabs. A tap moves it
 * down beside the tab group, which folds into one Close circle, and the keyboard comes up under both. The tab keeps its
 * page and switches its own list to its search state.
 */
@Immutable
internal data class BarSearch(
    val open: Boolean,
    val query: String,
    /** "Search chats" or "Search people": what the closed field says and the open one's hint. */
    val placeholder: String,
    /** 0 at rest, up to 1 while a back gesture is held: the open motion runs backwards. */
    val backProgress: Float,
    val onOpen: () -> Unit,
    val onQueryChange: (String) -> Unit,
    val onClose: () -> Unit,
    /** The keyboard's search key. */
    val onSubmit: () -> Unit,
)
