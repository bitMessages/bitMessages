package com.yet1other.bit.messaging.live

import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.mesh.BroadcastResult
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.ReceivedBroadcast
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.messaging.LiveSender
import com.yet1other.bit.messaging.LiveStream
import com.yet1other.bit.messaging.LiveStreamEvent
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/**
 * [LiveStream] over the verified broadcasts of the mesh. Two flows feed it, the broadcasts and the Ready links. Both
 * only put into [queue], under [turn], which is never held across a wait: the mesh must not wait for the collectors of
 * [events], or every link stops (review 1.3, finding 1). One pump takes from the queue and emits, so the stream has one
 * order. Every broadcast first reads the Ready links as they are now: the links flow is conflated and may be collected
 * later than a packet of a new link.
 */
internal class LiveFeed : LiveStream {
    private class Run(val mesh: MeshRouter, val dispatcher: CoroutineDispatcher)

    /** No buffer and no replay: [MutableSharedFlow.emit] waits for the collectors. */
    private val mutableEvents = MutableSharedFlow<LiveStreamEvent>()
    override val events: SharedFlow<LiveStreamEvent> = mutableEvents.asSharedFlow()

    /** For tests: how many collect [events]. */
    internal val subscriptions: StateFlow<Int> get() = mutableEvents.subscriptionCount

    private val turn = Mutex()
    private val inArea = HashSet<PeerId>()
    private val queue = LiveQueue()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Texts dropped because the collectors were too far behind. */
    @Volatile
    var textsDropped = 0L
        private set

    @Volatile private var run: Run? = null

    /** Subscribed to [mesh] and [ready] when it returns, so nothing that comes after is missed. */
    fun start(scope: CoroutineScope, dispatcher: CoroutineDispatcher, mesh: MeshRouter, ready: StateFlow<Map<LinkId, LinkInfo>>) {
        run = Run(mesh, dispatcher)
        scope.launch(dispatcher, CoroutineStart.UNDISPATCHED) {
            mesh.broadcasts.collect { change { received(it, ready.value) } }
        }
        scope.launch(dispatcher, CoroutineStart.UNDISPATCHED) {
            ready.collect { change { leave(ready.value) } }
        }
        scope.launch(dispatcher) {
            for (signal in wake) {
                while (true) {
                    val events = turn.withLock { queue.next() } ?: break
                    events.forEach { mutableEvents.emit(it) }
                }
            }
        }
    }

    override suspend fun broadcast(messageId: ByteArray, text: String, replyTo: ByteArray?): Boolean {
        val message = LiveMessage(messageId, text, replyTo)
        val run = run ?: return false
        return withContext(run.dispatcher) { run.mesh.broadcast(message) is BroadcastResult.Sent }
    }

    private suspend inline fun change(block: () -> Unit) {
        turn.withLock {
            block()
            textsDropped = queue.dropped
        }
        wake.trySend(Unit)
    }

    private fun received(broadcast: ReceivedBroadcast, ready: Map<LinkId, LinkInfo>) {
        leave(ready)
        val announce = when (broadcast) {
            is ReceivedBroadcast.AnnounceReceived -> broadcast.announce
            is ReceivedBroadcast.LiveReceived -> broadcast.author
        }
        val sender = senderOf(broadcast.sender, announce)
        // A live message counts its sender too: the mesh verified it with the announce it keeps for that peer.
        if (ready.values.any { it.neighborHint == broadcast.sender } && inArea.add(broadcast.sender)) {
            queue.came(sender)
        }
        if (broadcast is ReceivedBroadcast.LiveReceived) {
            val message = broadcast.message
            queue.text(
                LiveStreamEvent.Message(sender, message.messageId, message.text, message.replyTo, broadcast.sentAtEpochMs),
            )
        }
    }

    /** Peers without a Ready link left the area. */
    private fun leave(ready: Map<LinkId, LinkInfo>) {
        val near = ready.values.mapTo(HashSet()) { it.neighborHint }
        val gone = inArea.filter { it !in near }
        inArea.removeAll(gone)
        gone.forEach(queue::left)
    }

    private fun senderOf(peer: PeerId, announce: Announce) = LiveSender(
        peer = peer,
        fingerprint = Fingerprint.of(announce.noiseStaticKey, announce.signingKey).copyOf(Fingerprint.SHOWN_SIZE),
        nickname = announce.nickname,
    )
}
