package com.yet1other.bit.notifications.call

import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CallNotifierTest {
    private val call = MutableStateFlow<Call?>(null)
    private val inFront = MutableStateFlow(false)
    private val told = mutableListOf<String>()

    private val presenter =
        object : CallNotificationPresenter {
            override suspend fun show(name: String) {
                told += name
            }

            override fun clear() {
                told += "clear"
            }
        }
    private val ringer =
        object : CallRinger {
            override fun start() {
                told += "ring"
            }

            override fun stop() {
                told += "quiet"
            }
        }

    private fun TestScope.notifier(): CallNotifier =
        CallNotifier(call, Peers, inFront, presenter, ringer, backgroundScope).also {
            it.start()
            runCurrent()
            told.clear()
        }

    private fun TestScope.shows(stage: CallStage?, id: Long = 1) {
        call.value = stage?.let { Call(id, PeerId(5), outgoing = false, it, muted = false, speaker = true) }
        runCurrent()
    }

    @Test
    fun aCallOutsideTheAppIsANotificationUntilItIsAnswered() = runTest {
        notifier()
        shows(CallStage.Incoming)
        assertEquals(listOf("\u2068Sam\u2069 #${PeerId(5).code}"), told)
        shows(CallStage.Connecting)
        assertEquals("clear", told.last())
        shows(CallStage.Over(CallOutcome.Lost, seconds = 0))
        assertEquals(2, told.size)
    }

    @Test
    fun inTheAppItOnlyRingsAndLeavingTheAppBringsTheNotification() = runTest {
        notifier()
        inFront.value = true
        shows(CallStage.Incoming)
        assertEquals(listOf("ring"), told)
        inFront.value = false
        runCurrent()
        assertEquals(listOf("ring", "quiet", "\u2068Sam\u2069 #${PeerId(5).code}"), told)
        shows(null)
        assertEquals("clear", told.last())
    }

    @Test
    fun anOwnCallIsQuiet() = runTest {
        notifier()
        shows(CallStage.Calling)
        shows(CallStage.Connecting)
        assertEquals(emptyList(), told)
    }

    @Test
    fun theEndOfTheGraphTakesAwayWhatItShowed() = runTest {
        val notifier = notifier()
        shows(CallStage.Incoming)
        notifier.end()
        assertEquals("clear", told.last())
        told.clear()
        shows(CallStage.Incoming, id = 2)
        assertEquals(emptyList(), told)
    }

    private object Peers : PeerRepository {
        override fun peer(id: PeerId): Flow<Peer> =
            flowOf(
                Peer(
                    id = id,
                    nickname = "Sam",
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
}
