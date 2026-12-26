package com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.BlockedPeer
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

/** The rows follow what is stored, so one never shows a change that was not saved. */
@Inject
internal class BlockedPeersStoreFactory(
    private val storeFactory: StoreFactory,
    private val blocks: BlockRepository,
) {
    fun create(): BlockedPeersStore =
        object : BlockedPeersStore, Store<BlockedPeersStore.Intent, BlockedPeersStore.State, BlockedPeersStore.Label> by storeFactory.create(
            name = "BlockedPeersStore",
            initialState = BlockedPeersStore.State(),
            bootstrapper = SimpleBootstrapper(BlockedPeersStore.Action.Observe),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<BlockedPeersStore.Intent, BlockedPeersStore.Action, BlockedPeersStore.State, BlockedPeersStore.Msg, BlockedPeersStore.Label>() {

        override fun executeAction(action: BlockedPeersStore.Action) {
            when (action) {
                BlockedPeersStore.Action.Observe -> scope.launch { blocks.blocked.collect { dispatch(BlockedPeersStore.Msg.Loaded(it)) } }
            }
        }

        override fun executeIntent(intent: BlockedPeersStore.Intent) {
            when (intent) {
                is BlockedPeersStore.Intent.Unblock -> save { blocks.unblock(intent.peer) }
                is BlockedPeersStore.Intent.BlockAgain -> save { blocks.block(intent.peer) }
            }
        }

        private fun save(write: suspend () -> Boolean) {
            scope.launch { if (!write()) publish(BlockedPeersStore.Label.NotSaved) }
        }
    }

    private object ReducerImpl : Reducer<BlockedPeersStore.State, BlockedPeersStore.Msg> {
        override fun BlockedPeersStore.State.reduce(msg: BlockedPeersStore.Msg): BlockedPeersStore.State =
            when (msg) {
                is BlockedPeersStore.Msg.Loaded -> copy(rows = merged(rows.orEmpty(), msg.blocked))
            }

        /** Whoever was here keeps the place, so a row does not move under the finger; others come first. */
        private fun merged(rows: List<BlockedPeersStore.Row>, blocked: List<BlockedPeer>): List<BlockedPeersStore.Row> {
            val now = blocked.associateBy { it.peer.id }
            val here = rows.map { row -> now[row.peer.peer.id]?.let { BlockedPeersStore.Row(it, blocked = true) } ?: row.copy(blocked = false) }
            val known = rows.mapTo(HashSet()) { it.peer.peer.id }
            return blocked.filter { it.peer.id !in known }.map { BlockedPeersStore.Row(it, blocked = true) } + here
        }
    }
}
