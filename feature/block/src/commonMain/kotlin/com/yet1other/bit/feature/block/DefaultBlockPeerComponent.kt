package com.yet1other.bit.feature.block

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.group.GroupMembership
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent.Output
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

internal class DefaultBlockPeerComponent(
    componentContext: ComponentContext,
    private val blocks: BlockRepository,
    chats: ChatRepository,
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
            // Who has not answered the invitation yet counts too: once they join they can read it from there on.
            val shared = chats.chats().firstOrNull().orEmpty().any { chat ->
                chat.group?.membership == GroupMembership.Member && groups.group(chat.id).firstOrNull()?.members.orEmpty().any { it.peer.id == peer }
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
    private val chats: ChatRepository,
    private val groups: GroupRepository,
) : BlockPeerComponent.Factory {
    override fun invoke(componentContext: ComponentContext, peer: PeerId, nickname: String?, onOutput: (Output) -> Unit): BlockPeerComponent =
        DefaultBlockPeerComponent(componentContext, blocks, chats, groups, peer, nickname, onOutput)
}
