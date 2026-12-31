package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.crypto.group.GroupOuter
import com.yet1other.bit.database.failure.databaseCall
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.mesh.BroadcastResult
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.protocol.SessionLayer
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.transport.PeerId
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the groups did, without a name (architecture §9.3). */
data class GroupCounters(
    /** Packets and payloads that came while the engine was too far behind; they come again. */
    val dropped: Long = 0,
    /** Contents of others that were new. */
    val received: Long = 0,
    /** With the tag of a group of ours, from somebody who is not in it, or not any more. */
    val fromStrangers: Long = 0,
    val badSignatures: Long = 0,
    val unreadable: Long = 0,
    /** Too many steps ahead of what is here. */
    val tooFar: Long = 0,
    val farJumps: Long = 0,
    val repeats: Long = 0,
    val haves: Long = 0,
    /** Packets given to a neighbor that lacked them. */
    val given: Long = 0,
    /** Lists and keys that were not from the creator, not signed, not sound, or one too many. */
    val listsRefused: Long = 0,
    /** Payloads of somebody who is not a member. */
    val payloadsRefused: Long = 0,
    /** Payloads that came though this build does not announce groups. */
    val unasked: Long = 0,
    /** Work that the database or the key store did not take. */
    val failures: Long = 0,
    /** Groups that are here now and left out, as their rows make no sense. */
    val broken: Int = 0,
)

/** What one run of the mesh gives the groups. [reachable]: over any number of hops. */
internal class GroupRun(
    val session: SessionLayer,
    val mesh: MeshRouter,
    val reachable: StateFlow<Set<PeerId>>,
    val scope: CoroutineScope,
)

/** What the parts of the engine share. Everything of [epochs] and of the parts is read and changed in a [turn] only. */
internal class GroupContext(
    /** Of the process: a turn runs in it to its end, also when the mesh stops. */
    private val scope: CoroutineScope,
    val epochs: GroupEpochs,
    val rows: GroupDao,
    val clock: MonotonicClock,
    val wall: WallClock,
    val random: RandomBytes,
    val isBlocked: (PeerId) -> Boolean,
    /** Takes the event in the end, also when the mailbox is full. */
    private val plan: suspend (PlanEvent) -> Unit,
) {
    @Volatile var run: GroupRun? = null

    /** Peers with a session whose app knows groups; those of them with a link of their own. */
    @Volatile var able: Set<PeerId> = emptySet()
    @Volatile var near: Set<PeerId> = emptySet()

    private val lock = Mutex()
    private val mutableCounters = MutableStateFlow(GroupCounters())
    val counters: StateFlow<GroupCounters> = mutableCounters.asStateFlow()

    /**
     * Whose packets prove that they joined, before their word of it is here: somebody who was only invited says
     * nothing.
     */
    private val speaking = HashSet<Pair<Long, PeerId>>()

    /**
     * One change of keys and tables at a time, and each to its end: a stop in the middle would leave them apart.
     * Whoever is cancelled does not wait for it, so the stop of the mesh never does. Throws when the database or the
     * key store refuses. It may take the lock of the Outbox for a transaction; who holds that never waits for a turn: a
     * private message must not. No turn hashes more than [GroupTexts.MAX_STEPS] steps of the chains of others.
     */
    suspend fun <T> turn(work: suspend () -> T): T =
        scope
            .async {
                lock.withLock {
                    epochs.writesAhead = run != null
                    epochs.load()
                    try {
                        work()
                    } finally {
                        if (counters.value.broken != epochs.broken) count { it.copy(broken = epochs.broken) }
                        if (epochs.isBehind) soon(GroupJob.CatchUp, 0)
                        if (run == null) putDown()
                    }
                }
            }
            .await()

    /**
     * After the last turn of a run, as after each one while the mesh is off: the keys are only in the key store. False:
     * the database is sealed for a wipe.
     */
    suspend fun rest(): Boolean = scope.async { lock.withLock { putDown() } }.await()

    private suspend fun putDown(): Boolean =
        try {
            databaseCall("store the keys of groups", onFailure = { count { it.copy(failures = it.failures + 1) } }) {
                rows.isGroup(0)
                if (epochs.isLoaded) epochs.flush()
            }
            true
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            false
        } finally {
            // Not when the next run began meanwhile.
            if (run == null) epochs.release()
        }

    /** A [turn] nobody waits for. False: it was refused, and logged. */
    suspend fun tryTurn(operation: String, work: suspend () -> Unit): Boolean =
        databaseCall(operation, onFailure = { count { it.copy(failures = it.failures + 1) } }) { turn(work) }.isSuccess

    /**
     * What follows a change that is stored: it cannot make it fail any more. What the key store refuses now is left to
     * the next sweep.
     */
    suspend fun afterwards(work: suspend () -> Unit) {
        val done =
            databaseCall(
                    "tidy up the keys of groups",
                    onFailure = { count { it.copy(failures = it.failures + 1) } },
                    work,
                )
                .isSuccess
        if (!done) soon(GroupJob.Sweep, SWEEP_AGAIN_MS)
    }

    fun count(change: (GroupCounters) -> GroupCounters) = mutableCounters.update(change)

    /** [after] now at the latest. */
    suspend fun soon(job: GroupJob, after: Long) = plan(PlanEvent.Soon(job, clock.nowMs() + after))

    /** [after] now, whatever was planned. */
    suspend fun at(job: GroupJob, after: Long) = plan(PlanEvent.At(job, clock.nowMs() + after))

    suspend fun nothingFor(chatId: Long) = plan(PlanEvent.Gone(chatId))

    fun between(from: Long, to: Long): Long {
        val drawn = random.next(4).fold(0L) { all, byte -> (all shl 8) or (byte.toLong() and 0xFF) }
        return from + drawn % (to - from + 1)
    }

    fun speaks(chatId: Long, peer: PeerId) {
        speaking += chatId to peer
    }

    /** [peer] is in the group and joined it. */
    fun isIn(group: GroupNow, peer: PeerId): Boolean =
        group.member(peer)?.let { it.joined_epoch != null || (group.chatId to peer) in speaking } == true

    fun forget(chatId: Long) {
        speaking.removeAll { it.first == chatId }
    }

    /** Sends a ciphertext that is stored, or of the state chain. Nothing here encrypts. */
    fun say(
        tagKey: ByteArray,
        headKey: ByteArray,
        chain: GroupChain,
        counter: Long,
        ciphertext: ByteArray,
        lacks: List<Int> = emptyList(),
    ): BroadcastResult =
        run?.mesh?.broadcastGroup { stamp ->
            val head = GroupHead(chain, counter, lacks).encode()
            GroupMessage(
                GroupOuter.tag(tagKey, stamp.timestampMs),
                GroupOuter.mask(
                    headKey,
                    stamp.sender.toBytes(),
                    stamp.timestampMs,
                    stamp.packetId.value.toBytes(),
                    head,
                ),
                ciphertext,
            )
        } ?: BroadcastResult.NoNeighbors

    /** Begins a session with [peer], for what is to be said in it. */
    suspend fun meet(peer: PeerId) {
        // Of an id that nobody has: when there is a session after all, it says nothing.
        run?.let {
            send(
                it,
                peer,
                InnerPayload.encode(InnerPayload.DeliveryAck(listOf(MessageId.of(random.next(MessageId.SIZE))))),
            )
        }
    }

    /** In the run: the session layer of a run that ended answers nobody, and a turn must not wait for it. */
    private suspend fun send(run: GroupRun, peer: PeerId, payload: ByteArray): SessionSendResult =
        try {
            run.scope.async { run.session.send(peer, payload) }.await()
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            SessionSendResult.NoSession
        }

    suspend fun tell(peer: PeerId, payload: InnerPayload): SessionSendResult {
        val run = run ?: return SessionSendResult.NoSession
        val session = run.session
        // An older app would drop it, and ask for nothing.
        if (payload is GroupPayload && peer in session.established.value && peer !in able)
            return SessionSendResult.NoRoute
        val bytes = InnerPayload.encode(payload)
        return send(run, peer, bytes).also { GroupPayload.forget(bytes) }
    }

    private companion object {
        const val SWEEP_AGAIN_MS = 30_000L
    }
}
