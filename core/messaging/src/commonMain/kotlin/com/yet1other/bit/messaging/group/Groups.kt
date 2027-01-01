package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.state.ActorStateOwner
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.Timers
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.mesh.BroadcastResult
import com.yet1other.bit.mesh.ReceivedGroupPacket
import com.yet1other.bit.messaging.GroupMessaging
import com.yet1other.bit.messaging.group.model.GroupCallWord
import com.yet1other.bit.messaging.group.model.GroupCounters
import com.yet1other.bit.messaging.group.model.GroupJob
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.GroupKeyStore
import com.yet1other.bit.vault.KeyVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The groups of this phone (ADR-061, docs/architecture/05-group-packets.md): one for the process, over every run of the
 * mesh. What the user does is stored also while the mesh is off, and goes out in the next run. [scope] runs one
 * coroutine at a time.
 *
 * Every change of keys and tables is one turn ([GroupContext.turn]). What comes in waits in one bounded mailbox; one
 * that is lost there comes again, as all of it is repeated until this phone says that it has it. What is to be done
 * later is in [GroupPlan], with one timer.
 */
internal class Groups(
    private val scope: CoroutineScope,
    rows: GroupDao,
    store: GroupKeyStore,
    vault: KeyVault,
    nickname: suspend () -> String,
    isBlocked: (PeerId) -> Boolean,
    private val clock: MonotonicClock,
    wall: WallClock,
    random: RandomBytes,
    /** The runtime's: around a transaction that makes an Outbox entry, and [enqueued]. */
    private val outboxLock: Mutex,
    override val reachable: StateFlow<Set<PeerId>>,
    private val enqueued: suspend (MessageId, PeerId) -> Unit,
    /** How the calls of the groups go that others host. */
    onCall: (chatId: Long, GroupCallWord) -> Unit = { _, _ -> },
) : GroupMessaging, GroupInput {

    private sealed interface Incoming {
        class Air(val packet: ReceivedGroupPacket) : Incoming

        class Payload(val from: PeerId, val payload: GroupPayload) : Incoming

        class Acks(val from: PeerId, val ids: List<MessageId>) : Incoming
    }

    private val timers = Timers<Unit>(scope, clock) { surely(PlanEvent.Fired(clock.nowMs())) }
    private val owner = ActorStateOwner(scope, GroupPlan(), GroupPlanReducer, interpret = ::interpret)
    private val on =
        GroupContext(scope, GroupEpochs(rows, store, vault), rows, clock, wall, random, isBlocked, plan = ::plan)
    private val texts: GroupTexts =
        GroupTexts(
            on,
            onHave = { epoch, peer, counters -> sync.heard(epoch, peer, counters) },
            onLeft = { lists.left(it) },
            onCall = { epoch, host, call -> calls.heard(epoch, host, call) },
        )
    private val sync: GroupSync = GroupSync(on) { texts }
    private val calls: GroupCallWords = GroupCallWords(on, texts, onCall)
    private val lists =
        GroupLists(on, texts, nickname) { answer, store ->
            // Only around the transaction: a private send waits for it.
            outboxLock.withLock {
                store().also { isStored ->
                    if (isStored && answer != null) enqueued(MessageId.of(answer.eventId), PeerId.of(answer.creator))
                }
            }
        }

    /** Changed in a turn, or when the database is sealed and no turn works any more. Tests look at them. */
    internal val farewells = ArrayList<GroupTexts.Farewell>()

    /** What a run that ends had just taken out is undelivered. */
    private val incoming = Channel<Incoming>(MAILBOX, onUndeliveredElement = ::forget)

    val counters: StateFlow<GroupCounters>
        get() = on.counters

    /** The epochs in the memory of this engine, for tests. */
    internal suspend fun open(): List<GroupEpoch> = on.turn { on.epochs.open }

    // --- the plan ----------------------------------------------------------------------------------------

    private suspend fun plan(event: PlanEvent) {
        while (!owner.offer(event) && scope.isActive) delay(FULL_PAUSE_MS)
    }

    private fun surely(event: PlanEvent) {
        if (!owner.offer(event)) scope.launch { plan(event) }
    }

    private fun interpret(effect: PlanEffect) {
        when (effect) {
            is PlanEffect.Run -> on.run?.scope?.launch { run(effect.job) }
            is PlanEffect.Wake -> timers.start(Unit, effect.atMs)
            PlanEffect.NoWake -> timers.cancel(Unit)
        }
    }

    private suspend fun run(job: GroupJob) {
        val done =
            on.tryTurn("work for the groups") {
                // The run ended while this waited: the next one plans anew.
                if (on.run != null) work(job)
            }
        if (!done) on.soon(job, AGAIN_MS)
    }

    private suspend fun work(job: GroupJob) =
        when (job) {
            is GroupJob.Have -> texts.have(job)
            is GroupJob.Repeat -> texts.repeat(job)
            is GroupJob.Tell -> lists.tell(job.chatId)
            is GroupJob.Sync -> sync.ask(job)
            GroupJob.Farewell -> sayFarewell()
            is GroupJob.Open -> texts.openWaiting(job.chatId)
            GroupJob.CatchUp -> on.epochs.catchUp()
            GroupJob.Store -> on.epochs.flush()
            GroupJob.Sweep -> sweep()
        }

    private suspend fun sweep() {
        on.soon(GroupJob.Sweep, SWEEP_EVERY_MS)
        if (on.epochs.all.isEmpty()) return
        val before = on.wall.nowEpochMs() - GroupTexts.KEPT_MS
        on.epochs.close(on.rows.sweep(packetsBeforeMs = before, epochsBeforeMs = before))
        lists.eraseOldKeys()
        on.soon(GroupJob.CatchUp, 0)
        // After a Join, also one that a crash cut short.
        for (group in on.epochs.all) if (group.isMember) on.soon(GroupJob.Open(group.chatId), 0)
        on.soon(GroupJob.Store, 0)
    }

    // --- a run of the mesh -------------------------------------------------------------------------------

    fun attach(run: GroupRun) {
        on.run = run
        // From before the run: their sessions are gone.
        forgetWaiting()
        run.scope.launch { run.mesh.groupPackets.collect { offer(Incoming.Air(it)) } }
        run.scope.launch {
            for (item in incoming) try {
                take(item)
            } finally {
                forget(item)
            }
        }
        run.scope.launch {
            on.soon(GroupJob.Sweep, 0)
            // Of a group left while the mesh was off.
            on.soon(GroupJob.Farewell, 0)
        }
        run.scope.launch { watchSessions(run) }
        run.scope.launch {
            var before = emptySet<PeerId>()
            run.reachable.collect { now ->
                val new = now - before
                before = now
                if (new.isNotEmpty()) on.tryTurn("meet members") { met(new) }
            }
        }
    }

    /**
     * The coroutines of the run are over. Waits for no turn: one that is on its way ends by itself, and after it the
     * keys are written and leave the memory. Only what is to be said of a group that was left ([farewells]) waits for
     * the next run, with two keys of its own; when a wipe sealed the database, they go too. Safe to repeat.
     */
    suspend fun detach() {
        on.run = null
        on.able = emptySet()
        on.near = emptySet()
        forgetWaiting()
        plan(PlanEvent.Clear)
        scope.launch {
            if (on.rest()) return@launch
            farewells.forEach(GroupTexts.Farewell::destroy)
            farewells.clear()
        }
    }

    private fun forgetWaiting() = generateSequence { incoming.tryReceive().getOrNull() }.forEach(::forget)

    private suspend fun watchSessions(run: GroupRun) {
        // Of the run before.
        on.tryTurn("meet neighbors") { sync.clear() }
        var before = emptySet<PeerId>()
        combine(run.session.established, run.session.capabilities, run.mesh.neighbors) {
                established,
                capabilities,
                neighbors ->
                val able = established.filterTo(HashSet()) { capabilities[it]?.has(PeerCapabilities.GROUPS) == true }
                able to neighbors.intersect(able)
            }
            .collect { (able, near) ->
                on.able = able
                on.near = near
                val new = able - before
                before = able
                on.tryTurn("meet neighbors") {
                    sync.neighbors(near)
                    if (new.isNotEmpty()) lists.met(new)
                }
            }
    }

    private suspend fun met(peers: Set<PeerId>) {
        if (farewells.isNotEmpty()) on.soon(GroupJob.Farewell, 0)
        lists.met(peers)
        for (epoch in on.epochs.open) if (peers.any { it in epoch.byPeer }) texts.metAgain(epoch)
    }

    private fun offer(item: Incoming) {
        if (incoming.trySend(item).isFailure) {
            forget(item)
            on.count { it.copy(dropped = it.dropped + 1) }
        }
    }

    /** It may have the key of an epoch in it. */
    private fun forget(item: Incoming) {
        if (item is Incoming.Payload) item.payload.forgetKey()
    }

    /**
     * From the inbox: it came in the session with [from]. A build that does not announce groups takes nothing of them:
     * it has no screen that could end what comes.
     */
    override fun received(from: PeerId, payload: GroupPayload) {
        if (on.run?.session?.announced?.has(PeerCapabilities.GROUPS) == true)
            return offer(Incoming.Payload(from, payload))
        payload.forgetKey()
        on.count { it.copy(unasked = it.unasked + 1) }
    }

    /** [ids]: of a DELIVERY_ACK. Most are of private messages. */
    override fun acked(from: PeerId, ids: List<MessageId>) {
        val awaited = lists.awaited
        val ours = ids.filter { it in awaited }
        if (ours.isNotEmpty()) offer(Incoming.Acks(from, ours))
    }

    private suspend fun take(item: Incoming) {
        val from = (item as? Incoming.Payload)?.from
        val data = (item as? Incoming.Payload)?.payload as? GroupPayload.Data
        if (from == null || data == null) {
            on.tryTurn(TAKE) { takeWhole(item) }
            return
        }
        var goesOn = false
        on.tryTurn(TAKE) { goesOn = sync.mayGive(from) }
        if (!goesOn) return
        var isNew = false
        for (frame in data.packets) on.tryTurn(TAKE) { if (sync.received(from, frame)) isNew = true }
        if (isNew) on.tryTurn(TAKE) { sync.gave(from) }
    }

    private suspend fun takeWhole(item: Incoming) {
        when (item) {
            is Incoming.Air -> texts.take(item.packet.packet, item.packet.frame, isSynced = false)
            is Incoming.Acks -> lists.acked(item.from, item.ids)
            is Incoming.Payload ->
                when (val payload = item.payload) {
                    is GroupPayload.Invite -> lists.invited(item.from, payload)
                    is GroupPayload.KeyUpdate -> lists.updated(item.from, payload)
                    is GroupPayload.Answer -> lists.answered(item.from, payload)
                    is GroupPayload.Inventory -> sync.received(item.from, payload)
                    is GroupPayload.Data -> Unit
                }
        }
    }

    /**
     * By a block, in [chats]: the tables have it, the keys follow. Waits for nothing, as the caller has the lock of the
     * Outbox.
     */
    fun invitationsEnded(chats: List<Long>) {
        if (chats.isEmpty()) return
        scope.launch {
            on.tryTurn("end the invitations of a blocked peer") {
                for (chat in chats) {
                    lists.ended(chat)
                    on.nothingFor(chat)
                }
            }
        }
    }

    // --- what the user does ------------------------------------------------------------------------------

    override suspend fun meet(peers: Set<PeerId>) {
        val run = on.run ?: return
        val room = Semaphore(MEET_AT_ONCE)
        coroutineScope {
            for (peer in peers) launch {
                room.withPermit {
                    if (peer in run.session.established.value) return@withPermit
                    on.meet(peer)
                    withTimeoutOrNull(MEET_MS) { run.session.established.first { peer in it } }
                }
            }
        }
    }

    override suspend fun sendText(chatId: Long, text: String, replyTo: MessageId?): SendResult = on.turn {
        texts.send(chatId, text, replyTo?.toBytes())
    }

    override suspend fun delete(chatId: Long, ids: List<MessageId>): Int = on.turn {
        texts.delete(chatId, ids.map { it.toBytes() })
    }

    override suspend fun create(name: String, members: Set<PeerId>, avatar: Int?): CreateGroupResult = on.turn {
        lists.create(name, members, avatar)
    }

    override suspend fun add(chatId: Long, members: Set<PeerId>): GroupChangeResult = on.turn {
        lists.add(chatId, members)
    }

    override suspend fun remove(chatId: Long, member: PeerId): GroupChangeResult = on.turn {
        lists.remove(chatId, member)
    }

    override suspend fun rename(chatId: Long, name: String): GroupChangeResult = on.turn { lists.rename(chatId, name) }

    override suspend fun setAvatar(chatId: Long, avatar: Int?): GroupChangeResult = on.turn {
        lists.setAvatar(chatId, avatar)
    }

    override suspend fun join(chatId: Long): Boolean = on.turn { lists.join(chatId) }

    override suspend fun leave(chatId: Long) = on.turn {
        val farewell = on.epochs.group(chatId)?.let { texts.farewell(it) }
        lists.leave(chatId)
        on.nothingFor(chatId)
        if (farewell != null) {
            farewells += farewell
            on.soon(GroupJob.Farewell, 0)
        }
    }

    /** How the call goes that this phone hosts in the chat. */
    suspend fun sayCall(chatId: Long, word: GroupCallWord) {
        on.tryTurn("say how a call goes") { calls.say(chatId, word) }
    }

    private suspend fun sayFarewell() {
        // With nobody near it waits for somebody: [met].
        val heard = farewells.filter { it.say(on) !is BroadcastResult.NoNeighbors }.onEach { it.times++ }
        farewells.removeAll { farewell -> (farewell.times >= FAREWELLS_MS.size).also { if (it) farewell.destroy() } }
        heard.filter { it in farewells }.maxOfOrNull { FAREWELLS_MS[it.times] }?.let { on.soon(GroupJob.Farewell, it) }
    }

    private companion object {
        const val MAILBOX = 256
        const val TAKE = "take what came for the groups"
        const val MEET_AT_ONCE = 3
        const val MEET_MS = 10_000L
        const val FULL_PAUSE_MS = 50L
        const val AGAIN_MS = 30_000L
        const val SWEEP_EVERY_MS = 3_600_000L

        /** The pauses before each time. */
        val FAREWELLS_MS = longArrayOf(0, 20_000, 40_000)
    }
}
