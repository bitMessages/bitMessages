package com.yet1other.bit.feature.tab.main.search

import kotlinx.coroutines.flow.StateFlow

/**
 * Recent search queries, newest first. Saved only when a result is opened or the search key is pressed, never per
 * keystroke, and never sent anywhere.
 */
interface RecentSearches {
    val items: StateFlow<List<String>>

    fun add(query: String)

    fun remove(query: String)

    fun clear()

    companion object {
        const val MAX = 5
    }
}
