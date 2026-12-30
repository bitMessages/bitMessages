package com.yet1other.bit.feature.tab.outbox.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.common.Log
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.outbox.OutboxItem
import com.yet1other.bit.domain.outbox.OutboxRepository
import com.yet1other.bit.domain.outbox.SendAgainResult
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.storage.NotStoredException
import dev.zacsweers.metro.Inject
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

@Inject
internal class OutboxStoreFactory(
    private val storeFactory: StoreFactory,
    private val outbox: OutboxRepository,
    private val chats: ChatRepository,
    private val peers: PeerRepository,
    private val wallClock: WallClock,
) {
    fun create(): OutboxStore =
        object :
            OutboxStore,
            Store<OutboxStore.Intent, OutboxStore.State, OutboxStore.Label> by storeFactory.create(
                name = "OutboxStore",
                initialState = OutboxStore.State(now = now()),
                bootstrapper = SimpleBootstrapper(OutboxStore.Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private fun now(): Instant = Instant.fromEpochMilliseconds(wallClock.nowEpochMs())

    private inner class ExecutorImpl :
        CoroutineExecutor<
            OutboxStore.Intent,
            OutboxStore.Action,
            OutboxStore.State,
            OutboxStore.Msg,
            OutboxStore.Label,
        >() {

        /** A second tap waits for the first. */
        private val busy = mutableSetOf<MessageKey>()

        override fun executeAction(action: OutboxStore.Action) {
            when (action) {
                OutboxStore.Action.Observe -> observe()
            }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        private fun observe() {
            // One subscription for both.
            val items = outbox.items.shareIn(scope, SharingStarted.WhileSubscribed(), replay = 1)
            scope.launch { items.collect { dispatch(OutboxStore.Msg.ItemsLoaded(it, now())) } }
            scope.launch {
                items
                    .map { all -> all.mapTo(HashSet()) { it.peer } }
                    .distinctUntilChanged()
                    .flatMapLatest { peers.peers(it) }
                    .collect { dispatch(OutboxStore.Msg.PeersLoaded(it)) }
            }
        }

        override fun executeIntent(intent: OutboxStore.Intent) {
            when (intent) {
                is OutboxStore.Intent.Cancel ->
                    change(intent.key, OutboxStore.Label.NotCancelled) { item ->
                        when (chats.deleteMessages(item.chat, listOf(item.key), forEveryone = true)) {
                            // None deleted: it is gone already, as asked.
                            is DeleteMessagesResult.Committed -> null
                            DeleteMessagesResult.NotOwn -> OutboxStore.Label.NotCancelled
                        }
                    }
                is OutboxStore.Intent.SendAgain ->
                    change(intent.key, OutboxStore.Label.NotSentAgain) { item ->
                        when (outbox.sendAgain(item.chat, item.key)) {
                            // Not there: delivered or deleted meanwhile, and the card goes with it.
                            SendAgainResult.Queued,
                            SendAgainResult.NotInOutbox -> null
                            SendAgainResult.TooOld -> OutboxStore.Label.TooOldToSendAgain
                        }
                    }
                OutboxStore.Intent.CheckTime -> dispatch(OutboxStore.Msg.TimeChanged(now()))
            }
        }

        /**
         * The card follows the repository. [action] returns what to tell when it did not do it; [failed] is told when
         * the phone could not store it.
         */
        private fun change(
            key: MessageKey,
            failed: OutboxStore.Label,
            action: suspend (OutboxItem) -> OutboxStore.Label?,
        ) {
            val item = state().items.firstOrNull { it.key == key } ?: return
            if (!busy.add(key)) return
            scope.launch {
                try {
                    action(item)?.let(::publish)
                } catch (_: NotStoredException) {
                    Log.w(TAG, "message not changed: not stored")
                    publish(failed)
                } finally {
                    busy -= key
                }
            }
        }
    }

    private object ReducerImpl : Reducer<OutboxStore.State, OutboxStore.Msg> {
        override fun OutboxStore.State.reduce(msg: OutboxStore.Msg): OutboxStore.State =
            when (msg) {
                is OutboxStore.Msg.ItemsLoaded -> copy(items = msg.items, now = msg.now)
                is OutboxStore.Msg.PeersLoaded -> copy(peers = msg.peers)
                is OutboxStore.Msg.TimeChanged -> copy(now = msg.now)
            }
    }

    private companion object {
        const val TAG = "Outbox"
    }
}
