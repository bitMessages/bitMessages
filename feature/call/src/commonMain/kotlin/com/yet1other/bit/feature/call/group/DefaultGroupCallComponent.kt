package com.yet1other.bit.feature.call.group

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import com.arkivanov.essenty.backhandler.BackCallback
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallOutcome
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.countSeconds
import com.yet1other.bit.feature.call.group.GroupCallComponent.Model
import com.yet1other.bit.feature.call.group.GroupCallComponent.Output
import com.yet1other.bit.feature.call.group.GroupCallComponent.Person
import com.yet1other.bit.feature.call.group.GroupCallComponent.Sheet
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.question.DefaultCallQuestionComponent
import com.yet1other.bit.feature.call.start.CallTarget
import com.yet1other.bit.feature.call.start.StartCallComponent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal class DefaultGroupCallComponent(
    componentContext: ComponentContext,
    private val calls: GroupCallRepository,
    private val groups: GroupRepository,
    private val peers: PeerRepository,
    private val clock: MonotonicClock,
    private val startCall: StartCallComponent.Factory,
    private val id: Long,
    private val onOutput: (Output) -> Unit,
) : GroupCallComponent, ComponentContext by componentContext {

    private val scope = coroutineScope()
    private val state = MutableValue(Model())
    private val sheetNavigation = SlotNavigation<SheetConfig>()
    private val back = BackCallback { onBack() }

    init {
        // Before the slot: Back goes to the newest one first, so an open sheet closes before the page.
        backHandler.register(back)
    }

    override val model: Value<Model> = state
    override val speaking: StateFlow<Set<Int>> = calls.speaking.stateIn(scope, SharingStarted.Eagerly, emptySet())
    override val sheetSlot: Value<ChildSlot<*, Sheet>> =
        childSlot(source = sheetNavigation, serializer = null, handleBackButton = true, childFactory = ::sheet)

    private val call: Flow<GroupCall> = calls.call.filterNotNull().filter { it.id == id }

    init {
        scope.launch { call.collect(::show) }
        scope.launch { follow() }
        scope.launch { count() }
    }

    /** Who they are: most are members this phone knows of, and the host may know of a new one first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow() {
        call
            .distinctUntilChanged { old, new -> old.people == new.people && old.host == new.host }
            .flatMapLatest { call ->
                combine(groups.group(call.chat), peers.peers(call.people.values.toSet() + listOfNotNull(call.host))) {
                    group,
                    peers ->
                    Triple(group, people(call, group, peers), call.host?.let { peers[it]?.name })
                }
            }
            .collect { (group, people, host) ->
                state.update {
                    it.copy(
                        name = group?.summary?.name ?: it.name,
                        avatar = group?.summary?.avatar ?: it.avatar,
                        people = people,
                        host = host,
                    )
                }
            }
    }

    private fun people(call: GroupCall, group: Group?, peers: Map<PeerId, Peer>): List<Person> {
        val you = group?.members?.firstOrNull { it.you }?.peer
        return call.people.entries
            .sortedBy { it.key }
            .mapNotNull { (place, id) ->
                val isYou = id == you?.id
                val peer = (if (isYou) you else peers[id]) ?: return@mapNotNull null
                Person(place, peer, isYou, isHost = if (call.host == null) isYou else id == call.host)
            }
            .sortedBy { it.isYou }
    }

    private fun show(call: GroupCall) {
        val before = state.value.call?.stage
        state.update { it.copy(call = call) }
        val asked = (before as? GroupCallStage.Talking)?.asksToGoOn == true
        val asks = (call.stage as? GroupCallStage.Talking)?.asksToGoOn == true
        val over = call.stage as? GroupCallStage.Over
        when {
            asks && !asked -> ask(CallQuestion.StillHosting)
            asked && !asks -> sheetNavigation.dismiss()
            over != null && before !is GroupCallStage.Over -> {
                sheetNavigation.dismiss()
                // Why it ended is on the page, unless the user left it.
                if (over.outcome != GroupCallOutcome.Left) setOpen(true)
            }
        }
    }

    /** The clock of the call. It stands still once the call is over. */
    private suspend fun count() {
        call
            .map { (it.stage as? GroupCallStage.Talking)?.sinceMs }
            .distinctUntilChanged()
            .collectLatest { since ->
                if (since != null) clock.countSeconds(since) { seconds -> state.update { it.copy(seconds = seconds) } }
            }
    }

    private fun setOpen(open: Boolean) {
        back.isEnabled = open
        // The page, seen again, brings the tile back.
        state.update { it.copy(isOpen = open, hasTile = open || it.hasTile) }
    }

    private fun onBack() {
        if (state.value.call?.stage is GroupCallStage.Over) onCloseClicked() else onMinimizeClicked()
    }

    override fun onMinimizeClicked() = setOpen(false)

    override fun onOpenClicked() = setOpen(true)

    override fun onTileDropped() = state.update { it.copy(hasTile = false) }

    override fun onLeaveClicked() {
        val call = state.value.call ?: return
        if (call.host == null && call.people.size > 1) ask(CallQuestion.EndForEveryone) else calls.leave()
    }

    override fun onMuteClicked() {
        state.value.call?.let { calls.mute(!it.muted) }
    }

    override fun onSpeakerClicked() {
        state.value.call?.let { calls.speaker(!it.speaker) }
    }

    override fun onChatClicked() {
        val call = state.value.call ?: return
        if (call.stage is GroupCallStage.Over) onCloseClicked() else onMinimizeClicked()
        onOutput(Output.OpenChat(call.chat))
    }

    override fun onAgainClicked() {
        state.value.call?.let { sheetNavigation.activate(SheetConfig.Start(CallTarget.Group(it.chat))) }
    }

    override fun onCloseClicked() = calls.dismiss(id)

    private fun ask(question: CallQuestion) = sheetNavigation.activate(SheetConfig.Question(question))

    private fun sheet(config: SheetConfig, context: ComponentContext): Sheet =
        when (config) {
            is SheetConfig.Question -> Sheet.Question(question(config.question))
            is SheetConfig.Start -> Sheet.Start(startCall(context, config.target) { sheetNavigation.dismiss() })
        }

    private fun question(question: CallQuestion): CallQuestionComponent =
        if (question == CallQuestion.StillHosting) {
            // Anything but "End for everyone" is somebody who is still there.
            DefaultCallQuestionComponent(question, ::goOn, ::goOn, onOther = ::leave)
        } else {
            DefaultCallQuestionComponent(question, ::leave, sheetNavigation::dismiss)
        }

    private fun goOn() {
        sheetNavigation.dismiss()
        calls.goOn()
    }

    private fun leave() {
        sheetNavigation.dismiss()
        calls.leave()
    }

    /** Not saved: a call does not live longer than the process. */
    private sealed interface SheetConfig {
        data class Question(val question: CallQuestion) : SheetConfig

        data class Start(val target: CallTarget) : SheetConfig
    }
}

@Inject
internal class DefaultGroupCallComponentFactory(
    private val calls: GroupCallRepository,
    private val groups: GroupRepository,
    private val peers: PeerRepository,
    private val clock: MonotonicClock,
    private val startCall: StartCallComponent.Factory,
) : GroupCallComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        id: Long,
        onOutput: (Output) -> Unit,
    ): GroupCallComponent =
        DefaultGroupCallComponent(componentContext, calls, groups, peers, clock, startCall, id, onOutput)
}
