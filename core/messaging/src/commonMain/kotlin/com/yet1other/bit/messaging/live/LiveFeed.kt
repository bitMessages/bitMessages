package com.yet1other.bit.messaging.live

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.mesh.BroadcastResult
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.mesh.ReceivedBroadcast
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.messaging.LiveStream
import com.yet1other.bit.messaging.model.LiveAround
import com.yet1other.bit.messaging.model.LiveSender
import com.yet1other.bit.messaging.model.LiveStreamEvent
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.link.LinkManagerState
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [LiveStream] over the verified broadcasts of the mesh. Two flows feed it, the broadcasts and the Ready links. Both
 * only put into [queue], under [turn], which is never held across a wait: the mesh must not wait for the collectors of
 * [events], or every link stops (review 1.3, finding 1). One pump takes from the queue and emits, so the stream has one
 * order. Every broadcast first reads the Ready links as they are now: the links flow is conflated and may be collected
 * later than a packet of a new link.
 *
 * A peer left the area only once it had no Ready link for [LEFT_AFTER_MS]: a duplicate link that closes, or a short
 * loss, is not shown.
 */
internal class LiveFeed(private val clock: MonotonicClock) : LiveStream {
    private class Run(
        val scope: CoroutineScope,
        val mesh: MeshRouter,
        val dispatcher: CoroutineDispatcher,
        val links: StateFlow<LinkManagerState>,
        val reachability: StateFlow<Map<PeerId, Reachability>>,
    )

    /** No buffer and no replay: [MutableSharedFlow.emit] waits for the collectors. */
    private val mutableEvents = MutableSharedFlow<LiveStreamEvent>()
    override val events: SharedFlow<LiveStreamEvent> = mutableEvents.asSharedFlow()

    /** For tests: how many collect [events]. */
    internal val subscriptions: StateFlow<Int>
        get() = mutableEvents.subscriptionCount

    private val turn = Mutex()
    private val inArea = MutableStateFlow(emptySet<PeerId>())

    private val mutableAround = MutableStateFlow(LiveAround())
    override val around: StateFlow<LiveAround> = mutableAround.asStateFlow()

    /** Peers of [inArea] from before Bluetooth went off, without a link since. Under [turn], as the two below. */
    private var notBack = emptySet<PeerId>()

    /** No link at all since Bluetooth went off: nobody passes anything on to us. */
    private var isCutOff = false
    private var adapterChanges = 0

    /**
     * The last clock drop of a moment with somebody to reach, or without Bluetooth: it does not count. Under [turn].
     */
    private var settledDrop: Long? = null

    /** When the clock drops that still count began. Under [turn]. */
    private var turnedAwaySince: Long? = null

    /** Looks again when [LiveAround.clockDiffers] can change with no event. Under [turn]. */
    private var clockTimer: Job? = null

    /** Peers of [inArea] without a Ready link, each with the timer that ends its grace. */
    private val leaving = HashMap<PeerId, Job>()
    private val queue = LiveQueue()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Texts dropped because the collectors were too far behind. */
    @Volatile
    var textsDropped = 0L
        private set

    @Volatile private var run: Run? = null
    private var pump: Job? = null

    /**
     * Subscribed to [mesh] and [ready] when it returns, so nothing that comes after is missed. [scope] is the run's;
     * the pump runs in [process], so what still waits at a [stop] reaches the collectors after it.
     */
    fun start(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        mesh: MeshRouter,
        ready: StateFlow<Map<LinkId, LinkInfo>>,
        links: StateFlow<LinkManagerState>,
        reachability: StateFlow<Map<PeerId, Reachability>>,
        process: CoroutineScope = scope,
    ) {
        run = Run(scope, mesh, dispatcher, links, reachability)
        scope.launch(dispatcher, CoroutineStart.UNDISPATCHED) {
            mesh.broadcasts.collect { change { received(it, ready, scope) } }
        }
        scope.launch(dispatcher, CoroutineStart.UNDISPATCHED) {
            ready.collect { change { links(ready, scope) } }
        }
        scope.launch(dispatcher) {
            links
                .map { it.adapterChanges to it.neighbors() }
                .distinctUntilChanged()
                .collect { turn.withLock { look() } }
        }
        scope.launch(dispatcher) {
            reachability.collect { turn.withLock { look() } }
        }
        scope.launch(dispatcher) {
            mesh.lastClockDropMs.collect { turn.withLock { look() } }
        }
        if (pump?.isActive != true)
            pump =
                process.launch(dispatcher) {
                    for (signal in wake) {
                        while (true) {
                            val events = turn.withLock { queue.next() } ?: break
                            events.forEach { mutableEvents.emit(it) }
                        }
                    }
                }
    }

    /**
     * The run is over, its scope cancelled and joined: everyone leaves the area now, with no grace. Never waits for the
     * collectors.
     */
    suspend fun stop() {
        run = null
        change {
            leaving.clear() // their timers ended with the scope
            inArea.value.forEach { queue.left(it, stopped = true) }
            inArea.value = emptySet()
        }
    }

    /**
     * What [around] says now. All of it is read here, in one turn: Bluetooth on beside the peers of before would name
     * people who may be gone.
     */
    private fun look() {
        val run = run
        clockTimer?.cancel()
        if (run == null) {
            settledDrop = null
            turnedAwaySince = null
            mutableAround.value = LiveAround()
            return
        }
        val links = run.links.value
        if (links.bluetoothOn != true || links.adapterChanges != adapterChanges) {
            adapterChanges = links.adapterChanges
            notBack = inArea.value
            isCutOff = true
        }
        val near = links.neighbors()
        if (near.isNotEmpty()) isCutOff = false
        notBack = notBack - near
        val here = inArea.value - notBack
        val overOthers =
            if (isCutOff) 0
            else run.reachability.value.count { (peer, how) -> how is Reachability.ViaHops && peer !in here }
        val alone = links.bluetoothOn == true && here.isEmpty() && overOthers == 0
        mutableAround.value = LiveAround(here.size, overOthers, links.bluetoothOn, clockDiffers(run, alone))
    }

    private fun clockDiffers(run: Run, alone: Boolean): Boolean {
        val drop = run.mesh.lastClockDropMs.value
        if (!alone) settledDrop = drop
        val now = clock.nowMs()
        if (drop == null || drop == settledDrop || now - drop >= CLOCK_HINT_MS) {
            turnedAwaySince = null
            return false
        }
        val since = turnedAwaySince ?: drop.also { turnedAwaySince = it }
        val differs = now - since >= CLOCK_SETTLE_MS
        val next = if (differs) drop + CLOCK_HINT_MS else since + CLOCK_SETTLE_MS
        clockTimer =
            run.scope.launch(run.dispatcher) {
                delay(next - now)
                turn.withLock { look() }
            }
        return differs
    }

    private fun LinkManagerState.neighbors(): Set<PeerId> = readyLinks.values.mapTo(HashSet()) { it.neighborHint }

    override suspend fun broadcast(messageId: ByteArray, text: String, replyTo: ByteArray?): Boolean {
        val message = LiveMessage(messageId, text, replyTo)
        val run = run ?: return false
        return withContext(run.dispatcher) { run.mesh.broadcast(message) is BroadcastResult.Sent }
    }

    private suspend inline fun <T> change(block: () -> T): T {
        val result = turn.withLock {
            block().also {
                textsDropped = queue.dropped
                look()
            }
        }
        wake.trySend(Unit)
        return result
    }

    private fun received(broadcast: ReceivedBroadcast, ready: StateFlow<Map<LinkId, LinkInfo>>, scope: CoroutineScope) {
        links(ready, scope)
        val announce =
            when (broadcast) {
                is ReceivedBroadcast.AnnounceReceived -> broadcast.announce
                is ReceivedBroadcast.LiveReceived -> broadcast.author
            }
        val sender = senderOf(broadcast.sender, announce)
        // A live message counts its sender too: the mesh verified it with the announce it keeps for that peer.
        if (broadcast.sender in near(ready) && broadcast.sender !in inArea.value) {
            inArea.value += broadcast.sender
            queue.came(sender)
        }
        if (broadcast is ReceivedBroadcast.LiveReceived) {
            val message = broadcast.message
            queue.text(
                LiveStreamEvent.Message(
                    sender,
                    message.messageId,
                    message.text,
                    message.replyTo,
                    broadcast.sentAtEpochMs,
                ),
            )
        }
    }

    private fun near(ready: StateFlow<Map<LinkId, LinkInfo>>): Set<PeerId> =
        ready.value.values.mapTo(HashSet()) { it.neighborHint }

    /** Starts the grace of peers that lost their last Ready link and ends it for those that have one again. */
    private fun links(ready: StateFlow<Map<LinkId, LinkInfo>>, scope: CoroutineScope) {
        val near = near(ready)
        for (peer in inArea.value) {
            if (peer in near) {
                leaving.remove(peer)?.cancel()
            } else if (peer !in leaving) {
                leaving[peer] =
                    scope.launch(run!!.dispatcher) {
                        val timer = coroutineContext.job
                        // Again if a link is back now: [links] then cancels this, unless the conflated flow misses that
                        // link.
                        do delay(LEFT_AFTER_MS) while (!change { left(peer, timer, ready) })
                    }
            }
        }
    }

    /** True when [timer] has nothing more to do. */
    private fun left(peer: PeerId, timer: Job, ready: StateFlow<Map<LinkId, LinkInfo>>): Boolean {
        if (leaving[peer] !== timer) return true // cancelled while it waited for its turn
        if (peer in near(ready)) return false
        leaving.remove(peer)
        inArea.value -= peer
        queue.left(peer)
        return true
    }

    private fun senderOf(peer: PeerId, announce: Announce) =
        LiveSender(
            peer = peer,
            fingerprint = Fingerprint.of(announce.noiseStaticKey, announce.signingKey).copyOf(Fingerprint.SHOWN_SIZE),
            nickname = announce.nickname,
            avatarSeed = announce.avatarSeed,
        )

    companion object {
        /** How long a peer without a Ready link still counts as in the area. */
        const val LEFT_AFTER_MS = 10_000L

        /** How long one dropped frame keeps [LiveAround.clockDiffers] up. */
        const val CLOCK_HINT_MS = 2 * 60_000L

        /** How long nobody is reached after a drop before the hint shows: announces of others may be on the way. */
        const val CLOCK_SETTLE_MS = 5_000L
    }
}
