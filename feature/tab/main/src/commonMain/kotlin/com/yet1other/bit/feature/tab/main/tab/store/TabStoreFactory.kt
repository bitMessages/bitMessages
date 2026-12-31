package com.yet1other.bit.feature.tab.main.tab.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.outbox.OutboxRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Inject
internal class TabStoreFactory(
    private val storeFactory: StoreFactory,
    private val outbox: OutboxRepository,
) {
    fun create(): TabStore =
        object :
            TabStore,
            Store<Nothing, TabStore.State, Nothing> by storeFactory.create(
                name = "TabStore",
                initialState = TabStore.State(),
                bootstrapper = SimpleBootstrapper(TabStore.Action.ObserveOutbox),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<Nothing, TabStore.Action, TabStore.State, TabStore.Msg, Nothing>() {
        override fun executeAction(action: TabStore.Action) {
            when (action) {
                TabStore.Action.ObserveOutbox ->
                    scope.launch {
                        outbox.items
                            .map { items -> items.count { it.status == DeliveryStatus.Failed } }
                            .distinctUntilChanged()
                            .collect { dispatch(TabStore.Msg.FailedCounted(it)) }
                    }
            }
        }
    }

    private object ReducerImpl : Reducer<TabStore.State, TabStore.Msg> {
        override fun TabStore.State.reduce(msg: TabStore.Msg): TabStore.State =
            when (msg) {
                is TabStore.Msg.FailedCounted -> copy(outboxFailed = msg.failed)
            }
    }
}
