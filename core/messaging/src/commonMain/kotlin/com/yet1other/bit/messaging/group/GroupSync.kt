package com.yet1other.bit.messaging.group

import com.yet1other.bit.mesh.groupPacket
import com.yet1other.bit.messaging.group.model.GroupJob
import com.yet1other.bit.messaging.group.model.GroupNow
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.protocol.IdentityPacketVerifier
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.transport.PeerId

/**
 * Two members with a link between them compare what they have and fill the gaps, texts of others too
 * (docs/architecture/05-group-packets.md §5): one answer of at most 8 KiB for each question, and the next question
 * after it. Called in the turn of the engine.
 */
internal class GroupSync(private val on: GroupContext, private val texts: () -> GroupTexts) {

    /** A neighbor: what it said it has, by chat and epoch, and how often it was asked in vain. */
    private class Neighbor(var tries: Int = 0, val has: HashMap<Pair<Long, Long>, Map<Int, Long>> = HashMap())

    private val near = HashMap<PeerId, Neighbor>()

    /** When a neighbor was met last: a link that comes and goes asks no more often. */
    private val met = LinkedHashMap<PeerId, Long>()

    /** By peer and chat. */
    private val given = HashMap<Pair<PeerId, Long>, Long>()

    /**
     * By peer and chat: the epoch and the author where the last answer was full. The next one begins behind it, else a
     * gap that stays would fill every answer with what is there already.
     */
    private val full = LinkedHashMap<Pair<PeerId, Long>, Pair<Long, Int>>()

    suspend fun neighbors(now: Set<PeerId>) {
        near.keys.retainAll(now)
        given.keys.removeAll { it.first !in now }
        for (peer in now - near.keys) {
            near[peer] = Neighbor()
            val clock = on.clock.nowMs()
            val wait = met.remove(peer)?.let { MEET_EVERY_MS - (clock - it) }?.coerceAtLeast(0) ?: 0
            met[peer] = clock + wait
            if (met.size > MAX_MET) met.remove(met.keys.first())
            // One of the two begins.
            if (on.epochs.self < peer) on.soon(GroupJob.Sync(peer, answer = true), wait + on.between(500, 1_500))
        }
    }

    private fun shared(peer: PeerId) = on.epochs.all.filter { it.isMember && on.isIn(it, peer) }

    private fun epochsWith(chatId: Long, peer: PeerId) =
        on.epochs.of(chatId).filter { peer in it.byPeer }.take(GroupPayload.MAX_EPOCHS)

    private fun hasMore(neighbor: Neighbor, epoch: GroupEpoch): Boolean =
        neighbor.has[epoch.chatId to epoch.epoch].orEmpty().any { (author, counter) ->
            author != epoch.me && author in epoch.people && counter > epoch.has(author)
        }

    /** [peer] said what it has, in the air or in a session. */
    suspend fun heard(epoch: GroupEpoch, peer: PeerId, counters: Map<Int, Long>) {
        val neighbor = near[peer] ?: return
        val key = epoch.chatId to epoch.epoch
        val before = neighbor.has[key]
        // In the air nobody says how much they wrote themselves: an inventory did.
        val index = epoch.byPeer[peer]
        val now =
            if (index != null && index !in counters) counters + listOfNotNull(before?.get(index)?.let { index to it })
            else counters
        neighbor.has[key] = now
        if (!hasMore(neighbor, epoch)) return
        if (before != now) neighbor.tries = 0
        on.soon(GroupJob.Sync(peer, answer = false), on.between(3_000, 5_000))
    }

    suspend fun ask(job: GroupJob.Sync) {
        val neighbor = near[job.peer] ?: return
        var missing = false
        for (group in shared(job.peer)) {
            val epochs = epochsWith(group.chatId, job.peer)
            val more = epochs.any { hasMore(neighbor, it) }
            missing = missing || more
            if (more || job.answer) inventory(group, job.peer, job.answer, epochs)
        }
        // The answer can get lost: a session sends once.
        if (missing && neighbor.tries++ < MAX_TRIES) on.at(GroupJob.Sync(job.peer, answer = false), RETRY_MS)
    }

    private suspend fun inventory(group: GroupNow, peer: PeerId, answer: Boolean, epochs: List<GroupEpoch>) {
        if (epochs.isEmpty()) return
        on.tell(
            peer,
            GroupPayload.Inventory(group.row.group_id, answer, epochs.associate { it.epoch to it.counters() }),
        )
    }

    suspend fun received(from: PeerId, inventory: GroupPayload.Inventory) {
        val group = on.epochs.byGroupId(inventory.groupId)?.takeIf { it.isMember && it.member(from) != null }
        if (group == null || from !in near) return refused()
        on.speaks(group.chatId, from)
        for ((number, counters) in inventory.epochs) {
            val epoch = on.epochs.epoch(group.chatId, number) ?: continue
            epoch.byPeer[from]?.let { texts().heard(epoch, it, counters) }
        }
        val epochs = epochsWith(group.chatId, from)
        give(group, from, epochs, inventory.epochs)
        if (inventory.answer) inventory(group, from, answer = false, epochs)
    }

    /** Only of epochs whose list has [to] in it: whoever was added later cannot read what was before. */
    private suspend fun give(group: GroupNow, to: PeerId, epochs: List<GroupEpoch>, has: Map<Long, Map<Int, Long>>) {
        val now = on.clock.nowMs()
        val key = to to group.chatId
        if (given[key]?.let { now - it < GIVE_EVERY_MS } == true) return
        val packets = ArrayList<ByteArray>()
        val own = ArrayList<Pair<Long, Long>>()
        var room = GroupPayload.MAX_DATA_BYTES
        val authors =
            epochs.asReversed().flatMap { epoch ->
                epoch.people.filterValues { it.peer != to }.keys.map { epoch to it }
            }
        val start =
            full.remove(key)?.let { last ->
                authors.indexOfFirst { (epoch, author) -> epoch.epoch to author == last } + 1
            } ?: 0
        gather@ for ((epoch, author) in authors.drop(start) + authors.take(start)) {
            for (row in
                on.rows.packetsAfter(epoch.chatId, epoch.epoch, author, has[epoch.epoch]?.get(author) ?: 0, IN_ONE)) {
                room -= row.packet.size + 2
                if (room < 0) {
                    full[key] = epoch.epoch to author
                    if (full.size > MAX_MET) full.remove(full.keys.first())
                    break@gather
                }
                packets += row.packet
                if (author == epoch.me) {
                    own += epoch.epoch to row.counter
                    if (row.tried == 0L) on.rows.tried(epoch.chatId, epoch.epoch, row.counter)
                }
            }
        }
        if (packets.isEmpty()) return
        given[key] = now
        if (on.tell(to, GroupPayload.Data(packets)) !is SessionSendResult.Sent) return
        on.count { it.copy(given = it.given + packets.size) }
        for ((epoch, counter) in own) on.rows.markSent(group.chatId, epoch, counter)
    }

    /** False: [from] is no neighbor. */
    fun mayGive(from: PeerId): Boolean = (from in near).also { if (!it) refused() }

    /**
     * One packet of what [from] gave; each has a turn of its own, as each can cost all the hashing that a turn may do.
     * True when it was new.
     */
    suspend fun received(from: PeerId, frame: ByteArray): Boolean {
        val now = on.wall.nowEpochMs()
        val packet =
            IdentityPacketVerifier.groupPacket(frame) { packet ->
                on.epochs
                    .of(packet)
                    ?.takeIf { epoch ->
                        from in epoch.byPeer && on.epochs.group(epoch.chatId)?.let { on.isIn(it, from) } == true
                    }
                    ?.let { epoch -> epoch.byPeer[packet.sender]?.let(epoch.people::get)?.signingKey }
            }
        if (packet == null) {
            on.count { it.copy(badSignatures = it.badSignatures + 1) }
            return false
        }
        if (packet.timestampMs !in now - GroupTexts.KEPT_MS..now + GroupTexts.CLOCKS_DIFFER_MS) return false
        return texts().take(packet, frame, isSynced = true)
    }

    /** Something of what [from] gave was new: ask for more. */
    suspend fun gave(from: PeerId) {
        val neighbor = near[from] ?: return
        neighbor.tries = 0
        if (shared(from).any { group -> epochsWith(group.chatId, from).any { hasMore(neighbor, it) } }) {
            on.at(GroupJob.Sync(from, answer = false), NEXT_MS)
        }
    }

    private fun refused() = on.count { it.copy(payloadsRefused = it.payloadsRefused + 1) }

    fun clear() {
        near.clear()
        given.clear()
        full.clear()
    }

    private companion object {
        const val MEET_EVERY_MS = 30_000L
        const val MAX_MET = 64
        const val RETRY_MS = 10_000L
        const val NEXT_MS = 1_000L
        const val GIVE_EVERY_MS = 500L
        const val MAX_TRIES = 3

        /** More of the smallest size do not fit one answer. */
        const val IN_ONE = 32
    }
}
