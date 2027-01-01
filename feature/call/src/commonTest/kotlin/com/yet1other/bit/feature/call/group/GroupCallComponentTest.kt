package com.yet1other.bit.feature.call.group

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.call.group.GroupCallOutcome
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.ANNA
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.SAM
import com.yet1other.bit.feature.call.FakeGroupCallRepository
import com.yet1other.bit.feature.call.FakeGroups
import com.yet1other.bit.feature.call.FakeGroups.YOU
import com.yet1other.bit.feature.call.FakePeers
import com.yet1other.bit.feature.call.group.GroupCallComponent.Output
import com.yet1other.bit.feature.call.group.GroupCallComponent.Sheet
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
class GroupCallComponentTest {

    private val dispatcher = StandardTestDispatcher()
    private val calls = FakeGroupCallRepository()
    private val back = BackDispatcher()
    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()
    private val started = mutableListOf<CallTarget>()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun test(host: PeerId?, people: List<PeerId>, body: suspend TestScope.(GroupCallComponent) -> Unit) =
        runTest(dispatcher) {
            lifecycle.resume()
            calls.set(HIKE, host, GroupCallStage.Talking(sinceMs = 0), people)
            val component =
                DefaultGroupCallComponent(
                    DefaultComponentContext(lifecycle, backHandler = back),
                    calls,
                    FakeGroups,
                    FakePeers,
                    { currentTime },
                    { _, target, _ ->
                        started += target
                        object : StartCallComponent {
                            override val questionSlot
                                get() = error("not here")
                        }
                    },
                    id = 1,
                    outputs::add,
                )
            runCurrent()
            body(component)
            lifecycle.destroy()
        }

    private val GroupCallComponent.question
        get() = (sheetSlot.value.child?.instance as? Sheet.Question)?.component

    @Test
    fun everybodyIsThereAndThisPhoneLast() =
        test(ANNA, listOf(ANNA, YOU, STRANGER, SAM)) { component ->
            val people = component.model.value.people
            assertEquals(listOf(ANNA, STRANGER, SAM, YOU), people.map { it.peer.id })
            assertEquals(listOf(0, 2, 3, 1), people.map { it.place })
            assertEquals(listOf(YOU), people.filter { it.isYou }.map { it.peer.id })
            assertEquals(ANNA, component.model.value.people.single { it.isHost }.peer.id)
            assertEquals(FakePeers.of(ANNA).name, component.model.value.host)
            assertEquals("Hike", component.model.value.name)
        }

    @Test
    fun theClockStopsWithTheCall() =
        test(ANNA, listOf(ANNA, YOU)) { component ->
            advanceTimeBy(61_500)
            assertEquals(61, component.model.value.seconds)
            component.onMinimizeClicked()

            calls.over(GroupCallOutcome.HostLeft)
            runCurrent()
            advanceTimeBy(5_000)
            assertEquals(61, component.model.value.seconds)
            assertTrue(component.model.value.isOpen)

            assertTrue(back.back())
            assertNull(calls.call.value)
        }

    @Test
    fun aHostEndsItForEveryoneOnlyAfterAYes() =
        test(host = null, listOf(YOU, SAM, ANNA)) { component ->
            component.onLeaveClicked()
            assertEquals(CallQuestion.EndForEveryone, component.question?.question)
            component.question?.onOtherClicked()
            assertNull(component.question)
            assertEquals(emptyList(), calls.asked)

            component.onLeaveClicked()
            assertNotNull(component.question).onConfirmClicked()
            assertEquals(listOf("leave"), calls.asked)
        }

    @Test
    fun whoeverIsAloneOrDoesNotHostJustLeaves() {
        test(host = null, listOf(YOU)) { component ->
            component.onLeaveClicked()
            assertEquals(listOf("leave"), calls.asked)
        }
    }

    @Test
    fun theHostIsAskedWhetherItGoesOn() =
        test(host = null, listOf(YOU, SAM)) { component ->
            calls.set(HIKE, host = null, GroupCallStage.Talking(sinceMs = 0, asksToGoOn = true))
            runCurrent()
            assertEquals(CallQuestion.StillHosting, component.question?.question)
            component.question?.onDismissed()
            assertEquals(listOf("go on"), calls.asked)
        }

    @Test
    fun afterTheCallTheGroupCanStartAnother() =
        test(ANNA, listOf(ANNA, YOU)) { component ->
            calls.over(GroupCallOutcome.HostGone)
            runCurrent()
            component.onAgainClicked()
            assertEquals(listOf<CallTarget>(CallTarget.Group(HIKE)), started)
            assertIs<Sheet.Start>(component.sheetSlot.value.child?.instance)
        }

    @Test
    fun theChatComesInFrontOfTheCall() =
        test(ANNA, listOf(ANNA, YOU)) { component ->
            component.onChatClicked()
            assertEquals(listOf<Output>(Output.OpenChat(HIKE)), outputs)
            assertFalse(component.model.value.isOpen)
            assertNotNull(calls.call.value)
        }

    private companion object {
        val HIKE = ChatId(9)

        /** In the call, and not yet in the list of the group here. */
        val STRANGER = PeerId(0x4444444444444444L)
    }
}
