package com.yet1other.bit.feature.call.live.person

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.call.live.person.LivePersonComponent.Failure
import com.yet1other.bit.feature.call.live.person.LivePersonComponent.Model
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal class DefaultLivePersonComponent(
    componentContext: ComponentContext,
    private val live: LiveCallRepository,
    peers: PeerRepository,
    private val chatWith: suspend (PeerId) -> ChatId?,
    private val peer: PeerId,
    failure: Failure?,
    private val onOutput: (Output) -> Unit,
) : LivePersonComponent, ComponentContext by componentContext {

    private val scope = coroutineScope()
    private val state = MutableValue(Model(failure = failure))

    override val model: Value<Model> = state

    init {
        scope.launch {
            combine(peers.peer(peer), live.call.filterNotNull().map { peer in it.muted }, ::Pair).collect {
                (peer, isMuted) ->
                state.update { it.copy(peer = peer, isMuted = isMuted) }
            }
        }
    }

    override fun onMuteClicked() {
        live.mute(peer, !state.value.isMuted)
        onOutput(Output.Done)
    }

    override fun onChatClicked() {
        scope.launch {
            val chat =
                try {
                    chatWith(peer)
                } catch (_: NotStoredException) {
                    null
                }
            if (chat == null) state.update { it.copy(failure = Failure.Chat) } else onOutput(Output.OpenChat(chat))
        }
    }

    override fun onBlockClicked() {
        state.value.peer?.let { onOutput(Output.Block(it)) }
    }

    override fun onDismissed() = onOutput(Output.Done)

    sealed interface Output {
        data object Done : Output

        data class OpenChat(val id: ChatId) : Output

        /** Asks whether to block them. */
        data class Block(val peer: Peer) : Output
    }
}
