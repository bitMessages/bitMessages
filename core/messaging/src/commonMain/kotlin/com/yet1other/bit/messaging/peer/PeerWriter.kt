package com.yet1other.bit.messaging.peer

import com.yet1other.bit.common.Log
import com.yet1other.bit.common.state.ActorStateOwner
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.Timers
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.database.peer.AnnounceWrite
import com.yet1other.bit.database.peer.AnnouncedPeer
import com.yet1other.bit.database.peer.PeerDao
import com.yet1other.bit.mesh.ReceivedBroadcast
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

/**
 * The one writer of what announces say about peers (ADR-055 §7): [PeerWriterReducer] in an [ActorStateOwner], and one
 * worker for the writes. [scope] runs one coroutine at a time. It ends with [scope], and for good when the database is
 * sealed by a wipe.
 */
internal class PeerWriter(
    scope: CoroutineScope,
    private val peers: PeerDao,
    private val clock: MonotonicClock,
    private val wall: WallClock,
) {
    private val job = Job(scope.coroutineContext[Job])
    private val scope = CoroutineScope(scope.coroutineContext + job)

    /** Never full: one write per followed peer. */
    private val writes = Channel<PeerWriterEffect.Write>(PeerWriterReducer.MAX_PEERS)
    private val leaving = Timers<PeerId>(this.scope, clock) { peer -> this.scope.launch { submit(PeerWriterEvent.Left(peer)) } }

    /** Announces lost because this owner was too far behind. The next one of that peer makes up for it. */
    @Volatile
    var dropped = 0L
        private set

    /** Writes that failed (the peer's next announce tries again) and reads of the peer ids that did (read again after a pause). */
    @Volatile
    var failed = 0L
        private set

    private val owner = ActorStateOwner(
        scope = this.scope,
        initial = PeerWriterState(),
        reducer = PeerWriterReducer(),
        onDrop = { if (it is PeerWriterEvent.Announced) dropped++ },
        interpret = ::interpret,
    )

    /** For tests. */
    internal val snapshot: PeerWriterState get() = owner.state.value

    /** Subscribed when it returns, so nothing that comes after is missed. */
    fun start(broadcasts: Flow<ReceivedBroadcast>, neighbors: StateFlow<Set<PeerId>>) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { broadcasts.collect(::heard) }
        scope.launch { neighbors.collect { submit(PeerWriterEvent.Near(it)) } }
        scope.launch {
            // Whatever made a row, a handshake or the user, this sees it.
            peers.ids().map { ids -> ids.mapTo(HashSet<PeerId>()) { PeerId.of(it) } }.distinctUntilChanged()
                .retryWhen { e, attempt ->
                    if (e is CancellationException) return@retryWhen false
                    failed++
                    Log.w(TAG, "the peers cannot be read: ${e::class.simpleName}")
                    delay(readAgainMs(attempt))
                    true
                }
                .collect { submit(PeerWriterEvent.Rows(it)) }
        }
        scope.launch { for (write in writes) submit(PeerWriterEvent.Done(write, write(write))) }
            // The wipe sealed the database: nothing is kept for later either.
            .invokeOnCompletion { job.cancel() }
    }

    /** Never waits: the mesh would, and every link with it. */
    private fun heard(broadcast: ReceivedBroadcast) {
        val announce = when (broadcast) {
            is ReceivedBroadcast.AnnounceReceived -> broadcast.announce
            // Verified with the announce the mesh keeps for its sender.
            is ReceivedBroadcast.LiveReceived -> broadcast.author
        }
        owner.offer(PeerWriterEvent.Announced(broadcast.sender, Heard(announce, wall.nowEpochMs(), clock.nowMs())))
    }

    /** For all but announces: they do not come again, so they wait for room. */
    private suspend fun submit(event: PeerWriterEvent) {
        while (!owner.offer(event)) delay(RETRY_MS)
    }

    private fun interpret(effect: PeerWriterEffect) {
        when (effect) {
            is PeerWriterEffect.Write -> writes.trySend(effect)
            is PeerWriterEffect.StartLeaving -> leaving.start(effect.peer, clock.nowMs() + PeerWriterReducer.LEFT_AFTER_MS)
        }
    }

    private suspend fun write(write: PeerWriterEffect.Write): AnnounceWrite? {
        val announce = write.heard.announce
        val peer = AnnouncedPeer(
            fingerprint = Fingerprint.of(announce.noiseStaticKey, announce.signingKey),
            nickname = announce.nickname,
            avatarSeed = announce.avatarSeed,
            sequence = announce.announceSeq,
        )
        return try {
            if (write.seen) peers.setSeen(peer, write.heard.atMs) else peers.setAnnounced(peer)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed++
            Log.w(TAG, "a peer was not stored: ${e::class.simpleName}")
            null
        }
    }

    private companion object {
        const val TAG = "Peers"
        const val RETRY_MS = 50L
        const val MAX_READ_PAUSE_MS = 60_000L

        /** 1 s, 2 s, 4 s ... [MAX_READ_PAUSE_MS]. */
        fun readAgainMs(attempt: Long): Long = minOf(1_000L shl attempt.coerceAtMost(6).toInt(), MAX_READ_PAUSE_MS)
    }
}
