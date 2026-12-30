package com.yet1other.bit.messaging.peer

import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.database.peer.AnnounceWrite
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals

/** What no crowd of simulated phones reaches: more peers than are followed. */
class PeerWriterReducerTest {
    private val reducer = PeerWriterReducer()
    private var state = PeerWriterState()

    private fun peer(n: Int) = PeerId.of((n + 1L).toBytes())

    /** Hears [n] once; returns the writes this asks for. */
    private fun hear(n: Int): List<PeerWriterEffect.Write> {
        val announce = Announce("P$n", ByteArray(32), ByteArray(32), 1, null)
        return send(PeerWriterEvent.Announced(peer(n), Heard(announce, atMs = n.toLong(), tick = n.toLong())))
    }

    private fun send(event: PeerWriterEvent): List<PeerWriterEffect.Write> {
        val next = reducer.reduce(state, event)
        state = next.state
        return next.effects.filterIsInstance<PeerWriterEffect.Write>()
    }

    @Test
    fun atTheLimitTheLeastRecentlyHeardGoesButNeverOneWithAWriteOnItsWay() {
        val limit = PeerWriterReducer.MAX_PEERS
        send(PeerWriterEvent.Rows((0..limit + 1).mapTo(HashSet()) { peer(it) }))
        val first = hear(0) // its write does not end
        for (n in 1 until limit) for (write in hear(n)) send(PeerWriterEvent.Done(write, AnnounceWrite.Written))
        assertEquals(limit, state.peers.size)

        assertEquals(peer(limit), hear(limit).single().peer, "the new one is followed and written")

        assertEquals(limit, state.peers.size)
        assertEquals(listOf(true, false, true), listOf(0, 1, 2).map { peer(it) in state.peers })
        send(PeerWriterEvent.Done(first.single(), AnnounceWrite.Written))
        hear(limit + 1)
        assertEquals(
            listOf(false, true),
            listOf(0, 2).map { peer(it) in state.peers },
            "its write is done: it is the oldest",
        )
    }

    @Test
    fun aPeerWhoseRowWasDeletedIsWrittenAgainWhenItComesBack() {
        send(PeerWriterEvent.Rows(setOf(peer(0))))
        send(PeerWriterEvent.Done(hear(0).single(), AnnounceWrite.Written))
        assertEquals(emptyList(), hear(0), "nothing new")

        send(PeerWriterEvent.Rows(emptySet()))
        send(PeerWriterEvent.Rows(setOf(peer(0))))

        assertEquals(1, hear(0).size)
    }

    /** One write per peer fits the channel of the writes only while no more are followed. */
    @Test
    fun withAWriteOnItsWayForEveryoneANewPeerIsNotTaken() {
        val limit = PeerWriterReducer.MAX_PEERS
        send(PeerWriterEvent.Rows((0..limit).mapTo(HashSet()) { peer(it) }))
        assertEquals(limit, (0 until limit).sumOf { hear(it).size })

        assertEquals(emptyList(), hear(limit))
        assertEquals(limit, state.peers.size)
    }
}
