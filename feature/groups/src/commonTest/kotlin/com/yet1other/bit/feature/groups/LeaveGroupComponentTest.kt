package com.yet1other.bit.feature.groups

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupMember
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.groups.leave.DefaultLeaveGroupComponentFactory
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent.Model
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent.Output
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class LeaveGroupComponentTest {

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

    private fun question() =
        DefaultLeaveGroupComponentFactory(groups)(DefaultComponentContext(lifecycle), ChatId(5)) { outputs += it }

    private fun group(yours: Boolean = false, membership: GroupMembership = GroupMembership.Member) =
        Group(
            GroupSummary(
                "Camp B",
                members = 3,
                invited = 0,
                reachable = 1,
                membership = membership,
                avatar = Avatar.Letter(3),
            ),
            yours,
            emptyList(),
            defaultAvatar = Avatar.Letter(3),
        )

    @Test
    fun itKnowsWhoseGroupItIsAndWhetherYouAreOut() {
        groups.group.value = group(yours = true)
        val question = question()
        assertEquals(Model("Camp B", yours = true), question.model.value)
        val sam = peer(0x7C41, "Sam")
        groups.group.value =
            group()
                .copy(members = listOf(GroupMember(sam, you = false, creator = true, joined = true, reachable = false)))
        assertEquals(Model("Camp B", creator = sam.name), question.model.value)
        groups.group.value = group(membership = GroupMembership.Removed)
        assertEquals(Model("Camp B", removed = true), question.model.value)
        assertEquals(emptyList(), groups.calls)
    }

    @Test
    fun leavingIsToldOnce() {
        groups.group.value = group()
        val question = question()
        question.onLeaveClicked()
        question.onLeaveClicked()
        assertEquals(listOf("leave 5"), groups.calls)
        assertEquals(listOf<Output>(Output.Left), outputs)
    }

    @Test
    fun aPhoneThatCouldNotStoreItSaysSoAndKeepsTheQuestion() {
        groups.group.value = group()
        groups.fails = true
        val question = question()
        question.onLeaveClicked()
        assertTrue(question.model.value.notSaved)
        assertEquals(emptyList(), outputs)

        groups.fails = false
        question.onLeaveClicked()
        assertEquals(listOf<Output>(Output.Left), outputs)
    }

    @Test
    fun aGroupThatIsGoneClosesTheQuestion() {
        groups.group.value = group()
        question()
        assertEquals(emptyList(), outputs)
        groups.group.value = null
        assertEquals(listOf<Output>(Output.Cancelled), outputs)

        question()
        assertEquals(
            listOf<Output>(Output.Cancelled, Output.Cancelled),
            outputs,
            "nor does it stay when there was none",
        )
    }

    /** The group goes with your answer: the screen must hear that you left. */
    @Test
    fun aGroupThatGoesWhileYouLeaveIsLeftAndNotCancelled() {
        groups.group.value = group()
        val question = question()
        groups.onLeave = { groups.group.value = null }
        question.onLeaveClicked()
        assertEquals(listOf<Output>(Output.Left), outputs)
    }

    @Test
    fun cancelChangesNothing() {
        groups.group.value = group()
        question().onCancelClicked()
        assertEquals(emptyList(), groups.calls)
        assertEquals(listOf<Output>(Output.Cancelled), outputs)
    }
}
