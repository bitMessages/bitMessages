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
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.feature.call.bar.CallBarComponent.GroupCall
import com.yet1other.bit.feature.call.bar.CallBarComponent.Model
import com.yet1other.bit.feature.call.countSeconds
import com.yet1other.bit.feature.call.secondsSince
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

internal class DefaultCallBarComponent(
    componentContext: ComponentContext,
    private val calls: GroupCallRepository,
    private val ongoing: OngoingCalls,
    private val peers: PeerRepository,
    private val clock: MonotonicClock,
    private val chat: ChatId,
) : CallBarComponent, ComponentContext by componentContext {

    private val state = MutableValue(Model())
    override val model: Value<Model> = state

    init {
        coroutineScope().launch {
            combine(calls.around, ongoing.call) { around, call ->
                    around[chat].takeUnless { call?.with == OngoingCall.With.Group(chat) }
                }
                .distinctUntilChanged()
                .collectLatest { if (it == null) state.value = Model() else show(it) }
        }
    }

    private suspend fun show(call: GroupCallAround) = coroutineScope {
        launch {
            peers.peers(call.people.toSet() + call.host).collect { known ->
                val host = known[call.host] ?: return@collect
                val seconds = state.value.call?.seconds ?: clock.secondsSince(call.startedMs)
                val others = call.people.filter { it != call.host }.mapNotNull { known[it]?.name }
                state.value = Model(GroupCall(others, host.name, seconds, call.isFull))
            }
        }
        clock.countSeconds(call.startedMs) { seconds ->
            state.update { shown -> Model(shown.call?.copy(seconds = seconds)) }
        }
    }
}

@Inject
internal class DefaultCallBarComponentFactory(
    private val calls: GroupCallRepository,
    private val ongoing: OngoingCalls,
    private val peers: PeerRepository,
    private val clock: MonotonicClock,
) : CallBarComponent.Factory {
    override fun invoke(componentContext: ComponentContext, chat: ChatId): CallBarComponent =
        DefaultCallBarComponent(componentContext, calls, ongoing, peers, clock, chat)
}
