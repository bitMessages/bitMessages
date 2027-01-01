package com.yet1other.bit.feature.call.main

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.call.FakeCallRepository
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.SAM
import com.yet1other.bit.feature.call.FakeMicrophone
import com.yet1other.bit.feature.call.FakePeers
import com.yet1other.bit.feature.call.main.CallComponent.Output
import com.yet1other.bit.feature.call.main.CallComponent.Sheet
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.start.CallTarget
import com.yet1other.bit.feature.call.start.StartCallComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class CallComponentTest {

    private val dispatcher = StandardTestDispatcher()
    private val calls = FakeCallRepository()
    private val microphone = FakeMicrophone()
    private val back = BackDispatcher()
    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()
    private val started = mutableListOf<CallTarget>()
    private var startOutput: (StartCallComponent.Output) -> Unit = {}

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun test(stage: CallStage, body: suspend TestScope.(CallComponent) -> Unit) =
        runTest(dispatcher) {
            lifecycle.resume()
            calls.set(SAM, stage)
            val component =
                DefaultCallComponent(
                    DefaultComponentContext(lifecycle, backHandler = back),
                    calls,
                    FakePeers,
                    { CHAT },
                    microphone,
                    { currentTime },
                    { _, target, onOutput ->
                        started += target
                        startOutput = onOutput
                        object : StartCallComponent {
                            override val questionSlot
                                get() = error("not here")
                        }
                    },
                    calls.call.value?.id ?: 0,
                    outputs::add,
                )
            runCurrent()
            body(component)
            lifecycle.destroy()
        }

    private val CallComponent.sheet
        get() = sheetSlot.value.child?.instance

    private val CallComponent.question
        get() = (sheet as? Sheet.Question)?.component

    @Test
    fun itCountsHowLongTheyTalk() =
        test(CallStage.Calling) { component ->
            assertEquals("Sam", component.model.value.peer?.nickname)
            advanceTimeBy(5_000)
            assertEquals(0, component.model.value.seconds)

            calls.set(SAM, CallStage.Talking(sinceMs = currentTime))
            runCurrent()
            advanceTimeBy(61_500)
            assertEquals(61, component.model.value.seconds)

            calls.set(SAM, CallStage.Over(CallOutcome.Ended, seconds = 62))
            runCurrent()
            assertEquals(62, component.model.value.seconds)
        }

    @Test
    fun backMakesThePageSmallAndThenLeavesTheApp() =
        test(CallStage.Talking(sinceMs = 0)) { component ->
            assertTrue(back.back())
            assertFalse(component.model.value.isOpen)
            assertTrue(component.model.value.hasTile)
            assertFalse(back.back())

            component.onTileDropped()
            assertFalse(component.model.value.hasTile)
            component.onOpenClicked()
            assertTrue(component.model.value.isOpen && component.model.value.hasTile)
        }

    @Test
    fun aCallThatBreaksOffComesBackInFront() =
        test(CallStage.Talking(sinceMs = 0)) { component ->
            component.onMinimizeClicked()
            calls.set(SAM, CallStage.Over(CallOutcome.Lost, seconds = 9))
            runCurrent()
            assertTrue(component.model.value.isOpen)

            assertTrue(back.back())
            assertNull(calls.call.value)
        }

    @Test
    fun anOrdinaryEndLeavesTheUserWhereTheyAre() =
        test(CallStage.Talking(sinceMs = 0)) { component ->
            component.onMinimizeClicked()
            calls.set(SAM, CallStage.Over(CallOutcome.Ended, seconds = 9))
            runCurrent()
            assertFalse(component.model.value.isOpen)
        }

    @Test
    fun aLongCallAsksOnceAndEveryAnswerButEndGoesOn() =
        test(CallStage.Talking(sinceMs = 0)) { component ->
            calls.set(SAM, CallStage.Talking(sinceMs = 0, asksToGoOn = true))
            runCurrent()
            assertEquals(CallQuestion.StillTalking, component.question?.question)
            // The slot has Back before the page.
            assertTrue(back.back())
            assertNull(component.sheet)
            assertTrue(component.model.value.isOpen)
        }

    @Test
    fun theLongCallEndsOnlyFromItsButton() =
        test(CallStage.Talking(sinceMs = 0)) { component ->
            calls.set(SAM, CallStage.Talking(sinceMs = 0, asksToGoOn = true))
            runCurrent()
            component.question?.onDismissed()
            assertEquals(listOf("go on"), calls.asked)

            calls.set(SAM, CallStage.Talking(sinceMs = 0))
            runCurrent()
            calls.set(SAM, CallStage.Talking(sinceMs = 0, asksToGoOn = true))
            runCurrent()
            component.question?.onOtherClicked()
            runCurrent()
            assertEquals(listOf("go on", "hang up"), calls.asked)
            assertNull(component.sheet)
        }

    @Test
    fun theQuestionGoesWhenItWasAnsweredElsewhere() =
        test(CallStage.Talking(sinceMs = 0, asksToGoOn = true)) { component ->
            assertEquals(CallQuestion.StillTalking, component.question?.question)
            calls.set(SAM, CallStage.Talking(sinceMs = 0))
            runCurrent()
            assertNull(component.sheet)
        }

    @Test
    fun anAnswerNeedsTheMicrophone() =
        test(CallStage.Incoming) { component ->
            microphone.permission = MicrophonePermission.Denied
            component.onAcceptClicked()
            runCurrent()
            assertEquals(emptyList(), calls.asked)
            assertEquals(CallQuestion.MicrophoneOff, component.question?.question)
            component.question?.onConfirmClicked()
            assertEquals(1, microphone.settingsOpened)

            microphone.permission = MicrophonePermission.NotAsked
            component.onAcceptClicked()
            runCurrent()
            assertEquals(listOf("accept"), calls.asked)
        }

    @Test
    fun aReplyWithAMessageDeclinesTheCall() =
        test(CallStage.Incoming) { component ->
            component.onChatClicked()
            runCurrent()
            assertEquals(listOf("hang up"), calls.asked)
            assertEquals(listOf<Output>(Output.OpenChat(CHAT, withRecorder = false)), outputs)
        }

    @Test
    fun theChatOpensUnderACallThatGoesOn() =
        test(CallStage.Talking(sinceMs = 0)) { component ->
            component.onChatClicked()
            runCurrent()
            assertEquals(emptyList(), calls.asked)
            assertFalse(component.model.value.isOpen)
            assertEquals(listOf<Output>(Output.OpenChat(CHAT, withRecorder = false)), outputs)
        }

    @Test
    fun afterACallTheyCanCallAgainOrRecord() =
        test(CallStage.Over(CallOutcome.NoAnswer, seconds = 0)) { component ->
            component.onCallAgainClicked()
            assertEquals(listOf<CallTarget>(CallTarget.Person(SAM)), started)
            assertIs<Sheet.Start>(component.sheet)

            startOutput(StartCallComponent.Output.RecordVoice)
            runCurrent()
            assertNull(component.sheet)
            assertNull(calls.call.value)
            assertEquals(listOf<Output>(Output.OpenChat(CHAT, withRecorder = true)), outputs)
        }

    @Test
    fun muteAndSpeakerAreSwitches() =
        test(CallStage.Talking(sinceMs = 0)) { component ->
            component.onMuteClicked()
            component.onSpeakerClicked()
            runCurrent()
            assertEquals(true to false, component.model.value.call?.let { it.muted to it.speaker })
            component.onMuteClicked()
            runCurrent()
            assertEquals(false, component.model.value.call?.muted)
        }

    private companion object {
        val CHAT = ChatId(7)
    }
}
