package com.yet1other.bit.feature.tab.main.search

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId

/** A search that only opens and closes, and hands results to its tab, for the panel and tab tests. */
internal class FakeSearchComponent(
    override val origin: SearchComponent.Origin,
    private val onOutput: (SearchComponent.Output) -> Unit,
) : SearchComponent {
    /** The result [onResultClicked] opens is an invitation. */
    var invited = false

    private val state = MutableValue(PreviewSearchComponent.closed())
    override val model: Value<SearchComponent.Model> = state
    override val backProgress: Value<Float> = MutableValue(0f)

    val active: Boolean
        get() = state.value.active

    override fun onOpen() {
        state.value = state.value.copy(active = true)
    }

    override fun onCloseClicked() {
        state.value = state.value.copy(active = false, query = "")
    }

    override fun onResultClicked(id: ChatId) =
        onOutput(
            when (origin) {
                SearchComponent.Origin.Chats -> SearchComponent.Output.OpenChat(id, invited)
                SearchComponent.Origin.People -> SearchComponent.Output.OpenPerson(id)
            },
        )

    override fun onQueryChanged(query: String) = Unit

    override fun onSearchSubmitted() = Unit

    override fun onRecentClicked(query: String) = Unit

    override fun onRecentRemoved(query: String) = Unit

    override fun onRecentsCleared() = Unit

    /** Collects every search a panel makes, so a test can reach it. */
    class Factory : SearchComponent.Factory {
        val made = mutableListOf<FakeSearchComponent>()

        override fun invoke(
            componentContext: ComponentContext,
            origin: SearchComponent.Origin,
            recents: RecentSearches,
            onOutput: (SearchComponent.Output) -> Unit,
        ): SearchComponent = FakeSearchComponent(origin, onOutput).also { made += it }
    }
}
