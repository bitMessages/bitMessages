package com.yet1other.bit.feature.call.live.main

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.domain.call.live.LiveCallSound
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.ANNA
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.SAM
import com.yet1other.bit.feature.call.FakeLiveCallRepository
import com.yet1other.bit.feature.call.FakeMicrophone
import com.yet1other.bit.feature.call.FakePeers
import com.yet1other.bit.feature.call.live.main.LiveCallComponent.Output
import com.yet1other.bit.feature.call.live.main.LiveCallComponent.Sheet
import com.yet1other.bit.feature.call.live.person.LivePersonComponent
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.start.CallTarget
import com.yet1other.bit.feature.call.start.StartCallComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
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
class LiveCallComponentTest {

    private val dispatcher = StandardTestDispatcher()
    private val live = FakeLiveCallRepository()
    private val microphone = FakeMicrophone()
    private val back = BackDispatcher()
    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()
    private val started = mutableListOf<CallTarget>()
    private var privateChat: ChatId? = ANNAS_CHAT
    private var answerBlock: (BlockPeerComponent.Output) -> Unit = {}

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun test(
        liveChat: suspend () -> ChatId = { LIVE_CHAT },
        body: suspend TestScope.(LiveCallComponent) -> Unit,
    ) =
        runTest(dispatcher) {
            lifecycle.resume()
            live.set()
            val component =
                DefaultLiveCallComponent(
                    DefaultComponentContext(lifecycle, backHandler = back),
                    live,
                    FakePeers,
                    liveChat,
                    { privateChat },
                    microphone,
                    { currentTime },
                    { _, target, _ ->
                        started += target
                        object : StartCallComponent {
                            override val questionSlot
                                get() = error("not here")
                        }
                    },
                    { _, _, _, onOutput ->
                        answerBlock = onOutput
                        object : BlockPeerComponent {
                            override val model
                                get() = error("not here")

                            override fun onBlockClicked() = Unit

                            override fun onCancelClicked() = Unit
                        }
                    },
                    id = 1,
                    outputs::add,
                )
            runCurrent()
            body(component)
            lifecycle.destroy()
        }

    private val LiveCallComponent.sheet
        get() = sheetSlot.value.child?.instance

    private val LiveCallComponent.question
        get() = (sheet as? Sheet.Question)?.component

    private val LiveCallComponent.person
        get() = (sheet as? Sheet.Person)?.component

    @Test
    fun itNamesWhoSpeaksAndWhoDid() = test { component ->
        live.set(LiveCallVoice.Theirs(ANNA, LiveCallSound.Good, wasFirst = false), listOf(SAM))
        runCurrent()
        assertEquals(ANNA, component.model.value.talker?.id)
        assertEquals(listOf(SAM), component.model.value.spokeBefore.map { it.id })

        live.set(spokeBefore = listOf(ANNA, SAM))
        runCurrent()
        assertNull(component.model.value.talker)
        assertEquals(listOf(ANNA, SAM), component.model.value.spokeBefore.map { it.id })
    }

    @Test
    fun aTurnAndThePauseAfterItCountDown() = test { component ->
        live.set(LiveCallVoice.Mine(untilMs = 60_000))
        advanceTimeBy(50_500)
        assertEquals(10, component.model.value.secondsLeft)
        assertEquals(50, component.model.value.seconds)

        live.set(LiveCallVoice.Nobody(pauseUntilMs = 55_500))
        runCurrent()
        assertEquals(5, component.model.value.secondsLeft)
        advanceTimeBy(5_001)
        assertEquals(0, component.model.value.secondsLeft)
    }

    @Test
    fun theFirstTurnComesAfterTheWarning() = test { component ->
        live.isWarned.value = false
        component.onTalkClicked()
        runCurrent()
        assertEquals(CallQuestion.TalkLive, component.question?.question)
        component.question?.onDismissed()
        assertNull(component.sheet)
        assertFalse(live.isWarned.value)

        component.onTalkClicked()
        runCurrent()
        assertNotNull(component.question).onConfirmClicked()
        runCurrent()
        assertTrue(live.isWarned.value)
        assertNull(component.sheet)
        assertEquals(listOf("talk"), live.asked)

        component.onTalkClicked()
        runCurrent()
        assertEquals(listOf("talk", "talk"), live.asked)
    }

    @Test
    fun theMicrophoneIsAskedForWhenTheUserWantsToSpeak() = test { component ->
        microphone.permission = MicrophonePermission.NotAsked
        component.onTalkClicked()
        runCurrent()
        assertEquals(CallQuestion.Microphone, component.question?.question)
        component.question?.onConfirmClicked()
        runCurrent()
        assertEquals(listOf("talk"), live.asked)
    }

    @Test
    fun aRefusedMicrophoneLeadsToTheSettings() = test { component ->
        microphone.permission = MicrophonePermission.Denied
        component.onTalkClicked()
        runCurrent()
        assertEquals(CallQuestion.MicrophoneOff, component.question?.question)
        component.question?.onConfirmClicked()
        assertEquals(1, microphone.settingsOpened)
        assertEquals(emptyList(), live.asked)
    }

    @Test
    fun somebodyCanBeMuted() = test { component ->
        component.onPersonClicked(ANNA)
        runCurrent()
        assertEquals(ANNA, component.person?.model?.value?.peer?.id)
        component.person?.onMuteClicked()
        assertEquals(setOf(ANNA), live.call.value?.muted)
        assertNull(component.sheet)

        component.onPersonClicked(ANNA)
        runCurrent()
        assertEquals(true, component.person?.model?.value?.isMuted)
        component.person?.onMuteClicked()
        assertEquals(emptySet(), live.call.value?.muted)
    }

    @Test
    fun aMessageToSomebodyOpensTheirChatAndTheCallGoesOn() = test { component ->
        component.onPersonClicked(ANNA)
        runCurrent()
        component.person?.onChatClicked()
        runCurrent()
        assertEquals(listOf<Output>(Output.OpenChat(ANNAS_CHAT)), outputs)
        assertFalse(component.model.value.isOpen)
        assertNotNull(live.call.value)
    }

    @Test
    fun theSheetSaysThatThereIsNoChat() = test { component ->
        privateChat = null
        component.onPersonClicked(ANNA)
        runCurrent()
        component.person?.onChatClicked()
        runCurrent()
        assertEquals(LivePersonComponent.Failure.Chat, component.person?.model?.value?.failure)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun aBlockIsAskedForAndAFailedOneIsTold() = test { component ->
        component.onPersonClicked(ANNA)
        runCurrent()
        component.person?.onBlockClicked()
        assertIs<Sheet.Block>(component.sheet)
        answerBlock(BlockPeerComponent.Output.NotSaved)
        assertEquals(LivePersonComponent.Failure.Block, component.person?.model?.value?.failure)

        runCurrent()
        component.person?.onBlockClicked()
        answerBlock(BlockPeerComponent.Output.Blocked)
        assertNull(component.sheet)
    }

    @Test
    fun theChatOfLiveOpensUnlessItCannotBeRead() {
        var fails = true
        test({ if (fails) throw NotStoredException(IllegalStateException()) else LIVE_CHAT }) { component ->
            component.onChatClicked()
            runCurrent()
            assertTrue(component.model.value.isOpen)

            fails = false
            component.onChatClicked()
            runCurrent()
            assertEquals(listOf<Output>(Output.OpenChat(LIVE_CHAT)), outputs)
            assertFalse(component.model.value.isOpen)
        }
    }

    @Test
    fun whenItEndsByItselfThePageSaysWhy() = test { component ->
        component.onPersonClicked(ANNA)
        component.onMinimizeClicked()
        live.over(LiveCallEnd.MeshOff)
        runCurrent()
        assertNull(component.sheet)
        assertTrue(component.model.value.isOpen)

        component.onAgainClicked()
        assertEquals(listOf<CallTarget>(CallTarget.Live), started)
        assertTrue(back.back())
        assertNull(component.sheet)
        assertTrue(back.back())
        assertNull(live.call.value)
    }

    private companion object {
        val LIVE_CHAT = ChatId(1)
        val ANNAS_CHAT = ChatId(2)
    }
}
