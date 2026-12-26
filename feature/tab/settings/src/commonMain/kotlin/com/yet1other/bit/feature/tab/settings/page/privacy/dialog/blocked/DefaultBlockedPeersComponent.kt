package com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.BlockedPeersComponent.Output
import com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.store.BlockedPeersStore
import com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.store.BlockedPeersStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

internal class DefaultBlockedPeersComponent(
    componentContext: ComponentContext,
    storeFactory: BlockedPeersStoreFactory,
    private val onOutput: (Output) -> Unit,
) : BlockedPeersComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<BlockedPeersComponent.Model> = store.asValue().map { it.toModel(TimeZone.currentSystemDefault()) }

    init {
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    BlockedPeersStore.Label.NotSaved -> onOutput(Output.NotSaved)
                }
            }
        }
    }

    override fun onUnblockClicked(peer: PeerId) = store.accept(BlockedPeersStore.Intent.Unblock(peer))

    override fun onUndoClicked(peer: PeerId) = store.accept(BlockedPeersStore.Intent.BlockAgain(peer))

    override fun onDoneClicked() = onOutput(Output.Done)
}

@Inject
internal class DefaultBlockedPeersComponentFactory(private val storeFactory: BlockedPeersStoreFactory) : BlockedPeersComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (Output) -> Unit,
    ): BlockedPeersComponent = DefaultBlockedPeersComponent(componentContext, storeFactory, onOutput)
}
