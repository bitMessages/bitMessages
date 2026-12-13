package com.yet1other.bit.feature.tab.main.search.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.feature.tab.main.search.RecentSearches
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Inject
internal class SearchStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
) {
    fun create(recents: RecentSearches, saved: SearchStore.Saved? = null): SearchStore {
        val restored = saved?.takeIf { it.active }
        val actions = listOfNotNull(
            SearchStore.Action.ObserveChats,
            SearchStore.Action.ObserveRecents,
            restored?.query?.takeIf { it.isNotBlank() }?.let { SearchStore.Action.Restore(it) },
        )
        return object : SearchStore, Store<SearchStore.Intent, SearchStore.State, Nothing> by storeFactory.create(
            name = "SearchStore",
            initialState = SearchStore.State(
                active = restored != null,
                query = restored?.query.orEmpty(),
                recents = recents.items.value,
            ),
            bootstrapper = SimpleBootstrapper(*actions.toTypedArray()),
            executorFactory = { ExecutorImpl(recents) },
            reducer = ReducerImpl,
        ) {}
    }

    private inner class ExecutorImpl(
        private val recents: RecentSearches,
    ) : CoroutineExecutor<SearchStore.Intent, SearchStore.Action, SearchStore.State, SearchStore.Msg, Nothing>() {

        private var pending: Job? = null

        override fun executeAction(action: SearchStore.Action) {
            when (action) {
                SearchStore.Action.ObserveChats ->
                    scope.launch { chats.chats().collect { dispatch(SearchStore.Msg.ChatsLoaded(it)) } }

                SearchStore.Action.ObserveRecents ->
                    scope.launch { recents.items.collect { dispatch(SearchStore.Msg.RecentsLoaded(it)) } }

                is SearchStore.Action.Restore -> dispatch(SearchStore.Msg.Searched(action.query.trim()))
            }
        }

        override fun executeIntent(intent: SearchStore.Intent) {
            when (intent) {
                SearchStore.Intent.Open -> if (!state().active) dispatch(SearchStore.Msg.ActiveChanged(true))
                SearchStore.Intent.Close -> close()
                is SearchStore.Intent.ChangeQuery -> changeQuery(intent.query)
                SearchStore.Intent.SaveQuery -> recents.add(state().query)
                is SearchStore.Intent.RemoveRecent -> recents.remove(intent.query)
                SearchStore.Intent.ClearRecents -> recents.clear()
            }
        }

        private fun close() {
            if (!state().active) return
            pending?.cancel()
            dispatch(SearchStore.Msg.QueryChanged(""))
            dispatch(SearchStore.Msg.Searched(""))
            dispatch(SearchStore.Msg.ActiveChanged(false))
        }

        private fun changeQuery(query: String) {
            if (!state().active || query == state().query) return
            dispatch(SearchStore.Msg.QueryChanged(query))
            pending?.cancel()
            if (query.isBlank()) {
                dispatch(SearchStore.Msg.Searched(""))
                return
            }
            pending = scope.launch {
                delay(SearchStore.DEBOUNCE_MILLIS)
                dispatch(SearchStore.Msg.Searched(query.trim()))
            }
        }
    }

    private object ReducerImpl : Reducer<SearchStore.State, SearchStore.Msg> {
        override fun SearchStore.State.reduce(msg: SearchStore.Msg): SearchStore.State =
            when (msg) {
                is SearchStore.Msg.ActiveChanged -> copy(active = msg.active)
                is SearchStore.Msg.QueryChanged -> copy(query = msg.query)
                is SearchStore.Msg.Searched -> copy(searched = msg.query)
                is SearchStore.Msg.ChatsLoaded -> copy(chats = msg.chats)
                is SearchStore.Msg.RecentsLoaded -> copy(recents = msg.recents)
            }
    }
}
