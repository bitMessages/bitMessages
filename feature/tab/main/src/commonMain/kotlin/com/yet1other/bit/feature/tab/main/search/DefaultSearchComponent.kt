package com.yet1other.bit.feature.tab.main.search

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.feature.tab.main.search.mapper.toModel
import com.yet1other.bit.feature.tab.main.search.store.SearchStore
import com.yet1other.bit.feature.tab.main.search.store.SearchStoreFactory
import dev.zacsweers.metro.Inject

internal class DefaultSearchComponent(
    componentContext: ComponentContext,
    storeFactory: SearchStoreFactory,
    override val origin: SearchComponent.Origin,
    recents: RecentSearches,
    private val onOutput: (SearchComponent.Output) -> Unit,
) : SearchComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore {
        storeFactory.create(
            recents = recents,
            saved = stateKeeper.consume(SAVED_KEY, SearchStore.Saved.serializer()),
            withSavedMessages = origin == SearchComponent.Origin.Chats,
        )
    }

    override val model: Value<SearchComponent.Model> = store.asValue().map { it.toModel(origin) }

    override val backProgress = MutableValue(0f)

    /**
     * System back and the back gesture while open: the progress runs the bar's open motion backwards, letting go
     * closes, cancel springs back. Off while closed, so back goes to the tab as before.
     *
     * Letting go keeps the progress where the finger left it: the bar folds on from there instead of snapping back to
     * full width first. It returns to 0 when search opens again.
     */
    private val back =
        BackCallback(
            isEnabled = store.state.active,
            onBackStarted = { backProgress.value = it.progress },
            onBackProgressed = { backProgress.value = it.progress },
            onBackCancelled = { backProgress.value = 0f },
            onBack = { store.accept(SearchStore.Intent.Close) },
        )

    init {
        backHandler.register(back)
        model.subscribe { back.isEnabled = it.active }
        stateKeeper.register(SAVED_KEY, SearchStore.Saved.serializer()) {
            store.state.let { SearchStore.Saved(it.active) }
        }
    }

    override fun onOpen() {
        backProgress.value = 0f
        store.accept(SearchStore.Intent.Open)
    }

    override fun onQueryChanged(query: String) = store.accept(SearchStore.Intent.ChangeQuery(query))

    override fun onSearchSubmitted() = store.accept(SearchStore.Intent.SaveQuery)

    override fun onRecentClicked(query: String) = store.accept(SearchStore.Intent.ChangeQuery(query))

    override fun onRecentRemoved(query: String) = store.accept(SearchStore.Intent.RemoveRecent(query))

    override fun onRecentsCleared() = store.accept(SearchStore.Intent.ClearRecents)

    override fun onResultClicked(id: ChatId) {
        store.accept(SearchStore.Intent.SaveQuery)
        onOutput(
            when (origin) {
                SearchComponent.Origin.Chats -> SearchComponent.Output.OpenChat(id, invited = isInvitation(id))
                SearchComponent.Origin.People -> SearchComponent.Output.OpenPerson(id)
            },
        )
    }

    private fun isInvitation(id: ChatId) =
        store.state.chats.firstOrNull { it.id == id }?.group?.membership == GroupMembership.Invited

    override fun onCloseClicked() {
        backProgress.value = 0f
        store.accept(SearchStore.Intent.Close)
    }

    private companion object {
        // Not "search": builds up to #7 saved {active, query} there, and Essenty's Json rejects the unknown key, so
        // reading that entry as Saved(active) would throw on the first start after an update.
        const val SAVED_KEY = "search.open"
    }
}

@Inject
internal class DefaultSearchComponentFactory(
    private val storeFactory: SearchStoreFactory,
) : SearchComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        origin: SearchComponent.Origin,
        recents: RecentSearches,
        onOutput: (SearchComponent.Output) -> Unit,
    ): SearchComponent = DefaultSearchComponent(componentContext, storeFactory, origin, recents, onOutput)
}
