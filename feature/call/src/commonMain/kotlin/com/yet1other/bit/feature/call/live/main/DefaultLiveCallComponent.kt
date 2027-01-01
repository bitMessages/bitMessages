package com.yet1other.bit.feature.call.live.main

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
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.live.LiveAreaRepository
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.call.countDown
import com.yet1other.bit.feature.call.countSeconds
import com.yet1other.bit.feature.call.live.main.LiveCallComponent.Model
import com.yet1other.bit.feature.call.live.main.LiveCallComponent.Output
import com.yet1other.bit.feature.call.live.main.LiveCallComponent.Sheet
import com.yet1other.bit.feature.call.live.person.DefaultLivePersonComponent
import com.yet1other.bit.feature.call.live.person.LivePersonComponent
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal class DefaultLiveCallComponent(
    componentContext: ComponentContext,
    private val live: LiveCallRepository,
    private val peers: PeerRepository,
    private val liveChat: suspend () -> ChatId,
    private val chatWith: suspend (PeerId) -> ChatId?,
    private val microphone: MicrophoneAccess,
    private val clock: MonotonicClock,
    private val startCall: StartCallComponent.Factory,
    private val blockPeer: BlockPeerComponent.Factory,
    private val id: Long,
    private val onOutput: (Output) -> Unit,
) : LiveCallComponent, ComponentContext by componentContext {

    private val scope = coroutineScope()
    private val state = MutableValue(Model())
    private val sheetNavigation = SlotNavigation<SheetConfig>()
    private val back = BackCallback { onBack() }

    init {
        // Before the slot: Back goes to the newest one first, so an open sheet closes before the page.
        backHandler.register(back)
    }

    override val model: Value<Model> = state
    override val loudness: StateFlow<Float> = live.loudness.stateIn(scope, SharingStarted.Eagerly, 0f)
    override val sheetSlot: Value<ChildSlot<*, Sheet>> =
        childSlot(source = sheetNavigation, serializer = null, handleBackButton = true, childFactory = ::sheet)

    private val call: Flow<LiveCall> = live.call.filterNotNull().filter { it.id == id }

    init {
        scope.launch { call.collect(::show) }
        scope.launch { follow() }
        scope.launch { count() }
        scope.launch { countLeft() }
    }

    private fun show(call: LiveCall) {
        val wasOn = state.value.call?.end == null
        // A name belongs to the voice: it never stands beside the voice of somebody else.
        val talker = (call.voice as? LiveCallVoice.Theirs)?.peer
        state.update { it.copy(call = call, talker = it.talker?.takeIf { shown -> shown.id == talker }) }
        if (call.end != null && wasOn) {
            sheetNavigation.dismiss()
            // Why it ended is on the page.
            setOpen(true)
        }
    }

    /** The people: also somebody far away, whom this phone may know by the code alone. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow() {
        call
            .map { (it.voice as? LiveCallVoice.Theirs)?.peer to it.spokeBefore }
            .distinctUntilChanged()
            .flatMapLatest { (talker, before) ->
                peers.peers(before.toSet() + listOfNotNull(talker)).map { known ->
                    talker?.let(known::get) to before.mapNotNull(known::get)
                }
            }
            .collect { (talker, before) -> state.update { it.copy(talker = talker, spokeBefore = before) } }
    }

    /** The clock of the call. It stands still once the call is over. */
    private suspend fun count() {
        call
            .map { call -> call.sinceMs.takeIf { call.end == null } }
            .distinctUntilChanged()
            .collectLatest { since ->
                if (since != null) clock.countSeconds(since) { seconds -> state.update { it.copy(seconds = seconds) } }
            }
    }

    private suspend fun countLeft() {
        call
            .map {
                when (val voice = it.voice) {
                    is LiveCallVoice.Mine -> voice.untilMs
                    is LiveCallVoice.Nobody -> voice.pauseUntilMs
                    else -> 0
                }
            }
            .distinctUntilChanged()
            .collectLatest { until -> clock.countDown(until) { left -> state.update { it.copy(secondsLeft = left) } } }
    }

    private fun setOpen(open: Boolean) {
        back.isEnabled = open
        // The page, seen again, brings the tile back.
        state.update { it.copy(isOpen = open, hasTile = open || it.hasTile) }
    }

    private fun onBack() {
        if (state.value.call?.end == null) onMinimizeClicked() else onCloseClicked()
    }

    override fun onMinimizeClicked() = setOpen(false)

    override fun onOpenClicked() = setOpen(true)

    override fun onTileDropped() = state.update { it.copy(hasTile = false) }

    override fun onLeaveClicked() = live.leave()

    override fun onSpeakerClicked() {
        state.value.call?.let { live.speaker(!it.speaker) }
    }

    override fun onTalkClicked() {
        scope.launch { if (live.isWarned.first()) talk() else ask(CallQuestion.TalkLive) }
    }

    private suspend fun talk() {
        when (microphone.current()) {
            MicrophonePermission.Granted -> live.talk()
            MicrophonePermission.NotAsked -> ask(CallQuestion.Microphone)
            MicrophonePermission.Denied -> ask(CallQuestion.MicrophoneOff)
        }
    }

    override fun onStopClicked() = live.stop()

    override fun onPersonClicked(peer: PeerId) = sheetNavigation.activate(SheetConfig.Person(peer))

    override fun onChatClicked() {
        scope.launch {
            // Without the chat there is nothing to open, and the page stays.
            storing(onNotStored = {}) { openChat(liveChat()) }
        }
    }

    private fun openChat(chat: ChatId) {
        sheetNavigation.dismiss()
        // First the way out: closing the call ends this component.
        onOutput(Output.OpenChat(chat))
        if (state.value.call?.end == null) onMinimizeClicked() else onCloseClicked()
    }

    override fun onAgainClicked() = sheetNavigation.activate(SheetConfig.Start)

    override fun onCloseClicked() = live.dismiss(id)

    private fun ask(question: CallQuestion) = sheetNavigation.activate(SheetConfig.Question(question))

    private fun sheet(config: SheetConfig, context: ComponentContext): Sheet =
        when (config) {
            is SheetConfig.Question -> Sheet.Question(question(config.question))
            SheetConfig.Start -> Sheet.Start(startCall(context, CallTarget.Live) { sheetNavigation.dismiss() })
            is SheetConfig.Person -> Sheet.Person(person(config, context))
            is SheetConfig.Block ->
                Sheet.Block(blockPeer(context, config.peer, config.nickname) { onBlockOutput(config.peer, it) })
        }

    private fun question(question: CallQuestion): CallQuestionComponent =
        DefaultCallQuestionComponent(question, { onConfirmed(question) }, sheetNavigation::dismiss)

    private fun onConfirmed(question: CallQuestion) {
        sheetNavigation.dismiss()
        when (question) {
            CallQuestion.TalkLive ->
                scope.launch {
                    // Not stored: the user is warned once more next time.
                    storing(onNotStored = {}) { live.setWarned() }
                    talk()
                }
            CallQuestion.Microphone ->
                // A refusal is an answer: nothing more is asked.
                scope.launch { if (microphone.request() == MicrophonePermission.Granted) live.talk() }
            CallQuestion.MicrophoneOff -> microphone.openSettings()
            else -> Unit
        }
    }

    private fun person(config: SheetConfig.Person, context: ComponentContext): LivePersonComponent =
        DefaultLivePersonComponent(context, live, peers, chatWith, config.peer, config.failure) { output ->
            when (output) {
                DefaultLivePersonComponent.Output.Done -> sheetNavigation.dismiss()
                is DefaultLivePersonComponent.Output.OpenChat -> openChat(output.id)
                is DefaultLivePersonComponent.Output.Block ->
                    sheetNavigation.activate(SheetConfig.Block(output.peer.id, output.peer.nickname))
            }
        }

    private fun onBlockOutput(peer: PeerId, output: BlockPeerComponent.Output) =
        when (output) {
            BlockPeerComponent.Output.Blocked,
            BlockPeerComponent.Output.Cancelled -> sheetNavigation.dismiss()
            BlockPeerComponent.Output.NotSaved ->
                sheetNavigation.activate(SheetConfig.Person(peer, LivePersonComponent.Failure.Block))
        }

    /** Not saved: a call does not live longer than the process. */
    private sealed interface SheetConfig {
        data class Question(val question: CallQuestion) : SheetConfig

        data object Start : SheetConfig

        data class Person(val peer: PeerId, val failure: LivePersonComponent.Failure? = null) : SheetConfig

        data class Block(val peer: PeerId, val nickname: String?) : SheetConfig
    }
}

@Inject
internal class DefaultLiveCallComponentFactory(
    private val live: LiveCallRepository,
    private val peers: PeerRepository,
    private val area: LiveAreaRepository,
    private val chats: ChatRepository,
    private val microphone: MicrophoneAccess,
    private val clock: MonotonicClock,
    private val startCall: StartCallComponent.Factory,
    private val blockPeer: BlockPeerComponent.Factory,
) : LiveCallComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        id: Long,
        onOutput: (Output) -> Unit,
    ): LiveCallComponent =
        DefaultLiveCallComponent(
            componentContext,
            live,
            peers,
            area::chat,
            chats::privateChat,
            microphone,
            clock,
            startCall,
            blockPeer,
            id,
            onOutput,
        )
}
