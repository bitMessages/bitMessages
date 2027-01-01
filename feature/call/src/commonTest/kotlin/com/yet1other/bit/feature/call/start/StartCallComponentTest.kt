package com.yet1other.bit.feature.call.start

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.CallSupport
import com.yet1other.bit.domain.call.CallsAround
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.call.FakeCallRepository
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.ANNA
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.SAM
import com.yet1other.bit.feature.call.FakeMicrophone
import com.yet1other.bit.feature.call.FakePeers
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.start.StartCallComponent.Output
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class StartCallComponentTest {

    private val calls = FakeCallRepository()
    private val microphone = FakeMicrophone()
    private var meshTurnedOn = 0
    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
    }

    private fun start() =
        DefaultStartCallComponent(
            DefaultComponentContext(lifecycle),
            calls,
            FakePeers,
            microphone,
            { meshTurnedOn++ },
            SAM,
            outputs::add,
        )

    private val StartCallComponent.question
        get() = questionSlot.value.child?.instance

    @Test
    fun itRingsAtOnceWhenNothingIsInTheWay() {
        val start = start()
        assertEquals(CallStage.Calling, calls.call.value?.stage)
        assertEquals(null, start.question)
        assertEquals(listOf<Output>(Output.Done), outputs)
    }

    @Test
    fun itSaysWhatIsInTheWay() {
        val sam = PeerName("Sam", SAM.code)
        listOf(
                CallsAround(CallSupport.Yes, true, emptyMap()) to CallQuestion.NotInRange(sam),
                CallsAround(CallSupport.Yes, true, mapOf(SAM to false)) to CallQuestion.NeedsUpdate(sam),
                CallsAround(CallSupport.Yes, false, emptyMap()) to CallQuestion.MeshOff,
                CallsAround(CallSupport.No, true, mapOf(SAM to true)) to CallQuestion.PhoneCannot,
            )
            .forEach { (around, question) ->
                calls.around.value = around
                assertEquals(question, start().question?.question)
            }
        assertEquals(emptyList(), calls.asked)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun aVoiceMessageTakesThePlaceOfACallOutOfRange() {
        calls.around.value = CallsAround(CallSupport.Yes, meshOn = true, near = emptyMap())
        assertNotNull(start().question).onConfirmClicked()
        assertEquals(listOf<Output>(Output.RecordVoice), outputs)
    }

    @Test
    fun theMeshIsTurnedOnFromTheSheet() {
        calls.around.value = CallsAround(CallSupport.Yes, meshOn = false, near = emptyMap())
        assertNotNull(start().question).onConfirmClicked()
        assertEquals(1, meshTurnedOn)
        assertEquals(listOf<Output>(Output.Done), outputs)
    }

    @Test
    fun theMicrophoneIsExplainedBeforeTheSystemAsks() {
        microphone.permission = MicrophonePermission.NotAsked
        val start = start()
        assertEquals(CallQuestion.Microphone, start.question?.question)
        assertEquals(emptyList(), calls.asked)

        assertNotNull(start.question).onConfirmClicked()
        assertEquals(listOf("call"), calls.asked)
        assertEquals(listOf<Output>(Output.Done), outputs)
    }

    @Test
    fun aRefusedMicrophoneRingsNowhere() {
        microphone.permission = MicrophonePermission.NotAsked
        microphone.answer = MicrophonePermission.Denied
        assertNotNull(start().question).onConfirmClicked()
        assertEquals(emptyList(), calls.asked)
        assertEquals(listOf<Output>(Output.Done), outputs)
    }

    @Test
    fun aMicrophoneThatIsOffLeadsToTheSettings() {
        microphone.permission = MicrophonePermission.Denied
        val start = start()
        assertEquals(CallQuestion.MicrophoneOff, start.question?.question)
        assertNotNull(start.question).onConfirmClicked()
        assertEquals(1, microphone.settingsOpened)
        assertEquals(emptyList(), calls.asked)
    }

    @Test
    fun anotherCallIsLeftOnlyAfterAYes() {
        calls.set(ANNA, CallStage.Talking(sinceMs = 0))
        val start = start()
        assertEquals(CallQuestion.Leave(PeerName("Sam", ANNA.code)), start.question?.question)
        assertEquals(emptyList(), calls.asked)

        assertNotNull(start.question).onConfirmClicked()
        assertEquals(listOf("hang up", "call"), calls.asked)
        assertEquals(SAM, calls.call.value?.peer)
        assertEquals(listOf<Output>(Output.Done), outputs)
    }

    @Test
    fun aCallWithThemGoesOn() {
        calls.set(SAM, CallStage.Talking(sinceMs = 0))
        start()
        assertEquals(emptyList(), calls.asked)
        assertEquals(listOf<Output>(Output.Done), outputs)
    }

    @Test
    fun aCallThatIsOverIsNotInTheWay() {
        calls.set(ANNA, CallStage.Over(CallOutcome.Lost, seconds = 5))
        start()
        assertEquals(listOf("call"), calls.asked)
    }
}
