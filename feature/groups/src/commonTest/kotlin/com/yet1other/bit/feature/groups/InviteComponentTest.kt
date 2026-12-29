package com.yet1other.bit.feature.groups

import app.cash.turbine.test
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.CreateGroupResult
import com.yet1other.bit.domain.group.Group
import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.domain.group.GroupMembership
import com.yet1other.bit.domain.group.GroupSummary
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.feature.groups.invite.DefaultInviteComponentFactory
import com.yet1other.bit.feature.groups.invite.InviteComponent.Notice
import com.yet1other.bit.feature.groups.invite.InviteComponent.Output
import com.yet1other.bit.feature.groups.invite.store.InviteStoreFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class InviteComponentTest {

    private val groups = FakeGroupRepository()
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

    private fun page(group: ChatId? = null, keeper: StateKeeperDispatcher = StateKeeperDispatcher()) =
        DefaultInviteComponentFactory(InviteStoreFactory(DefaultStoreFactory(), groups))(DefaultComponentContext(lifecycle, keeper), group) { outputs += it }

    @Test
    fun theNameAndTheChoiceOutliveTheProcess() {
        groups.candidates.value = listOf(GroupCandidate(ALEX, reachable = true), GroupCandidate(SAM, reachable = true))
        val before = StateKeeperDispatcher()
        page(keeper = before).apply {
            onNameChanged("Camp B")
            onQueryChanged("sa")
            onPersonClicked(ALEX.id)
            onPersonClicked(SAM.id)
        }

        groups.candidates.value = listOf(GroupCandidate(SAM, reachable = true)) // Alex was blocked.
        val again = page(keeper = StateKeeperDispatcher(before.save()))
        assertEquals("Camp B" to "", again.model.value.name?.text to again.model.value.query)
        assertEquals(1, again.model.value.selected)
        again.onDoneClicked()
        assertEquals(listOf("create Camp B null [7C41]"), groups.calls)
    }

    @Test
    fun whoWasChosenToBeAddedOutlivesTheProcess() {
        groups.group.value = Group(GroupSummary("Camp B", members = 3, invited = 0, reachable = 0, membership = GroupMembership.Member, avatar = Avatar.Letter(3)), yours = true, members = emptyList(), defaultAvatar = Avatar.Letter(3))
        groups.candidates.value = people(3)
        val before = StateKeeperDispatcher()
        page(ChatId(9), before).onPersonClicked(PeerId(2L shl 48))
        page(ChatId(9), StateKeeperDispatcher(before.save())).onDoneClicked()
        assertEquals(listOf("add [0002]"), groups.calls)
    }

    private fun people(count: Int) = (1..count).map { GroupCandidate(peer(it.toLong(), "Sam$it"), reachable = false) }

    @Test
    fun aGroupNeedsANameButNobodyElse() {
        val page = page()
        assertFalse(page.model.value.canFinish)
        assertTrue(page.model.value.nobody)

        page.onNameChanged("   ")
        assertFalse(page.model.value.canFinish)
        page.onDoneClicked()
        assertEquals(emptyList(), groups.calls)

        page.onNameChanged("Camp B")
        page.onDoneClicked()
        assertEquals(listOf("create Camp B null []"), groups.calls)
        assertEquals(listOf<Output>(Output.Done(ChatId(9))), outputs)
    }

    @Test
    fun aSecondTapMakesNoSecondGroup() {
        val page = page()
        page.onNameChanged("Camp B")
        page.onDoneClicked()
        page.onDoneClicked()
        assertEquals(1, groups.calls.size)
    }

    @Test
    fun theNameStopsAtItsLimit() {
        val page = page()
        page.onNameChanged("я".repeat(40))
        assertEquals("я".repeat(24), page.model.value.name?.text)
        assertEquals(0, page.model.value.name?.left)
    }

    @Test
    fun whoCannotBeChosenStandsLastAndIsNotChosen() {
        groups.candidates.value = listOf(
            GroupCandidate(ALEX, reachable = true, obstacle = GroupCandidate.Obstacle.NeedsUpdate),
            GroupCandidate(SAM, reachable = false),
        )
        val page = page()
        assertEquals(listOf("Sam", "Alex"), page.model.value.people.map { it.name.nickname })

        page.onPersonClicked(ALEX.id)
        assertEquals(0, page.model.value.selected)
        page.onPersonClicked(SAM.id)
        assertEquals(1, page.model.value.selected)
        page.onPersonClicked(SAM.id)
        assertEquals(0, page.model.value.selected)
    }

    @Test
    fun somebodyWhoIsGoneIsNotInvited() {
        groups.candidates.value = listOf(GroupCandidate(ALEX, reachable = true), GroupCandidate(SAM, reachable = true))
        val page = page()
        page.onPersonClicked(ALEX.id)
        page.onPersonClicked(SAM.id)

        groups.candidates.value = listOf(GroupCandidate(SAM, reachable = true)) // Alex was blocked.
        page.onNameChanged("Camp B")
        page.onDoneClicked()
        assertEquals(listOf("create Camp B null [7C41]"), groups.calls)
    }

    @Test
    fun aFullGroupLocksTheRest() {
        groups.candidates.value = people(50)
        val page = page()
        repeat(50) { page.onPersonClicked(PeerId((it + 1L) shl 48)) }

        assertEquals(49, page.model.value.selected)
        assertEquals(49, page.model.value.max)
        assertEquals(1, page.model.value.people.count { !it.enabled })
        assertTrue(page.model.value.people.filter { it.selected }.all { it.enabled }, "the chosen ones can be taken off")
    }

    @Test
    fun theSearchFindsByNicknameAndCodeAndKeepsWhoIsChosen() {
        groups.candidates.value = listOf(GroupCandidate(ALEX, reachable = true), GroupCandidate(SAM, reachable = true))
        val page = page()
        page.onPersonClicked(ALEX.id)

        page.onQueryChanged("sa")
        assertEquals(listOf("Sam"), page.model.value.people.map { it.name.nickname })
        page.onQueryChanged("#b7")
        assertEquals(listOf("Alex"), page.model.value.people.map { it.name.nickname })
        page.onQueryChanged("nobody")
        assertEquals(emptyList(), page.model.value.people)
        assertFalse(page.model.value.nobody)
        assertEquals(1, page.model.value.selected)
    }

    @Test
    fun aGroupThatWasNotMadeIsSaidAndCanBeTriedAgain() = runTest {
        val page = page()
        page.onNameChanged("Camp B")
        page.notices.test {
            groups.created = CreateGroupResult.NotStored
            page.onDoneClicked()
            assertEquals(Notice.NotSaved, awaitItem())
            groups.created = CreateGroupResult.Invalid
            page.onDoneClicked()
            assertEquals(Notice.NotPossible, awaitItem())
        }
        assertEquals(emptyList(), outputs)
        assertTrue(page.model.value.canFinish)
    }

    @Test
    fun membersAreAddedUpToTheRoomThatIsLeft() = runTest {
        groups.group.value = Group(GroupSummary("Camp B", members = 48, invited = 0, reachable = 0, membership = GroupMembership.Member, avatar = Avatar.Letter(3)), yours = true, members = emptyList(), defaultAvatar = Avatar.Letter(3))
        groups.candidates.value = people(3)
        val page = page(ChatId(9))
        assertNull(page.model.value.name)
        assertEquals(2, page.model.value.max)
        assertFalse(page.model.value.canFinish)

        repeat(3) { page.onPersonClicked(PeerId((it + 1L) shl 48)) }
        page.notices.test {
            groups.changed = GroupChangeResult.NotAllowed
            page.onDoneClicked()
            assertEquals(Notice.NotPossible, awaitItem())
        }
        groups.changed = GroupChangeResult.Done
        page.onDoneClicked()
        assertEquals("add [0001, 0002]", groups.calls.last())
        assertEquals(listOf<Output>(Output.Done(ChatId(9))), outputs)
    }

    private companion object {
        val SAM = peer(0x7C41, "Sam")
        val ALEX = peer(0xB71C, "Alex")
    }
}
