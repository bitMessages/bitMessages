package com.yet1other.bit.feature.call.bar

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.call.OngoingCalls
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.feature.call.bar.CallBarComponent.GroupCall
import com.yet1other.bit.feature.call.bar.CallBarComponent.LiveCall
import com.yet1other.bit.feature.call.bar.CallBarComponent.Model
import com.yet1other.bit.feature.call.countSeconds
import com.yet1other.bit.feature.call.secondsSince
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal class DefaultCallBarComponent(
    componentContext: ComponentContext,
    private val calls: GroupCallRepository,
    private val live: LiveCallRepository,
    private val ongoing: OngoingCalls,
    private val peers: PeerRepository,
    private val clock: MonotonicClock,
    private val chat: ChatId,
    isLive: Flow<Boolean>,
) : CallBarComponent, ComponentContext by componentContext {

    private val state = MutableValue(Model())
    override val model: Value<Model> = state

    init {
        coroutineScope().launch {
            isLive.distinctUntilChanged().collectLatest { if (it) followLive() else followGroup() }
        }
    }

    private suspend fun followLive() {
        combine(live.whoSpeaks, ongoing.call) { peer, call ->
                peer.takeUnless { call?.with == OngoingCall.With.Live }
            }
            .distinctUntilChanged()
            .collectLatest { peer ->
                if (peer == null) state.value = Model()
                else peers.peer(peer).collect { state.value = Model(LiveCall(it.name)) }
            }
    }

    private suspend fun followGroup() {
        combine(calls.around, ongoing.call) { around, call ->
                around[chat].takeUnless { call?.with == OngoingCall.With.Group(chat) }
            }
            .distinctUntilChanged()
            .collectLatest { if (it == null) state.value = Model() else show(it) }
    }

    private suspend fun show(call: GroupCallAround) = coroutineScope {
        launch {
            peers.peers(call.people.toSet() + call.host).collect { known ->
                val host = known[call.host] ?: return@collect
                val others = call.people.filter { it != call.host }.mapNotNull { known[it]?.name }
                state.value = Model(GroupCall(others, host.name, clock.secondsSince(call.startedMs), call.isFull))
            }
        }
        clock.countSeconds(call.startedMs) { seconds ->
            state.update { shown -> (shown.call as? GroupCall)?.let { Model(it.copy(seconds = seconds)) } ?: shown }
        }
    }
}

@Inject
internal class DefaultCallBarComponentFactory(
    private val calls: GroupCallRepository,
    private val live: LiveCallRepository,
    private val ongoing: OngoingCalls,
    private val chats: ChatRepository,
    private val peers: PeerRepository,
    private val clock: MonotonicClock,
) : CallBarComponent.Factory {
    override fun invoke(componentContext: ComponentContext, chat: ChatId): CallBarComponent =
        DefaultCallBarComponent(
            componentContext,
            calls,
            live,
            ongoing,
            peers,
            clock,
            chat,
            isLive = chats.chat(chat).map { it?.kind == ChatKind.Live },
        )
}
