package com.yet1other.bit.feature.tab.main.search

import com.arkivanov.essenty.instancekeeper.InstanceKeeper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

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

/**
 * Phase 1 keeps them in memory, one list per searchable tab for as long as the tab lives, so they are gone after the
 * app is closed and after an Emergency wipe. N3 asks for the app database; that needs a migration (see the PR).
 */
internal class InMemoryRecentSearches : RecentSearches, InstanceKeeper.Instance {
    override val items = MutableStateFlow(emptyList<String>())

    override fun add(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        items.update { old ->
            (listOf(trimmed) + old.filterNot { it.equals(trimmed, ignoreCase = true) }).take(RecentSearches.MAX)
        }
    }

    override fun remove(query: String) = items.update { old -> old - query }

    override fun clear() {
        items.value = emptyList()
    }
}
