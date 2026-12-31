package com.yet1other.bit.feature.groups

import app.cash.turbine.test
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.groups.name.DefaultGroupNameComponentFactory
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Hint
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Notice
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Output
import com.yet1other.bit.feature.groups.name.store.GroupNameStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class GroupNameComponentTest {

    private val groups = FakeGroupRepository()
    private val outputs = mutableListOf<Output>()

    private val lifecycle = LifecycleRegistry()
    private val back = BackDispatcher()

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

    private fun step(name: String = "") =
        DefaultGroupNameComponentFactory(GroupNameStoreFactory(DefaultStoreFactory(), groups))(
            DefaultComponentContext(lifecycle, backHandler = back),
            setOf(SAM.id, ALEX.id),
            name,
            Avatar.Shape(1, 2),
        ) {
            outputs += it
        }

    @Test
    fun createWithoutANameSaysSoAndMakesNothing() {
        groups.candidates.value = listOf(GroupCandidate(ALEX, reachable = true), GroupCandidate(SAM, reachable = true))
        val step = step()
        step.onNameChanged("  ")
        step.onCreateClicked()
        assertEquals(Hint.Missing, step.model.value.hint)
        assertEquals(emptyList(), groups.calls)

        step.onNameChanged("C")
        assertEquals(Hint.Usual, step.model.value.hint)
    }

    @Test
    fun theNameTakesNoLetterBeyondItsLimitAndSaysSo() {
        val step = step()
        step.onNameChanged("я".repeat(24))
        assertEquals(Hint.Usual, step.model.value.hint)
        step.onNameChanged("я".repeat(25))
        assertEquals("я".repeat(24) to Hint.Longest, step.model.value.name to step.model.value.hint)
        assertEquals<Output>(Output.NameChanged("я".repeat(24)), outputs.last())
    }

    /** The avatar always goes along: there is no id to make one from. */
    @Test
    fun theGroupIsMadeOnceWithItsAvatar() {
        groups.candidates.value = listOf(GroupCandidate(ALEX, reachable = true), GroupCandidate(SAM, reachable = true))
        val step = step("Camp B")
        assertEquals(listOf<String?>("Sam", "Alex"), step.model.value.people.map { it.name.nickname })
        step.onAvatarChosen(Avatar.Emoji(5, 6))
        step.onCreateClicked()
        step.onCreateClicked()
        assertEquals(listOf("create Camp B ${Avatar.Emoji(5, 6)} [7C41, B71C]"), groups.calls)
        assertEquals(listOf<Output>(Output.Created(ChatId(9))), outputs)
        assertFalse(step.model.value.canCreate)
    }

    /** From the step before it could be made again. */
    @Test
    fun whileTheGroupIsBeingMadeBackDoesNothing() {
        val gate = beingMade()
        val step = step("Camp B")
        assertFalse(back.back(), "the owner of the steps goes back")
        step.onCreateClicked()
        step.onBackClicked()
        assertTrue(back.back())
        step.onAvatarClicked()
        assertEquals(emptyList(), outputs)

        gate.complete(Unit)
        assertEquals(listOf<Output>(Output.Created(ChatId(9))), outputs)
        assertEquals(1, groups.calls.size)
    }

    @Test
    fun closedMeanwhileItStillTellsWhatCameOfIt() {
        listOf(
                CreateGroupResult.Created(ChatId(9)) to Output.Created(ChatId(9)),
                CreateGroupResult.NotStored to Output.NotMade,
                CreateGroupResult.Invalid to Output.NotMade,
            )
            .forEach { (result, output) ->
                outputs.clear()
                val gate = beingMade()
                groups.created = result
                val step = step("Camp B")
                step.onCreateClicked()
                step.onCloseClicked()
                assertEquals(emptyList(), outputs)
                gate.complete(Unit)
                assertEquals(listOf(output), outputs)
            }
    }

    private fun beingMade(): CompletableDeferred<Unit> {
        groups.candidates.value = listOf(GroupCandidate(SAM, reachable = true))
        return CompletableDeferred<Unit>().also { groups.gate = it }
    }

    @Test
    fun somebodyWhoWasBlockedMeanwhileGetsNoInvitation() = runTest {
        groups.candidates.value = listOf(GroupCandidate(ALEX, reachable = true), GroupCandidate(SAM, reachable = true))
        val step = step("Camp B")
        groups.candidates.value = listOf(GroupCandidate(SAM, reachable = true))
        assertEquals(listOf<String?>("Sam"), step.model.value.people.map { it.name.nickname })

        groups.candidates.value = emptyList()
        step.notices.test {
            step.onCreateClicked()
            assertEquals(Notice.NotPossible, awaitItem())
        }
        assertEquals(emptyList(), groups.calls)
    }

    @Test
    fun aGroupThatWasNotMadeIsSaidAndCanBeTriedAgain() = runTest {
        groups.candidates.value = listOf(GroupCandidate(SAM, reachable = true))
        val step = step("Camp B")
        step.notices.test {
            groups.created = CreateGroupResult.NotStored
            step.onCreateClicked()
            assertEquals(Notice.NotSaved, awaitItem())
            groups.created = CreateGroupResult.Invalid
            step.onCreateClicked()
            assertEquals(Notice.NotPossible, awaitItem())
        }
        assertEquals(emptyList(), outputs)
        assertEquals("Camp B", step.model.value.name)
        assertTrue(step.model.value.canCreate)
    }

    private companion object {
        val SAM = peer(0x7C41, "Sam")
        val ALEX = peer(0xB71C, "Alex")
    }
}
