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
import com.yet1other.bit.domain.call.Battery
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.call.OngoingCalls
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.question.CallWith
import com.yet1other.bit.feature.call.question.DefaultCallQuestionComponent
import com.yet1other.bit.feature.call.start.StartCallComponent.Output
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

internal class DefaultStartCallComponent(
    componentContext: ComponentContext,
    private val starter: CallStarter,
    private val ongoing: OngoingCalls,
    private val wordsFor: suspend (OngoingCall.With) -> CallWith,
    private val microphone: MicrophoneAccess,
    private val turnMeshOn: suspend () -> Unit,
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
        val reason = starter.reason()
        val running = ongoing.call.first()
        when {
            // It is on the screen already, as a strip.
            running?.with == starter.with -> onOutput(Output.Done)
            reason != null -> navigation.activate(reason)
            running == null -> explain()
            else ->
                navigation.activate(CallQuestion.Leave(wordsFor(running.with), running.isHost, joins = starter.joins()))
        }
    }

    private suspend fun explain() {
        val question = starter.question()
        if (question == null) proceed() else navigation.activate(question)
    }

    private suspend fun proceed() {
        if (!starter.needsMicrophone) return start()
        when (microphone.current()) {
            MicrophonePermission.Granted -> start()
            MicrophonePermission.NotAsked -> navigation.activate(CallQuestion.Microphone)
            MicrophonePermission.Denied -> navigation.activate(CallQuestion.MicrophoneOff)
        }
    }

    private suspend fun start() {
        // They may have gone, or called first, while the microphone was asked for.
        val reason = if (starter.start()) null else starter.reason()
        if (reason == null) onOutput(Output.Done) else navigation.activate(reason)
    }

    private fun onConfirmed(question: CallQuestion) {
        when (question) {
            CallQuestion.Microphone ->
                then {
                    // A refusal is an answer: nothing more is asked.
                    if (microphone.request() == MicrophonePermission.Granted) start() else onOutput(Output.Done)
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
            is CallQuestion.Leave ->
                then {
                    ongoing.leave()
                    explain()
                }
            is CallQuestion.StartGroup,
            CallQuestion.ListenLive,
            CallQuestion.OpenLive -> then { proceed() }
            else -> onOutput(Output.Done)
        }
    }

    /** The sheet goes at once, whatever comes after it. */
    private fun then(next: suspend () -> Unit) {
        navigation.dismiss()
        scope.launch { next() }
    }
}

@Inject
internal class DefaultStartCallComponentFactory(
    private val calls: CallRepository,
    private val groupCalls: GroupCallRepository,
    private val live: LiveCallRepository,
    private val ongoing: OngoingCalls,
    private val peers: PeerRepository,
    private val groups: GroupRepository,
    private val microphone: MicrophoneAccess,
    private val battery: Battery,
    private val settings: SettingsRepository,
) : StartCallComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        target: CallTarget,
        onOutput: (Output) -> Unit,
    ): StartCallComponent =
        DefaultStartCallComponent(
            componentContext,
            when (target) {
                is CallTarget.Person -> PersonCallStarter(calls, peers, target.peer)
                is CallTarget.Group -> GroupCallStarter(calls, groupCalls, groups, battery, target.chat)
                CallTarget.Live -> LiveCallStarter(calls, live)
            },
            ongoing,
            ::words,
            microphone,
            { settings.setMeshOn(true) },
            onOutput,
        )

    private suspend fun words(with: OngoingCall.With): CallWith =
        when (with) {
            is OngoingCall.With.Person -> CallWith.Person(peers.peer(with.peer).first().name)
            is OngoingCall.With.Group -> CallWith.Group(groups.group(with.chat).first()?.summary?.name.orEmpty())
            OngoingCall.With.Live -> CallWith.Live
        }
}
