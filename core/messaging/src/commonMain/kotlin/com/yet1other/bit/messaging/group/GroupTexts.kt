package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.crypto.group.ChainKey
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.crypto.group.GroupOuter
import com.yet1other.bit.database.failure.databaseCall
import com.yet1other.bit.database.group.model.GroupContent
import com.yet1other.bit.database.group.model.GroupMessageKind
import com.yet1other.bit.database.group.model.GroupReceived
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.database.group.model.NewGroupLine
import com.yet1other.bit.database.group.model.NewGroupPacket
import com.yet1other.bit.database.group.model.NewGroupText
import com.yet1other.bit.database.group.model.Renumbered
import com.yet1other.bit.database.group.model.Withdrawn
import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.mesh.BroadcastResult
import com.yet1other.bit.mesh.isSignedBy
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.group.model.GroupCounters
import com.yet1other.bit.messaging.group.model.GroupHead
import com.yet1other.bit.messaging.group.model.GroupJob
import com.yet1other.bit.messaging.group.model.GroupMate
import com.yet1other.bit.messaging.group.model.GroupNow
import com.yet1other.bit.protocol.IdentityPacketSigner
import com.yet1other.bit.protocol.IdentityPacketVerifier
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.launch

/**
 * The packets of the groups: own texts out, the texts of others in, "what I have", and the repeats of own texts for who
 * lacks them (docs/architecture/05-group-packets.md §1, §3). Called in the turn of the engine.
 */
internal class GroupTexts(
    private val on: GroupContext,
    /** A neighbor or not, [PeerId] says what it has. */
    private val onHave: suspend (GroupEpoch, PeerId, Map<Int, Long>) -> Unit,
    /** Somebody left a group of ours. */
    private val onLeft: suspend (GroupNow) -> Unit,
    /** A member says how the call goes that it hosts. */
    private val onCall: suspend (GroupEpoch, GroupMate, GroupInner.Call) -> Unit,
) {
    private val epochs
        get() = on.epochs

    /** The place in the texts that are being repeated. [level]: of the pause after them. */
    private class Round(var cursor: Long = 0, var sent: Int = 0, var level: Int = 0)

    private val rounds = HashMap<Pair<Long, Long>, Round>()
    private var nextRepeatAtMs = 0L

    // --- own content -------------------------------------------------------------------------------------

    suspend fun send(chatId: Long, raw: String, replyTo: ByteArray?): SendResult {
        val text = MessageText.normalize(raw) ?: return SendResult.Invalid
        val group = epochs.group(chatId) ?: return SendResult.NoSuchChat
        val epoch = epochs.current(group)?.takeIf { group.isMember } ?: return SendResult.NotAllowed
        val now = on.wall.nowEpochMs()
        val parts = GroupInner.text(text, now, replyTo, skipped = 0).size
        val sent =
            write(epoch, parts, { GroupInner.text(text, now, replyTo, it) }) { packets ->
                val first = packets.first().counter
                val id = epoch.people.getValue(epoch.me).sender.messageId(first)
                on.rows.sent(chatId, packets, NewGroupText(id, null, null, first, text, replyTo, now, null, parts), now)
            }
        return if (sent) SendResult.Committed else SendResult.NoSuchChat
    }

    /**
     * Encrypts own content, has [store] write it, and only then sends it (ADR-009). Nothing is sent when it is not
     * stored. When [store] says no, its counters are used again: no ciphertext of them is anywhere. When it throws, it
     * may have written them all the same: they are never used again.
     */
    suspend fun write(
        epoch: GroupEpoch,
        count: Int,
        inner: (skipped: Int) -> List<ByteArray>,
        store: suspend (List<NewGroupPacket>) -> Boolean,
    ): Boolean {
        val before = epoch.own.content.let { it.at(it.counter) }
        var isBack = false
        return unlessItThrows({ if (!isBack) before.destroy() }) {
            // Else a deleted text could not be held back: that one of these was given to a link is written before it
            // is.
            val isNear = isNear()
            val packets =
                epochs.take(epoch, GroupChain.Content, count).used { keys ->
                    seal(epoch, keys, inner(skipped(epoch, keys.first())), isNear)
                }
            if (!store(packets)) {
                epochs.ownFrom(epoch, GroupChain.Content, before)
                isBack = true
                return@unlessItThrows false
            }
            epoch.lastOwn = packets.last().counter
            epoch.skipFrom = null
            if (isNear) packets.forEach { say(epoch, it.counter, it.packet) }
            rounds.remove(epoch.chatId to epoch.epoch)
            on.soon(GroupJob.Repeat(epoch.chatId, epoch.epoch), pause(epoch, 0))
            true
        }
    }

    /** The keys go after [use]. */
    private inline fun <T> List<ChainKey>.used(use: (List<ChainKey>) -> T): T =
        try {
            use(this)
        } finally {
            forEach(ChainKey::destroy)
        }

    private suspend fun <T> unlessItThrows(atTheEnd: () -> Unit = {}, change: suspend () -> T): T {
        var isDone = false
        try {
            return change().also { isDone = true }
        } finally {
            if (!isDone) epochs.readAgain()
            atTheEnd()
        }
    }

    private fun isNear() = on.run?.mesh?.neighbors?.value?.isNotEmpty() == true

    /** How many counters before that of [key] were never used, or went with a deleted text. */
    private fun skipped(epoch: GroupEpoch, key: ChainKey): Int =
        (key.counter - epoch.lastSaid - 1).coerceIn(0, GroupInner.MAX_SKIPPED.toLong()).toInt()

    private fun seal(
        epoch: GroupEpoch,
        keys: List<ChainKey>,
        inner: List<ByteArray>,
        tried: Boolean,
    ): List<NewGroupPacket> {
        val now = on.wall.nowEpochMs()
        return inner.mapIndexed { i, bytes ->
            val key = keys[i]
            val skipped = (GroupInner.decode(bytes) as Decoded.Ok).value.skipped
            NewGroupPacket(
                epoch.epoch,
                epoch.me,
                key.counter,
                frame(epoch, key, bytes, now),
                now,
                first = key.counter - skipped,
                tried = tried,
            )
        }
    }

    /**
     * Deletes messages from this phone. An own text that was never given to a link does not go out either, as in a
     * private chat: its counters are named as skipped by the next own packet. The own texts after it did not go out
     * yet: they are encrypted anew under later counters, as the keys of the old ones are gone, and get other ids. When
     * a later one was given to a link already, or more counters than a packet can name would be skipped, the text goes
     * out all the same: else what comes after it would seem undelivered for 72 h.
     */
    suspend fun delete(chatId: Long, ids: List<ByteArray>): Int {
        val group = epochs.group(chatId)
        if (group?.isMember != true) return on.rows.delete(chatId, ids)
        val names = ids.mapTo(HashSet()) { it.toHex() }
        return unlessItThrows {
            val withdrawn = LinkedHashMap<GroupEpoch, Withdrawn>()
            for (epoch in epochs.of(chatId)) withdraw(epoch, names)?.let { withdrawn[epoch] = it }
            val count = on.rows.delete(chatId, ids, withdrawn.values.toList())
            for ((epoch, part) in withdrawn) {
                epoch.lastOwn = part.packets.lastOrNull()?.counter ?: epoch.lastOwn
                epoch.skipFrom = part.from.takeIf { part.packets.isEmpty() }
                rounds.remove(epoch.chatId to epoch.epoch)
                on.soon(GroupJob.Repeat(epoch.chatId, epoch.epoch), pause(epoch, 0))
            }
            count
        }
    }

    private suspend fun withdraw(epoch: GroupEpoch, names: Set<String>): Withdrawn? {
        val texts = on.rows.untriedTexts(epoch.chatId, epoch.epoch).dropWhile { it.message_id.toHex() !in names }
        val from = texts.firstOrNull()?.first_counter ?: return null
        if (epoch.own.content.counter + GroupEpochs.AHEAD - from > GroupInner.MAX_SKIPPED) return null
        val stay = texts.filter { it.message_id.toHex() !in names }
        if (stay.isEmpty()) return Withdrawn(epoch.epoch, epoch.me, from, emptyList(), emptyList())
        val sender = epoch.people.getValue(epoch.me).sender
        val renumbered = LinkedHashMap<String, Renumbered>()
        val packets =
            epochs.take(epoch, GroupChain.Content, stay.sumOf { it.parts.toInt() }).used { all ->
                val keys = ArrayDeque(all)
                stay.flatMapIndexed { i, text ->
                    val own = List(text.parts.toInt()) { keys.removeFirst() }
                    val replyTo = text.reply_to?.let { renumbered[it.toHex()]?.newId ?: it }
                    val first = own.first().counter
                    renumbered[text.message_id.toHex()] = Renumbered(text.message_id, sender.messageId(first), first)
                    val skipped = if (i == 0) (first - from).toInt() else 0
                    seal(epoch, own, GroupInner.text(text.body, text.sent_at, replyTo, skipped), tried = false)
                }
            }
        return Withdrawn(epoch.epoch, epoch.me, from, packets, renumbered.values.toList())
    }

    /** As it is kept: signed, so that a member can hand it on. */
    private fun frame(epoch: GroupEpoch, key: ChainKey, inner: ByteArray, nowMs: Long): ByteArray {
        val ciphertext = epoch.people.getValue(epoch.me).sender.seal(GroupChain.Content, key, GroupPadding.pad(inner))
        val id = on.random.next(Long.SIZE_BYTES)
        val head =
            GroupOuter.mask(
                epoch.headKey,
                epochs.self.toBytes(),
                nowMs,
                id,
                GroupHead(GroupChain.Content, key.counter).encode(),
            )
        val packet =
            MeshPacket(
                type = PacketType.GroupMessage,
                initialTtl = MeshPacket.MAX_TTL,
                hops = 0,
                padded = true,
                fragmentOfSigned = false,
                timestampMs = nowMs,
                packetId = PacketId(PeerId.of(id).value),
                sender = epochs.self,
                recipient = null,
                payload = GroupMessage(GroupOuter.tag(epoch.tagKey, nowMs), head, ciphertext).encode(),
                signature = null,
            )
        return PacketCodec.encode(
            packet.withSignature(IdentityPacketSigner(epochs.own).sign(PacketCodec.signedBytes(packet))),
        )
    }

    /** Sends what [frame] encrypts, with a header of now. The first sending and a repeat look alike. */
    private suspend fun say(
        epoch: GroupEpoch,
        counter: Long,
        frame: ByteArray,
        lacks: List<Int> = emptyList(),
    ): BroadcastResult {
        val packet = (PacketCodec.decode(frame) as? Decoded.Ok)?.value ?: return BroadcastResult.NoNeighbors
        val result =
            on.say(epoch.tagKey, epoch.headKey, GroupChain.Content, counter, GroupMessage.of(packet).ciphertext, lacks)
        // It is sent whatever the row says; the next repeat marks it.
        if (result is BroadcastResult.Sent)
            databaseCall("mark a text as sent") { on.rows.markSent(epoch.chatId, epoch.epoch, counter) }
        return result
    }

    /** The last words in a group: they are not stored, as the group goes from this phone. */
    class Farewell(
        private val tagKey: ByteArray,
        private val headKey: ByteArray,
        private val counter: Long,
        private val ciphertext: ByteArray,
    ) {
        var times = 0

        var isDestroyed = false
            private set

        fun say(on: GroupContext): BroadcastResult {
            check(!isDestroyed) { "destroyed" }
            return on.say(tagKey, headKey, GroupChain.Content, counter, ciphertext)
        }

        fun destroy() {
            isDestroyed = true
            tagKey.fill(0)
            headKey.fill(0)
        }
    }

    suspend fun farewell(group: GroupNow): Farewell? {
        val epoch = epochs.current(group)?.takeIf { group.isMember } ?: return null
        return epochs.take(epoch, GroupChain.Content, 1).used { (key) ->
            val inner = GroupInner.encode(GroupInner.Left(on.wall.nowEpochMs(), skipped(epoch, key)))
            Farewell(
                epoch.tagKey.copyOf(),
                epoch.headKey.copyOf(),
                key.counter,
                epoch.people.getValue(epoch.me).sender.seal(GroupChain.Content, key, GroupPadding.pad(inner)),
            )
        }
    }

    // --- repeats -----------------------------------------------------------------------------------------

    /** Somebody came into reach: do not wait for the pause. */
    suspend fun metAgain(epoch: GroupEpoch) {
        if (epoch.lastSaid == 0L) return
        rounds.remove(epoch.chatId to epoch.epoch)
        on.soon(GroupJob.Repeat(epoch.chatId, epoch.epoch), on.between(2_000, 5_000))
    }

    /** One packet each time, so that all groups together say at most one repeat a second. */
    suspend fun repeat(job: GroupJob.Repeat) {
        val key = job.chatId to job.epoch
        val epoch = epochs.epoch(job.chatId, job.epoch)
        val group = epochs.group(job.chatId)
        val reachable = on.run?.reachable?.value.orEmpty()
        val seen =
            if (epoch == null || epoch.lastSaid == 0L) emptyMap()
            else on.rows.seenOfAuthor(epoch.chatId, epoch.epoch, epoch.me)
        val lack =
            epoch
                ?.people
                .orEmpty()
                .filter { (index, mate) ->
                    index != epoch?.me &&
                        mate.peer in reachable &&
                        group != null &&
                        on.isIn(group, mate.peer) &&
                        (seen[index] ?: 0) < (epoch?.lastSaid ?: 0)
                }
                .keys
        if (epoch == null || group?.isMember != true || lack.isEmpty()) {
            rounds.remove(key)
            return
        }
        val now = on.clock.nowMs()
        if (now < nextRepeatAtMs) return on.at(job, nextRepeatAtMs - now)
        val round = rounds.getOrPut(key) { Round() }
        val from = maxOf(round.cursor, lack.minOf { seen[it] ?: 0 })
        val next =
            if (round.sent < ROUND) on.rows.packetsAfter(epoch.chatId, epoch.epoch, epoch.me, from, 1).firstOrNull()
            else null
        if (next == null) {
            // Over 72 h old: nobody has them any more.
            if (round.sent == 0) return Unit.also { rounds.remove(key) }
            round.level++
            round.cursor = 0
            round.sent = 0
            return on.at(job, pause(epoch, round.level))
        }
        if (!isNear()) return Unit.also { rounds.remove(key) }
        if (next.tried == 0L) on.rows.tried(epoch.chatId, epoch.epoch, next.counter)
        when (
            say(
                epoch,
                next.counter,
                next.packet,
                lack.filter { (seen[it] ?: 0) < next.counter }.take(GroupHead.MAX_LACKS),
            )
        ) {
            is BroadcastResult.Sent -> {
                on.count { it.copy(repeats = it.repeats + 1) }
                round.cursor = next.counter
                round.sent++
                nextRepeatAtMs = now + REPEAT_EVERY_MS
                on.at(job, REPEAT_EVERY_MS)
            }
            BroadcastResult.Backpressure -> on.at(job, 2 * REPEAT_EVERY_MS)
            BroadcastResult.NoNeighbors -> rounds.remove(key)
        }
    }

    private fun pause(epoch: GroupEpoch, level: Int): Long =
        PAUSES_MS[(level + if (epoch.people.size > 16) 1 else 0).coerceAtMost(PAUSES_MS.lastIndex)]

    // --- "what I have" -----------------------------------------------------------------------------------

    suspend fun planHave(epoch: GroupEpoch) {
        val after =
            when (epochs.group(epoch.chatId)?.people.orEmpty().size) {
                in 0..8 -> on.between(2_000, 4_000)
                in 9..16 -> on.between(5_000, 15_000)
                else -> on.between(10_000, 30_000)
            }
        on.soon(GroupJob.Have(epoch.chatId, epoch.epoch), after)
    }

    suspend fun have(job: GroupJob.Have) {
        val epoch = epochs.epoch(job.chatId, job.epoch) ?: return
        if (epochs.group(job.chatId)?.isMember != true || on.run == null) return
        // Of this phone itself it says something else: what is over, for who waits for it. Without any entry it says
        // "nothing yet", and the others repeat.
        val floor = if (epoch.saysFloor) floor(epoch) else 0
        val counters =
            (epoch.counters() - epoch.me)
                .entries
                .sortedByDescending { it.value }
                .take(GroupInner.MAX_HAVE - 1)
                .associate { it.toPair() } + if (floor > 0) mapOf(epoch.me to floor) else emptyMap()
        // From the next word of the others on it looks as if they had it.
        if (floor > 0) on.rows.lose(epoch.chatId, epoch.epoch, floor)
        if (sayState(epoch, GroupInner.Have(counters.toList().sortedBy { it.first }.toMap())) is BroadcastResult.Sent) {
            on.count { it.copy(haves = it.haves + 1) }
            epoch.saysFloor = false
        }
    }

    /** On the state chain: whoever does not hear it now never does. */
    suspend fun sayState(epoch: GroupEpoch, inner: GroupInner): BroadcastResult {
        // Not in the turn that moved the other chain: that is enough of hashing for one.
        if (epoch.isStateBehind) epochs.skipTo(epoch, GroupChain.State, epoch.own.state.counter + MAX_RAISE)
        epoch.isStateBehind = false
        val (counter, ciphertext) =
            epochs.take(epoch, GroupChain.State, 1).used { (key) ->
                val padded = GroupPadding.pad(GroupInner.encode(inner))
                key.counter to epoch.people.getValue(epoch.me).sender.seal(GroupChain.State, key, padded)
            }
        return on.say(epoch.tagKey, epoch.headKey, GroupChain.State, counter, ciphertext)
    }

    /** Up to here nobody can have anything of this phone any more: it is over 72 h old. */
    private suspend fun floor(epoch: GroupEpoch): Long =
        on.rows.firstKept(epoch.chatId, epoch.epoch, epoch.me)?.minus(1) ?: epoch.lastSaid

    /**
     * The member with [index] says it of itself. What it wrote before that and is missing here is given up; a lie costs
     * only the liar's own texts.
     */
    private suspend fun skip(epoch: GroupEpoch, index: Int, floor: Long) {
        val steps = floor + 1 - (epoch.others[index] ?: return).content.counter
        if (steps <= 0) return
        val now = on.clock.nowMs()
        if (steps > MAX_JUMP || steps > MAX_STEPS && epoch.skips[index]?.let { now - it < JUMP_EVERY_MS } == true) {
            none { it.copy(tooFar = it.tooFar + 1) }
            return
        }
        if (steps > MAX_STEPS) epoch.skips[index] = now
        if (!on.rows.skipTo(epoch.chatId, epoch.epoch, index, floor)) return
        epochs.isBehind = true
        planHave(epoch)
    }

    /**
     * The member with [index] has [counters]. What it has of others counts for a sync only: it cannot speak for them.
     */
    suspend fun heard(epoch: GroupEpoch, index: Int, counters: Map<Int, Long>) {
        val mine = counters[epoch.me] ?: 0
        if (mine >= epoch.own.content.counter && !epoch.wasRaised) {
            // An older self wrote these, before this phone's data was restored from an older state (§3).
            epoch.wasRaised = true
            epochs.skipTo(epoch, GroupChain.Content, minOf(mine + 1, epoch.own.content.counter + MAX_RAISE))
            epoch.isStateBehind = true
        }
        val real = minOf(mine, epoch.lastSaid)
        if (real > 0) on.rows.has(epoch.chatId, epoch.epoch, index, mapOf(epoch.me to real))
        if (real < epoch.lastSaid) {
            on.soon(GroupJob.Repeat(epoch.chatId, epoch.epoch), pause(epoch, 0))
            val now = on.clock.nowMs()
            val floor = floor(epoch)
            if (real < floor) on.rows.lose(epoch.chatId, epoch.epoch, floor, index)
            if (epoch.floorAtMs?.let { now - it < FLOOR_EVERY_MS } != true && real < floor) {
                epoch.floorAtMs = now
                epoch.saysFloor = true
                planHave(epoch)
            }
        }
        onHave(epoch, epoch.people.getValue(index).peer, counters)
    }

    // --- packets of others -------------------------------------------------------------------------------

    /**
     * A GROUP_MESSAGE from the air, or one that a member handed over in a session, with its signature checked
     * ([isSynced]). [jumped]: the key of a counter that was too far ahead. True when it brought something new.
     */
    suspend fun take(packet: MeshPacket, frame: ByteArray, isSynced: Boolean, jumped: ChainKey? = null): Boolean {
        val epoch = epochs.of(packet) ?: return false
        val group = epochs.group(epoch.chatId)?.takeIf { it.row.membership != GroupState.REMOVED } ?: return false
        val index = epoch.byPeer[packet.sender]
        if (index == null || wentBefore(group, epoch, packet))
            return none { it.copy(fromStrangers = it.fromStrangers + 1) }
        if (index == epoch.me) return false
        val mate = epoch.people.getValue(index)
        if (!isSynced && !IdentityPacketVerifier.isSignedBy(mate.signingKey, packet))
            return none { it.copy(badSignatures = it.badSignatures + 1) }
        val message = GroupMessage.of(packet)
        val head =
            GroupHead.decode(
                GroupOuter.mask(
                    epoch.headKey,
                    packet.sender.toBytes(),
                    packet.timestampMs,
                    packet.packetId.value.toBytes(),
                    message.head,
                ),
            ) ?: return none { it.copy(unreadable = it.unreadable + 1) }
        if (!group.isMember) {
            // Nothing of it was opened: its counter is only what somebody says.
            if (head.counter > MAX_STEPS) return none { it.copy(tooFar = it.tooFar + 1) }
            return head.chain == GroupChain.Content &&
                on.rows.keep(epoch.chatId, NewGroupPacket(epoch.epoch, index, head.counter, frame, packet.timestampMs))
        }
        on.speaks(epoch.chatId, packet.sender)
        val chain = epoch.others[index]?.of(head.chain) ?: return false
        if (head.counter < chain.counter) {
            // It is for us, and our word that we have it got lost.
            if (head.chain == GroupChain.Content && epoch.me in head.lacks) planHave(epoch)
            return false
        }
        val key =
            when {
                jumped != null -> jumped.takeIf { it.counter == head.counter } ?: return false
                head.counter - chain.counter <= MAX_STEPS -> chain.at(head.counter)
                else -> {
                    jump(group, epoch, index, chain, head, packet, frame, isSynced)
                    return false
                }
            }
        return listOf(key).used {
            opened(group, epoch, mate, index, chain, head, key, packet, frame, isJump = jumped != null)
        }
    }

    /** What [take] does with the [key] of the message. */
    private suspend fun opened(
        group: GroupNow,
        epoch: GroupEpoch,
        mate: GroupMate,
        index: Int,
        chain: ChainKey,
        head: GroupHead,
        key: ChainKey,
        packet: MeshPacket,
        frame: ByteArray,
        isJump: Boolean,
    ): Boolean {
        val message = GroupMessage.of(packet)
        val plaintext =
            mate.sender.open(head.chain, key, message.ciphertext)?.let(GroupPadding::unpad)
                ?: return none { it.copy(unreadable = it.unreadable + 1) }
        val inner = (GroupInner.decode(plaintext) as? Decoded.Ok)?.value
        if (head.chain == GroupChain.State) {
            epochs.move(epoch, index, GroupChain.State, key.at(head.counter + 1))
            on.soon(GroupJob.Store, STORE_AFTER_MS)
            if (inner is GroupInner.Have) {
                inner.counters[index]?.let { skip(epoch, index, it) }
                heard(epoch, index, inner.counters - index)
            }
            if (inner is GroupInner.Call) onCall(epoch, mate, inner)
            return false
        }
        // After a jump what is between is given up: nobody nearby has it.
        val first = if (isJump) chain.counter else (head.counter - (inner?.skipped ?: 0)).coerceAtLeast(1)
        val row = NewGroupPacket(epoch.epoch, index, head.counter, frame, packet.timestampMs, first)
        return when (
            val received = on.rows.received(epoch.chatId, row, content(mate, head.counter, packet, inner, plaintext))
        ) {
            GroupReceived.NoEpoch -> false
            GroupReceived.Known -> {
                if (epoch.me in head.lacks) planHave(epoch)
                false
            }
            is GroupReceived.Stored -> {
                val next = received.upTo + 1
                if (next >= key.counter) epochs.move(epoch, index, GroupChain.Content, key.at(next))
                if (received.trimmed || next in chain.counter + 1..<key.counter) epochs.isBehind = true
                on.count { it.copy(received = it.received + 1, farJumps = it.farJumps + if (isJump) 1 else 0) }
                on.soon(GroupJob.Store, STORE_AFTER_MS)
                planHave(epoch)
                if (inner is GroupInner.Joined || inner is GroupInner.Left) {
                    val now = epochs.refresh(epoch.chatId)
                    if (inner is GroupInner.Left && now?.isMine == true) onLeft(now)
                }
                true
            }
        }
    }

    /** Somebody taken out still has the keys of the old epoch: what they write in it after that is not taken. */
    private fun wentBefore(group: GroupNow, epoch: GroupEpoch, packet: MeshPacket): Boolean {
        val over = epoch.replacedAtMs ?: return false
        return packet.timestampMs > over + CLOCKS_DIFFER_MS &&
            group.people.none { PeerId.of(it.peer_id) == packet.sender }
    }

    private fun none(change: (GroupCounters) -> GroupCounters): Boolean {
        on.count(change)
        return false
    }

    /** [plaintext]: what a part of a long text is kept as until the others are here. */
    private fun content(
        mate: GroupMate,
        counter: Long,
        packet: MeshPacket,
        inner: GroupInner?,
        plaintext: ByteArray,
    ): GroupContent {
        val now = on.wall.nowEpochMs()
        val sender = mate.fingerprint.copyOf(SENDER_SIZE)
        fun line(kind: String, atMs: Long) =
            NewGroupLine(mate.sender.messageId(counter), kind, sender, mate.nickname, atMs.coerceIn(0, now))
        fun text(
            first: Long,
            body: String,
            replyTo: ByteArray?,
            sentAtMs: Long,
            parts: Int,
            kind: String = GroupMessageKind.TEXT,
        ) =
            NewGroupText(
                mate.sender.messageId(first),
                sender,
                mate.nickname,
                first,
                body,
                replyTo,
                sentAtMs.coerceIn(0, now + DAY_MS),
                now,
                parts,
                kind,
            )
        return when (inner) {
            is GroupInner.Text ->
                if (inner.count == 1) {
                    bodyOf(listOf(inner))?.let {
                        GroupContent.Text(text(counter, it, inner.replyTo, checkNotNull(inner.sentAtMs), 1))
                    } ?: GroupContent.Nothing
                } else {
                    GroupContent.Part(inner.index, inner.count, plaintext) { all ->
                        val parts = all.mapNotNull { (GroupInner.decode(it) as? Decoded.Ok)?.value as? GroupInner.Text }
                        val start = parts.firstOrNull()?.sentAtMs
                        if (parts.size != all.size || start == null) null
                        else bodyOf(parts)?.let { text(counter - inner.index, it, parts[0].replyTo, start, all.size) }
                    }
                }
            is GroupInner.Joined -> GroupContent.Joined(line(GroupMessageKind.JOINED, inner.sentAtMs))
            is GroupInner.Left -> GroupContent.Left(line(GroupMessageKind.LEFT, inner.sentAtMs))
            is GroupInner.Unknown ->
                if (inner.shown)
                    GroupContent.Text(text(counter, "", null, packet.timestampMs, 1, GroupMessageKind.UNKNOWN))
                else GroupContent.Nothing
            is GroupInner.Have,
            is GroupInner.Call,
            null -> GroupContent.Nothing
        }
    }

    private fun bodyOf(parts: List<GroupInner.Text>): String? {
        val bytes = parts.fold(ByteArray(0)) { all, part -> all + part.body }
        return runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
            .getOrNull()
            ?.let { MessageText.normalize(it) }
    }

    /** The one far jump of §3, hashed outside the turn: up to a second of work. */
    private suspend fun jump(
        group: GroupNow,
        epoch: GroupEpoch,
        index: Int,
        chain: ChainKey,
        head: GroupHead,
        packet: MeshPacket,
        frame: ByteArray,
        isSynced: Boolean,
    ) {
        val now = on.clock.nowMs()
        val key = index to head.chain
        val isContent = head.chain == GroupChain.Content
        val isOld = on.wall.nowEpochMs() - epoch.sinceMs >= KEPT_MS
        if (
            head.counter - chain.counter > MAX_JUMP ||
                epoch.jumps[key]?.let { now - it < JUMP_EVERY_MS } == true ||
                (isContent && (!isOld || on.rows.packetsAfter(epoch.chatId, epoch.epoch, index, 0, 1).isNotEmpty()))
        ) {
            none { it.copy(tooFar = it.tooFar + 1) }
            return
        }
        val neighbors = on.near.filter { on.isIn(group, it) }
        if (isContent && !isSynced && neighbors.isNotEmpty()) {
            // They may have what is between, and give it in order.
            neighbors.forEach { on.soon(GroupJob.Sync(it, answer = false), on.between(500, 1_500)) }
            none { it.copy(tooFar = it.tooFar + 1) }
            return
        }
        val run = on.run ?: return
        epoch.jumps[key] = now
        // Of its own: a turn may move the chain meanwhile, and destroy its key.
        val from = chain.at(chain.counter)
        run.scope
            .launch {
                val there = from.at(head.counter)
                // The turn goes on when the run ends, and one that waited for its place may begin after that.
                var isTaken = false
                try {
                    on.tryTurn("take a text after a long time") {
                        if (there.isDestroyed) return@tryTurn
                        isTaken = true
                        listOf(there).used {
                            if (take(packet, frame, isSynced, there))
                                neighbors.forEach { on.soon(GroupJob.Sync(it, answer = false), 1_000) }
                        }
                    }
                } finally {
                    if (!isTaken) there.destroy()
                }
            }
            .invokeOnCompletion { from.destroy() }
    }

    /** After Join: opens what came since the invitation, as much as one turn may hash. */
    suspend fun openWaiting(chatId: Long) {
        var room = MAX_STEPS
        while (true) {
            val waiting = on.rows.waiting(chatId, 64)
            if (waiting.isEmpty()) return
            for (row in waiting) {
                // One that is further ahead than that is not hashed at all.
                val steps =
                    epochs
                        .epoch(chatId, row.epoch)
                        ?.others
                        ?.get(row.author.toInt())
                        ?.let { row.counter - it.content.counter }
                        ?.takeIf { it in 1..MAX_STEPS } ?: 0
                if (steps > room) return on.soon(GroupJob.Open(chatId), 0)
                room -= steps
                val packet = (PacketCodec.decode(row.packet) as? Decoded.Ok)?.value
                // Its signature was checked before it was kept.
                if (packet == null || !take(packet, row.packet, isSynced = true)) {
                    on.rows.discard(chatId, row.epoch, row.author.toInt(), row.counter)
                }
            }
        }
    }

    fun forget(chatId: Long) {
        rounds.keys.removeAll { it.first == chatId }
    }

    companion object {
        const val MAX_STEPS = 1_024L
        const val MAX_JUMP = 65_536L
        private const val JUMP_EVERY_MS = 3_600_000L
        private const val MAX_RAISE = 1_000L
        private const val FLOOR_EVERY_MS = 60_000L
        const val DAY_MS = 86_400_000L

        /** Packets, and the keys of an epoch after the next one came. */
        const val KEPT_MS = 3 * DAY_MS

        /** As the router: two phones' clocks. */
        const val CLOCKS_DIFFER_MS = 15 * 60_000L
        const val SENDER_SIZE = 16
        private const val STORE_AFTER_MS = 5_000L
        private const val REPEAT_EVERY_MS = 1_000L

        /** Packets of one round; a neighbor gets the rest in the session. */
        private const val ROUND = 32
        private val PAUSES_MS = longArrayOf(20_000, 40_000, 80_000, 160_000, 300_000)
    }
}
