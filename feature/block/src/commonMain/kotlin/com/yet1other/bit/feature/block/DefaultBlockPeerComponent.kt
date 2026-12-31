package com.yet1other.bit.feature.block

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent.Output
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class DefaultBlockPeerComponent(
    componentContext: ComponentContext,
    private val blocks: BlockRepository,
    groups: GroupRepository,
    private val peer: PeerId,
    nickname: String?,
    private val onOutput: (Output) -> Unit,
) : BlockPeerComponent, ComponentContext by componentContext {

    private val state = MutableValue(BlockPeerComponent.Model(PeerName(nickname, peer.code), canBlock = false))
    override val model: Value<BlockPeerComponent.Model> = state

    private val scope = coroutineScope()

    init {
        scope.launch {
            val shared =
                try {
                    groups.sharesGroupWith(peer)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false // Without the note; blocking must work.
                }
            state.value = state.value.copy(sharesGroup = shared, canBlock = true)
        }
    }

    /** Being stored: a second tap adds nothing, and Cancel could not take it back. */
    private var blocking = false

    override fun onBlockClicked() {
        if (blocking || !state.value.canBlock) return
        blocking = true
        scope.launch { onOutput(if (blocks.block(peer)) Output.Blocked else Output.NotSaved) }
    }

    override fun onCancelClicked() {
        if (!blocking) onOutput(Output.Cancelled)
    }
}

@Inject
internal class DefaultBlockPeerComponentFactory(
    private val blocks: BlockRepository,
    private val groups: GroupRepository,
) : BlockPeerComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        peer: PeerId,
        nickname: String?,
        onOutput: (Output) -> Unit,
    ): BlockPeerComponent = DefaultBlockPeerComponent(componentContext, blocks, groups, peer, nickname, onOutput)
}
