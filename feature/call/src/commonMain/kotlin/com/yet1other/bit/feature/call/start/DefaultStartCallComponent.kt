package com.yet1other.bit.feature.call.start

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.question.DefaultCallQuestionComponent
import com.yet1other.bit.feature.call.start.StartCallComponent.Output
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

internal class DefaultStartCallComponent(
    componentContext: ComponentContext,
    private val calls: CallRepository,
    private val peers: PeerRepository,
    private val microphone: MicrophoneAccess,
    private val turnMeshOn: suspend () -> Unit,
    private val peer: PeerId,
    private val onOutput: (Output) -> Unit,
) : StartCallComponent, ComponentContext by componentContext {

    private val scope = coroutineScope()
    private val navigation = SlotNavigation<CallQuestion>()

    override val questionSlot: Value<ChildSlot<*, CallQuestionComponent>> =
        childSlot(source = navigation, serializer = null, handleBackButton = true) { question, _ ->
            DefaultCallQuestionComponent(question, { onConfirmed(question) }, { onOutput(Output.Done) })
        }

    init {
        // A turn later: the parent gets the component back before any output.
        scope.launch {
            yield()
            begin()
        }
    }

    private suspend fun begin() {
        val reason = reason()
        val running = calls.call.first()?.takeIf { it.stage !is CallStage.Over }
        when {
            reason != null -> navigation.activate(reason)
            running == null -> withMicrophone()
            // It is on the screen already, as a strip.
            running.peer == peer -> onOutput(Output.Done)
            else -> navigation.activate(CallQuestion.Leave(name(running.peer)))
        }
    }

    /** Why it cannot ring at [peer] now; null when it can. */
    private suspend fun reason(): CallQuestion? =
        when (calls.around.first().reach(peer)) {
            // A build without calls has no button for them.
            CallReach.Off,
            CallReach.Ready -> null
            CallReach.NotInRange -> CallQuestion.NotInRange(name(peer))
            CallReach.MeshOff -> CallQuestion.MeshOff
            CallReach.TheyCannot -> CallQuestion.NeedsUpdate(name(peer))
            CallReach.ThisPhoneCannot -> CallQuestion.PhoneCannot
        }

    private suspend fun name(of: PeerId): PeerName = peers.peer(of).first().name

    private suspend fun withMicrophone() {
        when (microphone.current()) {
            MicrophonePermission.Granted -> ring()
            MicrophonePermission.NotAsked -> navigation.activate(CallQuestion.Microphone)
            MicrophonePermission.Denied -> navigation.activate(CallQuestion.MicrophoneOff)
        }
    }

    private suspend fun ring() {
        // They may have gone, or called first, while the microphone was asked for.
        val reason = if (calls.call(peer)) null else reason()
        if (reason == null) onOutput(Output.Done) else navigation.activate(reason)
    }

    private fun onConfirmed(question: CallQuestion) {
        when (question) {
            CallQuestion.Microphone -> {
                navigation.dismiss()
                scope.launch {
                    // A refusal is an answer: nothing more is asked.
                    if (microphone.request() == MicrophonePermission.Granted) ring() else onOutput(Output.Done)
                }
            }
            CallQuestion.MicrophoneOff -> {
                microphone.openSettings()
                onOutput(Output.Done)
            }
            CallQuestion.MeshOff ->
                scope.launch {
                    turnMeshOn()
                    onOutput(Output.Done)
                }
            is CallQuestion.NotInRange,
            is CallQuestion.NeedsUpdate -> onOutput(Output.RecordVoice)
            is CallQuestion.Leave -> {
                navigation.dismiss()
                scope.launch {
                    calls.hangUp()
                    calls.call.first { it == null || it.stage is CallStage.Over }
                    withMicrophone()
                }
            }
            CallQuestion.PhoneCannot,
            CallQuestion.StillTalking -> onOutput(Output.Done)
        }
    }
}

@Inject
internal class DefaultStartCallComponentFactory(
    private val calls: CallRepository,
    private val peers: PeerRepository,
    private val microphone: MicrophoneAccess,
    private val settings: SettingsRepository,
) : StartCallComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        peer: PeerId,
        onOutput: (Output) -> Unit,
    ): StartCallComponent =
        DefaultStartCallComponent(
            componentContext,
            calls,
            peers,
            microphone,
            { settings.setMeshOn(true) },
            peer,
            onOutput,
        )
}
