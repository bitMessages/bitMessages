package com.yet1other.bit.feature.tab.chats.sheet.newchat.message.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.peer.PeopleRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class NewMessageStoreFactory(private val storeFactory: StoreFactory, private val people: PeopleRepository) {

    fun create(): NewMessageStore =
        object :
            NewMessageStore,
            Store<NewMessageStore.Intent, NewMessageStore.State, Nothing> by storeFactory.create(
                name = "NewMessageStore",
                initialState = NewMessageStore.State(),
                bootstrapper = SimpleBootstrapper(NewMessageStore.Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<
            NewMessageStore.Intent,
            NewMessageStore.Action,
            NewMessageStore.State,
            NewMessageStore.Msg,
            Nothing,
        >() {

        override fun executeAction(action: NewMessageStore.Action) {
            when (action) {
                NewMessageStore.Action.Observe ->
                    scope.launch {
                        people.people.collect { all ->
                            dispatch(NewMessageStore.Msg.PeopleLoaded(all.filterNot { it.peer.blocked }))
                        }
                    }
            }
        }

        override fun executeIntent(intent: NewMessageStore.Intent) {
            when (intent) {
                is NewMessageStore.Intent.ChangeQuery -> dispatch(NewMessageStore.Msg.QueryChanged(intent.query))
            }
        }
    }

    private object ReducerImpl : Reducer<NewMessageStore.State, NewMessageStore.Msg> {
        override fun NewMessageStore.State.reduce(msg: NewMessageStore.Msg): NewMessageStore.State =
            when (msg) {
                is NewMessageStore.Msg.QueryChanged -> copy(query = msg.query)
                is NewMessageStore.Msg.PeopleLoaded ->
                    copy(people = msg.people, met = msg.people.filter { it.nearby }.mapTo(met.toHashSet()) { it.chat })
            }
    }
}
