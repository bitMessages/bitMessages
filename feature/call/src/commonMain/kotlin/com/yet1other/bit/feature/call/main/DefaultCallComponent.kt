package com.yet1other.bit.feature.call.main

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
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.main.CallComponent.Model
import com.yet1other.bit.feature.call.main.CallComponent.Output
import com.yet1other.bit.feature.call.main.CallComponent.Sheet
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.question.DefaultCallQuestionComponent
import com.yet1other.bit.feature.call.start.StartCallComponent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

internal class DefaultCallComponent(
    componentContext: ComponentContext,
    private val calls: CallRepository,
    private val peers: PeerRepository,
    private val chatWith: suspend (PeerId) -> ChatId?,
    private val microphone: MicrophoneAccess,
    private val clock: MonotonicClock,
    private val startCall: StartCallComponent.Factory,
    private val id: Long,
    private val onOutput: (Output) -> Unit,
) : CallComponent, ComponentContext by componentContext {

    private val scope = coroutineScope()
    private val state = MutableValue(Model())
    private val sheetNavigation = SlotNavigation<SheetConfig>()
    private val back = BackCallback { onBack() }

    init {
        // Before the slot: Back goes to the newest one first, so an open sheet closes before the page.
        backHandler.register(back)
    }

    override val model: Value<Model> = state
    override val loudness: StateFlow<Float> = calls.loudness
    override val sheetSlot: Value<ChildSlot<*, Sheet>> =
        childSlot(source = sheetNavigation, serializer = null, handleBackButton = true, childFactory = ::sheet)

    init {
        scope.launch { follow() }
        scope.launch { count() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow() {
        calls.call
            .filterNotNull()
            .onEach { if (it.id == id) show(it) }
            .map { it.peer }
            .distinctUntilChanged()
            .flatMapLatest(peers::peer)
            .collect { peer -> state.update { it.copy(peer = peer) } }
    }

    private fun show(call: Call) {
        val before = state.value.call?.stage
        state.update { it.copy(call = call) }
        val asked = (before as? CallStage.Talking)?.asksToGoOn == true
        val asks = (call.stage as? CallStage.Talking)?.asksToGoOn == true
        val over = call.stage as? CallStage.Over
        when {
            asks && !asked -> ask(CallQuestion.StillTalking)
            asked && !asks -> sheetNavigation.dismiss()
            over != null && before !is CallStage.Over -> {
                sheetNavigation.dismiss()
                // Why it broke off is on the page. An ordinary end leaves by itself.
                if (over.outcome != CallOutcome.Ended) setOpen(true)
            }
        }
    }

    /** The clock of the call. */
    private suspend fun count() {
        calls.call
            .map { call -> call?.takeIf { it.id == id }?.stage }
            .distinctUntilChanged()
            .collectLatest { stage ->
                when (stage) {
                    is CallStage.Talking ->
                        while (true) {
                            val talkedMs = (clock.nowMs() - stage.sinceMs).coerceAtLeast(0)
                            setSeconds((talkedMs / SECOND_MS).toInt())
                            delay(SECOND_MS - talkedMs % SECOND_MS)
                        }
                    is CallStage.Over -> setSeconds(stage.seconds)
                    else -> setSeconds(0)
                }
            }
    }

    private fun setSeconds(seconds: Int) = state.update { it.copy(seconds = seconds) }

    private fun setOpen(open: Boolean) {
        back.isEnabled = open
        // The page, seen again, brings the tile back.
        state.update { it.copy(isOpen = open, hasTile = open || it.hasTile) }
    }

    private fun onBack() {
        if (state.value.call?.stage is CallStage.Over) onCloseClicked() else onMinimizeClicked()
    }

    override fun onMinimizeClicked() = setOpen(false)

    override fun onOpenClicked() = setOpen(true)

    override fun onTileDropped() = state.update { it.copy(hasTile = false) }

    override fun onAcceptClicked() {
        scope.launch {
            when (microphone.request()) {
                MicrophonePermission.Granted -> calls.accept()
                // It rings on: they can still say no, or answer after a look in the settings.
                MicrophonePermission.NotAsked,
                MicrophonePermission.Denied -> ask(CallQuestion.MicrophoneOff)
            }
        }
    }

    override fun onHangUpClicked() = calls.hangUp()

    override fun onMuteClicked() {
        state.value.call?.let { calls.mute(!it.muted) }
    }

    override fun onSpeakerClicked() {
        state.value.call?.let { calls.speaker(!it.speaker) }
    }

    override fun onChatClicked() =
        openChat(withRecorder = false) {
            when (state.value.call?.stage) {
                CallStage.Incoming -> calls.hangUp()
                is CallStage.Over -> calls.dismiss(id)
                else -> onMinimizeClicked()
            }
        }

    override fun onCallAgainClicked() {
        state.value.call?.let { sheetNavigation.activate(SheetConfig.Start(it.peer)) }
    }

    override fun onVoiceMessageClicked() = openChat(withRecorder = true) { calls.dismiss(id) }

    override fun onCloseClicked() = calls.dismiss(id)

    /** [leave] only once the chat is known: it may take this component away. */
    private fun openChat(withRecorder: Boolean, leave: () -> Unit) {
        val peer = state.value.call?.peer ?: return
        scope.launch {
            val chat = chatWith(peer)
            leave()
            if (chat != null) onOutput(Output.OpenChat(chat, withRecorder))
        }
    }

    private fun ask(question: CallQuestion) = sheetNavigation.activate(SheetConfig.Question(question))

    private fun sheet(config: SheetConfig, context: ComponentContext): Sheet =
        when (config) {
            is SheetConfig.Question -> Sheet.Question(question(config.question))
            is SheetConfig.Start ->
                Sheet.Start(
                    startCall(context, config.peer) { output ->
                        sheetNavigation.dismiss()
                        if (output == StartCallComponent.Output.RecordVoice) onVoiceMessageClicked()
                    },
                )
        }

    private fun question(question: CallQuestion): CallQuestionComponent =
        if (question == CallQuestion.StillTalking) {
            // Anything but "End the call" is somebody who is still there.
            DefaultCallQuestionComponent(question, ::goOn, ::goOn, onOther = calls::hangUp)
        } else {
            DefaultCallQuestionComponent(question, ::openSettings, sheetNavigation::dismiss)
        }

    private fun goOn() {
        sheetNavigation.dismiss()
        calls.goOn()
    }

    private fun openSettings() {
        sheetNavigation.dismiss()
        microphone.openSettings()
    }

    /** Not saved: a call does not live longer than the process. */
    private sealed interface SheetConfig {
        data class Question(val question: CallQuestion) : SheetConfig

        data class Start(val peer: PeerId) : SheetConfig
    }

    private companion object {
        const val SECOND_MS = 1_000L
    }
}

@Inject
internal class DefaultCallComponentFactory(
    private val calls: CallRepository,
    private val peers: PeerRepository,
    private val chats: ChatRepository,
    private val microphone: MicrophoneAccess,
    private val clock: MonotonicClock,
    private val startCall: StartCallComponent.Factory,
) : CallComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        id: Long,
        onOutput: (Output) -> Unit,
    ): CallComponent =
        DefaultCallComponent(
            componentContext,
            calls,
            peers,
            chats::privateChat,
            microphone,
            clock,
            startCall,
            id,
            onOutput,
        )
}
