package com.yet1other.bit.notifications.call

import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import com.yet1other.bit.notifications.call.GroupCallNotifier.Inputs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class GroupCallNotifierTest {
    private val inputs =
        MutableStateFlow(
            Inputs(calls = emptyMap(), chats = listOf(HIKE), ongoing = null, messagesOn = true, inFront = false),
        )
    private val wipe = MutableStateFlow<WipeState>(WipeState.Idle)
    private val told = mutableListOf<String>()

    private val presenter =
        object : GroupCallNotificationPresenter {
            override suspend fun show(chat: ChatId, group: String, host: String) {
                told += "$group: $host"
            }

            override fun clear(chat: ChatId) {
                told += "clear ${chat.value}"
            }

            override fun clearAll() {
                told += "clear all"
            }
        }

    private fun TestScope.start() {
        GroupCallNotifier(inputs, Peers, wipe, presenter, backgroundScope).start()
        runCurrent()
        assertEquals(listOf("clear all"), told)
        told.clear()
    }

    private fun TestScope.now(change: Inputs.() -> Inputs) {
        inputs.update(change)
        runCurrent()
    }

    @Test
    fun aCallIsOneNotificationUntilItIsOver() = runTest {
        start()
        now { copy(calls = mapOf(HIKE.id to call(startedMs = 1))) }
        assertEquals(listOf(SAID), told)
        now { copy(calls = mapOf(HIKE.id to call(startedMs = 1, people = 3))) }
        assertEquals(1, told.size)
        now { copy(calls = emptyMap()) }
        assertEquals(listOf(SAID, "clear 1"), told)
        now { copy(calls = mapOf(HIKE.id to call(startedMs = 2))) }
        assertEquals(SAID, told.last())
    }

    @Test
    fun aCallSeenInTheAppIsNoNewsAfterIt() = runTest {
        start()
        now { copy(calls = mapOf(HIKE.id to call(startedMs = 1)), inFront = true) }
        now { copy(inFront = false) }
        assertEquals(emptyList(), told)
    }

    @Test
    fun theAppInFrontAndJoiningTakeTheNotificationAway() = runTest {
        start()
        now { copy(calls = mapOf(HIKE.id to call(startedMs = 1))) }
        now { copy(inFront = true) }
        assertEquals("clear 1", told.last())
        now { copy(inFront = false, calls = mapOf(HIKE.id to call(startedMs = 2))) }
        now {
            copy(ongoing = OngoingCall(OngoingCall.With.Group(HIKE.id), sinceMs = null, muted = false, isHost = false))
        }
        assertEquals(listOf(SAID, "clear 1", SAID, "clear 1"), told)
    }

    @Test
    fun aMutedGroupAndNotificationsTurnedOffStayQuiet() = runTest {
        start()
        now { copy(chats = listOf(HIKE.copy(muted = true)), calls = mapOf(HIKE.id to call(startedMs = 1))) }
        now { copy(chats = listOf(HIKE), messagesOn = false, calls = mapOf(HIKE.id to call(startedMs = 2))) }
        assertEquals(emptyList(), told)
    }

    @Test
    fun aWipeTakesItAwayAndNothingComesAfterIt() = runTest {
        start()
        now { copy(calls = mapOf(HIKE.id to call(startedMs = 1))) }
        wipe.value = WipeState.Erasing(WipeStep.entries.first())
        runCurrent()
        assertEquals("clear all", told.last())
        told.clear()
        now { copy(calls = mapOf(HIKE.id to call(startedMs = 2))) }
        assertEquals(emptyList(), told)
    }

    private fun call(startedMs: Long, people: Int = 1) =
        GroupCallAround(host = ANNA, people = List(people) { ANNA }, startedMs = startedMs, isFull = false)

    private object Peers : PeerRepository {
        override fun peer(id: PeerId): Flow<Peer> =
            flowOf(
                Peer(
                    id = id,
                    nickname = "Anna",
                    avatar = Avatar.Letter(color = 1),
                    verified = false,
                    favorite = false,
                    blocked = false,
                    lastSeen = null,
                    known = true,
                ),
            )

        override fun peers(ids: Set<PeerId>): Flow<Map<PeerId, Peer>> = error("not here")
    }

    private companion object {
        val ANNA = PeerId(5)
        val SAID = "Hike: \u2068Anna\u2069 #${ANNA.code}"
        val HIKE =
            ChatSummary(
                id = ChatId(1),
                peerCode = "",
                nearby = true,
                lastMessage = null,
                lastActivity = Instant.fromEpochMilliseconds(0),
                group =
                    GroupSummary(
                        name = "Hike",
                        members = 3,
                        invited = 0,
                        reachable = 2,
                        membership = GroupMembership.Member,
                        avatar = Avatar.Letter(color = 1),
                    ),
            )
    }
}
