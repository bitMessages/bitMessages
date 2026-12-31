package com.yet1other.bit.feature.groups

import app.cash.turbine.test
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.people.DefaultGroupPeopleComponentFactory
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent.Notice
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent.Output
import com.yet1other.bit.feature.groups.people.store.GroupPeopleStoreFactory
import com.yet1other.bit.feature.groups.person.PersonReach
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
class GroupPeopleComponentTest {

    private val groups = FakeGroupRepository()
    private val outputs = mutableListOf<Output>()

    private val lifecycle = LifecycleRegistry()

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

    private fun step(
        group: ChatId? = null,
        chosen: Set<PeerId> = emptySet(),
        keeper: StateKeeperDispatcher = StateKeeperDispatcher(),
    ) =
        DefaultGroupPeopleComponentFactory(GroupPeopleStoreFactory(DefaultStoreFactory(), groups))(
            DefaultComponentContext(lifecycle, keeper),
            group,
            chosen,
        ) {
            outputs += it
        }

    private fun candidate(
        code: Long,
        name: String,
        verified: Boolean = true,
        near: Boolean = false,
        obstacle: GroupCandidate.Obstacle? = null,
        blocked: Boolean = false,
    ) = GroupCandidate(peer(code, name).copy(verified = verified, blocked = blocked), near, obstacle)

    private fun GroupPeopleComponent.verified() = model.value.verified.map { it.name.nickname }

    private fun GroupPeopleComponent.inArea() = model.value.inArea.map { it.name.nickname }

    private fun GroupPeopleComponent.chosen() = model.value.chosen.map { it.name.nickname }

    private fun people(count: Int) = (1..count).map { candidate(it.toLong(), "Sam$it") }

    private fun camp(members: Int) =
        Group(
            GroupSummary(
                "Camp B",
                members,
                invited = 0,
                reachable = 0,
                membership = GroupMembership.Member,
                avatar = Avatar.Letter(3),
            ),
            yours = true,
            members = emptyList(),
            defaultAvatar = Avatar.Letter(3),
        )

    @Test
    fun verifiedPeopleComeFirstThoseInReachOnTopThenTheOthersOfTheArea() {
        groups.candidates.value =
            listOf(
                candidate(1, "Zura", near = true),
                candidate(2, "Ana"),
                candidate(3, "Mariam", near = true),
                candidate(4, "Nino", verified = false, near = true),
                candidate(5, "Far", verified = false),
                candidate(6, "Blocked", near = true, blocked = true),
                candidate(7, "In", near = true, obstacle = GroupCandidate.Obstacle.AlreadyIn),
            )
        val step = step()
        assertEquals(listOf<String?>("Mariam", "Zura", "Ana"), step.verified())
        assertEquals(listOf<String?>("Nino"), step.inArea())
        assertEquals(PersonReach.Nearby, step.model.value.inArea.single().reach)
    }

    /** A link that breaks for a moment must not take the row from under the finger. */
    @Test
    fun somebodyWhoWasInTheAreaKeepsTheirRow() {
        groups.candidates.value = listOf(candidate(4, "Nino", verified = false, near = true))
        val step = step()
        groups.candidates.value = listOf(candidate(4, "Nino", verified = false))
        assertEquals(listOf<String?>("Nino"), step.inArea())
        assertEquals(PersonReach.Seen(null), step.model.value.inArea.single().reach)
    }

    @Test
    fun anOlderAppIsShownAndCannotBeChosen() {
        groups.candidates.value = listOf(candidate(1, "Ana", obstacle = GroupCandidate.Obstacle.NeedsUpdate))
        val step = step()
        step.onPersonClicked(PeerId(1L shl 48))
        assertEquals(emptyList(), step.chosen())
        assertTrue(step.model.value.verified.single().run { needsUpdate && !enabled })
        assertFalse(step.model.value.nobody)
    }

    @Test
    fun nextNeedsSomebodyAndEveryChangeIsTold() {
        groups.candidates.value = people(2)
        val step = step()
        step.onDoneClicked()
        assertEquals(emptyList(), outputs)

        step.onPersonClicked(PeerId(2L shl 48))
        step.onPersonClicked(PeerId(1L shl 48))
        assertEquals(listOf<String?>("Sam2", "Sam1"), step.chosen(), "in the order they were chosen")
        step.onPersonClicked(PeerId(2L shl 48))
        step.onQueryChanged("sam")
        step.onDoneClicked()

        val (one, two) = listOf(1L, 2L).map { PeerId(it shl 48) }
        assertEquals(
            listOf(
                Output.ChosenChanged(setOf(two)),
                Output.ChosenChanged(setOf(two, one)),
                Output.ChosenChanged(setOf(one)),
                Output.Next,
            ),
            outputs,
        )
        assertEquals("", step.model.value.query, "the way back finds everybody")
        assertEquals(emptyList(), groups.calls)
    }

    @Test
    fun aGroupTakesFortyNineAndThenTheRestIsLocked() {
        groups.candidates.value = people(50)
        val step = step()
        repeat(50) { step.onPersonClicked(PeerId((it + 1L) shl 48)) }
        val model = step.model.value
        assertEquals(49 to 49, model.chosen.size to model.max)
        assertTrue(model.full)
        assertEquals(1, model.verified.count { !it.enabled })
        assertTrue(model.verified.filter { it.chosen }.all { it.enabled }, "the chosen ones can be taken off")
    }

    @Test
    fun theSearchFindsByNicknameAndCodeAndKeepsWhoIsChosen() {
        groups.candidates.value = listOf(candidate(0xB71C, "Alex"), candidate(0x7C41, "Sam"))
        val step = step()
        step.onPersonClicked(PeerId(0xB71CL shl 48))
        step.onQueryChanged("sa")
        assertEquals(listOf<String?>("Sam"), step.verified())
        step.onQueryChanged("#b7")
        assertEquals(listOf<String?>("Alex"), step.verified())
        step.onQueryChanged("nobody")
        assertEquals(emptyList(), step.verified())
        assertFalse(step.model.value.nobody)
        assertEquals(listOf<String?>("Alex"), step.chosen())
    }

    @Test
    fun whoWasChosenOutlivesTheProcessUnlessTheyWereBlocked() {
        groups.candidates.value = people(3)
        val before = StateKeeperDispatcher()
        step(keeper = before).run {
            onPersonClicked(PeerId(1L shl 48))
            onPersonClicked(PeerId(2L shl 48))
        }
        groups.candidates.value = people(3).drop(1)
        assertEquals(listOf<String?>("Sam2"), step(keeper = StateKeeperDispatcher(before.save())).chosen())
        assertEquals(
            listOf<String?>("Sam3"),
            step(chosen = setOf(PeerId(3L shl 48))).chosen(),
            "the owner of the steps kept them",
        )
    }

    @Test
    fun peopleAreInvitedToAGroupUpToTheRoomThatIsLeft() = runTest {
        groups.group.value = camp(members = 48)
        groups.candidates.value = people(3)
        val sheet = step(ChatId(9))
        assertFalse(sheet.model.value.isNew)
        assertEquals(2, sheet.model.value.max)
        repeat(3) { sheet.onPersonClicked(PeerId((it + 1L) shl 48)) }
        outputs.clear()

        sheet.notices.test {
            groups.changed = GroupChangeResult.NotAllowed
            sheet.onDoneClicked()
            assertEquals(Notice.NotPossible, awaitItem())
            groups.changed = GroupChangeResult.NotStored
            sheet.onDoneClicked()
            assertEquals(Notice.NotSaved, awaitItem())
        }
        assertEquals(emptyList(), outputs)

        groups.changed = GroupChangeResult.Done
        sheet.onDoneClicked()
        sheet.onDoneClicked()
        assertEquals(List(3) { "add [0001, 0002]" }, groups.calls, "a second tap adds nothing")
        assertEquals(
            listOf<Output>(Output.Invited(listOf(PeerName("Sam1", "0001"), PeerName("Sam2", "0002")))),
            outputs,
        )
    }

    /** The core adds them all the same, so nobody may miss what came of it. */
    @Test
    fun closedWhilePeopleAreAddedItStillTellsWhatCameOfIt() {
        listOf(
                GroupChangeResult.Done to Output.Invited(listOf(peer(1, "Ana").name)),
                GroupChangeResult.NotStored to Output.NotInvited(Notice.NotSaved),
                GroupChangeResult.NotAllowed to Output.NotInvited(Notice.NotPossible),
            )
            .forEach { (result, output) ->
                outputs.clear()
                val gate = CompletableDeferred<Unit>().also { groups.gate = it }
                groups.candidates.value = listOf(candidate(1, "Ana"))
                groups.group.value = camp(members = 3)
                groups.changed = result
                val step = step(group = ChatId(5))
                step.onPersonClicked(PeerId(1L shl 48))
                outputs.clear()
                step.onDoneClicked()
                step.onCloseClicked()
                assertEquals(emptyList(), outputs)
                gate.complete(Unit)
                assertEquals(listOf(output), outputs)
            }
    }
}
