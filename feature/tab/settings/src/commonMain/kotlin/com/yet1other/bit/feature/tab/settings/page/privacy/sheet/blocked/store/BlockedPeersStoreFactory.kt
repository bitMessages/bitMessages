package com.yet1other.bit.feature.tab.settings.page.privacy.sheet.blocked.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.PeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

/** The list follows what is stored, so it never shows a change that was not saved. */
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
                is BlockedPeersStore.Intent.Unblock -> unblock(intent.peer)
                is BlockedPeersStore.Intent.BlockAgain -> scope.launch {
                    if (!blocks.block(intent.peer)) publish(BlockedPeersStore.Label.NotSaved)
                }
            }
        }

        private fun unblock(id: PeerId) {
            // A second tap while the row leaves.
            val peer = state().blocked?.firstOrNull { it.peer.id == id }?.peer ?: return
            scope.launch {
                publish(if (blocks.unblock(id)) BlockedPeersStore.Label.Unblocked(peer) else BlockedPeersStore.Label.NotSaved)
            }
        }
    }

    private object ReducerImpl : Reducer<BlockedPeersStore.State, BlockedPeersStore.Msg> {
        override fun BlockedPeersStore.State.reduce(msg: BlockedPeersStore.Msg): BlockedPeersStore.State =
            when (msg) {
                is BlockedPeersStore.Msg.Loaded -> copy(blocked = msg.blocked)
            }
    }
}
