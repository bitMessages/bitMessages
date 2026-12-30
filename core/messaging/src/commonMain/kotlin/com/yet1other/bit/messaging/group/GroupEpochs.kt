package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.Log
import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.crypto.group.ChainKey
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.crypto.group.GroupEpochKeys
import com.yet1other.bit.crypto.group.GroupOuter
import com.yet1other.bit.crypto.group.GroupSender
import com.yet1other.bit.database.Group_chat
import com.yet1other.bit.database.Group_epoch
import com.yet1other.bit.database.Group_member
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.database.group.model.ClosedEpoch
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.GroupEpochId
import com.yet1other.bit.vault.GroupKeyStore
import com.yet1other.bit.vault.IdentityKeys
import com.yet1other.bit.vault.KeyVault
import com.yet1other.bit.vault.KeyVaultResult
import com.yet1other.bit.vault.MemberChains
import com.yet1other.bit.vault.OwnChains
import com.yet1other.bit.vault.StoredGroupKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** A group as its rows are now. [people]: in the newest list, who left included. */
internal class GroupNow(val row: Group_chat, val people: List<Group_member>, val me: Int) {
    val chatId
        get() = row.chat_id

    val isMember
        get() = row.membership == GroupState.MEMBER

    val isMine
        get() = me == 0

    val creator: PeerId
        get() = PeerId.of(people.first().peer_id)

    private val byPeer = people.associateBy { PeerId.of(it.peer_id) }

    /** Null also for who left. */
    fun member(peer: PeerId): Group_member? = byPeer[peer]?.takeIf { it.left_epoch == null }

    /** The others an own text is for. */
    val joined: List<Group_member> = people.filter {
        it.idx.toInt() != me && it.joined_epoch != null && it.left_epoch == null
    }

    override fun toString(): String = "GroupNow(${people.size})"
}

internal class GroupMate(
    val peer: PeerId,
    val fingerprint: ByteArray,
    val signingKey: ByteArray,
    val nickname: String,
    val sender: GroupSender,
)

/**
 * An epoch whose keys are here, with the place of every chain. Used only in the turn of the engine. It owns the keys of
 * its chains: [own], [stored] and [others] share none, and each is destroyed when a later one takes its place. What
 * works on one outside the turn takes a copy.
 */
internal class GroupEpoch(
    row: Group_epoch,
    val id: GroupEpochId,
    val people: Map<Int, GroupMate>,
    private val tag: ByteArray,
    private val head: ByteArray,
    val others: MutableMap<Int, MemberChains>,
    /** The next own counters. */
    var own: MemberChains,
    /** As in the key store: every own counter below it may have been used. */
    var stored: MemberChains,
    /** The last own counter of a text in the database. */
    var lastOwn: Long,
    /** The own counters from here on went with texts that were deleted before they went out; null: none. */
    var skipFrom: Long?,
    /** Only on the creator's phone, until every member has it. */
    var key: ByteArray?,
) {
    val chatId = row.chat_id
    val epoch = row.epoch
    val me = row.me.toInt()
    val revision = row.revision
    val sinceMs = row.at

    /** When a newer one came; null: in use. */
    var replacedAtMs = row.replaced_at

    var isDestroyed = false
        private set

    /** Zeros would make a tag and a head too: throws after [destroy], as the keys of the chains do. */
    val tagKey: ByteArray
        get() = tag.also { check(!isDestroyed) { "destroyed" } }

    val headKey: ByteArray
        get() = head.also { check(!isDestroyed) { "destroyed" } }

    val byPeer: Map<PeerId, Int> = people.entries.associate { (index, mate) -> mate.peer to index }

    /** [others] moved since they were written. */
    var isDirty = false

    /**
     * A member said once that we wrote more than we know (§3). [isStateBehind]: the state chain has not moved for it
     * yet.
     */
    var wasRaised = false
    var isStateBehind = false

    /** The next HAVE says up to where nothing of ours can be had any more (§3); and when one last did. */
    var saysFloor = false
    var floorAtMs: Long? = null

    /** When a far jump was tried last, by author and chain. */
    val jumps = HashMap<Pair<Int, GroupChain>, Long>()

    /** When an author last said that over a turn's worth of its texts is over. */
    val skips = HashMap<Int, Long>()

    /** The last own counter that somebody can have. */
    val lastSaid: Long
        get() = skipFrom?.minus(1) ?: lastOwn

    /** Nothing of [index] is missing up to here. */
    fun has(index: Int): Long = if (index == me) lastSaid else (others[index]?.content?.counter ?: 1) - 1

    /** It is not used any more. */
    fun destroy() {
        own.destroy()
        stored.destroy()
        others.values.forEach(MemberChains::destroy)
        key?.fill(0)
        key = null
        isDestroyed = true
        tag.fill(0)
        head.fill(0)
    }

    /** What this phone has of everybody, without zeros. */
    fun counters(): Map<Int, Long> = people.keys.associateWith(::has).filterValues { it > 0 }

    override fun toString(): String = "GroupEpoch(***)"
}

/**
 * The groups of this phone and the keys of their epochs in memory, over the tables and the key store
 * (docs/architecture/05-group-packets.md §2, §3). A key is in the store before its row and after it: an entry without a
 * row is erased at the next [load], a row without an entry is [isLost].
 */
internal class GroupEpochs(private val rows: GroupDao, private val store: GroupKeyStore, private val vault: KeyVault) {

    lateinit var own: IdentityKeys
        private set

    val self: PeerId
        get() = PeerId.of(own.peerId)

    var isLoaded = false
        private set

    private var isStale = false

    /**
     * Groups whose rows make no sense, at the last [load]: they are as if they were not here, and only
     * [GroupLists.leave] takes them.
     */
    val broken: Int
        get() = leftOut.size

    private val leftOut = HashSet<Long>()

    /**
     * Off while the keys are read for each turn anew: a place written ahead would be skipped each time, and a deleted
     * text can name only so many.
     */
    var writesAhead = true

    /** Some chain is behind what the database counts as had: [catchUp] is to run. */
    var isBehind = false
    private val groups = LinkedHashMap<Long, GroupNow>()
    private val epochs = LinkedHashMap<Pair<Long, Long>, GroupEpoch>()

    /** Tag to epoch, by the day of the packet. */
    private val tags = LinkedHashMap<Long, Map<Long, GroupEpoch>>()

    val all: List<GroupNow>
        get() = groups.values.toList()

    val open: List<GroupEpoch>
        get() = epochs.values.toList()

    /** Throws when the keys cannot be read now; the next call tries again. */
    suspend fun load() {
        if (isLoaded) return
        if (isStale) Log.w("Groups", "reading the groups again")
        isStale = true
        // The database first: after the seal of a wipe that is what ends this, not an identity that is gone.
        val here = rows.groups()
        own =
            (vault.identity() as? KeyVaultResult.Present)?.value
                ?: throw NotStoredException(IllegalStateException("no identity"))
        groups.clear()
        leftOut.clear()
        drop { true }
        tags.clear()
        here.forEach { read(it) }
        val rows = rows.epochsWithKeys()
        val ids = here.associate { it.chat_id to it.group_id }
        val named = rows.associateBy { GroupEpochId(ids.getValue(it.chat_id), it.epoch) }
        writing { store.keepOnly(named.keys) }
        for ((id, row) in named) if (row.chat_id in groups) kept { store.read(id) }?.let { put(row, id, it) }
        isLoaded = true
    }

    /**
     * The keys leave the memory: the next [load] reads them again. What moved and was not written by [flush] is made
     * good by [catchUp].
     */
    fun release() {
        isLoaded = false
        isStale = false
        drop { true }
    }

    /**
     * What changes the tables or the keys together with the memory. When it fails, only they say what is so: the next
     * [load] reads them.
     */
    private suspend fun <T> whole(change: suspend () -> T): T {
        val done = isLoaded
        isLoaded = false
        return change().also { isLoaded = done }
    }

    /** Takes the epochs out of the memory that [which] says, by chat and epoch, and their keys with them. */
    private fun drop(which: (Pair<Long, Long>) -> Boolean): List<GroupEpoch> {
        val gone = epochs.filterKeys(which)
        epochs.keys.removeAll(gone.keys)
        tags.clear()
        return gone.values.toList().onEach(GroupEpoch::destroy)
    }

    fun group(chatId: Long): GroupNow? = groups[chatId]

    fun byGroupId(groupId: ByteArray): GroupNow? = groups.values.firstOrNull { it.row.group_id.contentEquals(groupId) }

    fun epoch(chatId: Long, epoch: Long): GroupEpoch? = epochs[chatId to epoch]

    /** The one to write in. */
    fun current(group: GroupNow): GroupEpoch? = epoch(group.chatId, group.row.epoch)

    fun of(chatId: Long): List<GroupEpoch> =
        epochs.values.filter { it.chatId == chatId }.sortedByDescending { it.epoch }

    /** The key store lost the epoch in use. */
    fun isLost(group: GroupNow): Boolean = group.row.membership != GroupState.REMOVED && current(group) == null

    suspend fun refresh(chatId: Long): GroupNow? = whole {
        val row = rows.groups().firstOrNull { it.chat_id == chatId }
        if (row == null) forget(chatId) else read(row)
        groups[chatId]
    }

    private suspend fun read(row: Group_chat) {
        val people = rows.peopleNow(row.chat_id)
        val me = people.firstOrNull { PeerId.of(it.peer_id) == self }?.idx?.toInt()
        // No list without its creator and this phone is ever stored: this is damage, or the database of somebody else.
        if (me == null || people.first().idx != 0L) {
            groups.remove(row.chat_id)
            drop { it.first == row.chat_id }
            if (leftOut.add(row.chat_id)) Log.w("Groups", "a group without this phone or its creator is left out")
            return
        }
        groups[row.chat_id] = GroupNow(row, people, me)
    }

    /** Whose packet this is, by its tag; null: of no group of ours, or of an epoch that is over. */
    fun of(packet: MeshPacket): GroupEpoch? {
        if (epochs.isEmpty()) return null
        val day = packet.timestampMs.floorDiv(DAY_MS)
        val known =
            tags.getOrPut(day) {
                epochs.values.associateBy { GroupOuter.tag(it.tagKey, packet.timestampMs).readLongAt() }
            }
        if (tags.size > MAX_DAYS) tags.remove(tags.keys.first { it != day })
        return known[packet.payload.readLongAt()]
    }

    /**
     * The next [count] own keys of [chain]. The key store has the place behind them before this returns, so none of
     * them is ever given out again, also after a crash and by a store that is older than the database (the counters are
     * there too). They are the caller's, who destroys them after the use.
     */
    suspend fun take(epoch: GroupEpoch, chain: GroupChain, count: Int): List<ChainKey> {
        val next = epoch.own.of(chain)
        val behind = next.counter + count
        if (behind > epoch.stored.of(chain).counter) {
            val ahead = next.at(next.counter + if (writesAhead) maxOf(count, AHEAD) else count)
            val stored = epoch.stored.with(chain, ahead)
            orElse(ahead::destroy) {
                writing { store.putOwn(epoch.id, OwnChains(stored, epoch.key)) }
                if (chain == GroupChain.State) rows.stateCounter(epoch.chatId, epoch.epoch, stored.state.counter - 1)
            }
            // Last: what one of the two refused is written again before a key is given out.
            epoch.stored.of(chain).destroy()
            epoch.stored = stored
        }
        val keys = generateSequence(next.at(next.counter)) { it.at(it.counter + 1) }.take(count).toList()
        ownFrom(epoch, chain, keys.last().at(behind))
        return keys
    }

    /**
     * The own [chain] goes on from [key], a copy that nobody else has. Back only for keys that nothing was encrypted
     * with but what is gone.
     */
    fun ownFrom(epoch: GroupEpoch, chain: GroupChain, key: ChainKey) {
        val before = epoch.own.of(chain)
        epoch.own = epoch.own.with(chain, key)
        before.destroy()
    }

    /** A write failed in a way that leaves open whether it happened: only the tables and the key store say. */
    fun readAgain() {
        isLoaded = false
    }

    /** Moves an own chain to [counter]: what is before it was used by somebody with our keys, an older self. */
    fun skipTo(epoch: GroupEpoch, chain: GroupChain, counter: Long) {
        val now = epoch.own.of(chain)
        if (counter > now.counter) ownFrom(epoch, chain, now.at(counter))
    }

    /** Takes [to] for itself; the key that was in its place is destroyed. */
    fun move(epoch: GroupEpoch, index: Int, chain: GroupChain, to: ChainKey) {
        val chains = epoch.others[index]
        if (chains == null || to.counter <= chains.of(chain).counter) return to.destroy()
        epoch.others[index] = chains.with(chain, to)
        chains.of(chain).destroy()
        epoch.isDirty = true
    }

    /** Writes the chains of the others that moved. */
    suspend fun flush() {
        for (epoch in epochs.values) if (epoch.isDirty) {
            writing {
                store.putOthers(
                    epoch.id,
                    StoredGroupKeys(epoch.tagKey, epoch.headKey, OwnChains(epoch.stored, epoch.key), epoch.others),
                )
            }
            epoch.isDirty = false
        }
    }

    /** The key store lost the epoch in use, and the creator sent its key again. */
    suspend fun restore(group: GroupNow, keys: GroupEpochKeys, people: List<GroupPerson>) = whole {
        val id = GroupEpochId(group.row.group_id, group.row.epoch)
        val made = keys.first(people, group.me, key = null)
        orElse(made::destroy) {
            writing { store.create(id, made) }
            // The own chain goes on after the counters in the tables.
            put(rows.epochsWithKeys().first { it.chat_id == group.chatId && it.epoch == group.row.epoch }, id, made)
        }
    }

    private fun GroupEpochKeys.first(people: List<GroupPerson>, me: Int, key: ByteArray?): StoredGroupKeys {
        fun chains(person: GroupPerson) =
            MemberChains(
                firstKey(GroupChain.Content, person.index, person.fingerprint),
                firstKey(GroupChain.State, person.index, person.fingerprint),
            )
        return StoredGroupKeys(
            tagKey,
            headKey,
            OwnChains(chains(people.first { it.index == me }), key),
            people.filter { it.index != me }.associate { it.index to chains(it) },
        )
    }

    /** Puts the keys of an epoch into the store and then [write]s its row. False when that did not want it. */
    suspend fun create(
        groupId: ByteArray,
        keys: GroupEpochKeys,
        epoch: Long,
        people: List<GroupPerson>,
        me: Int,
        key: ByteArray?,
        write: suspend () -> Long?,
    ): Long? = whole {
        val made = keys.first(people, me, key)
        orElse(made::destroy) { create(GroupEpochId(groupId, epoch), made, write) }
    }

    private suspend fun create(id: GroupEpochId, made: StoredGroupKeys, write: suspend () -> Long?): Long? {
        writing { store.create(id, made) }
        var chatId: Long? = null
        try {
            chatId = write()
        } finally {
            // Also when it threw; what stays here all the same goes at the next start.
            if (chatId == null) withContext(NonCancellable) { runCatching { store.delete(listOf(id)) } }
        }
        if (chatId == null) return null.also { made.destroy() }
        refresh(chatId)
        val all = rows.epochsWithKeys().filter { it.chat_id == chatId }
        for (row in all) epochs[chatId to row.epoch]?.replacedAtMs = row.replaced_at
        put(all.first { it.epoch == id.epoch }, id, made)
        return chatId
    }

    suspend fun eraseKey(epoch: GroupEpoch) {
        if (epoch.key == null) return
        writing { store.putOwn(epoch.id, OwnChains(epoch.stored)) }
        epoch.key?.fill(0)
        epoch.key = null
    }

    suspend fun close(closed: List<ClosedEpoch>) = whole {
        val over = closed.mapTo(HashSet()) { it.chatId to it.epoch }
        val gone = drop { it in over }
        if (gone.isNotEmpty()) writing { store.delete(gone.map { it.id }) }
    }

    /** The keys of epochs that the tables do not want any more. */
    suspend fun closeGone(chatId: Long) {
        val kept = rows.epochsWithKeys().filter { it.chat_id == chatId }.mapTo(HashSet()) { it.epoch }
        close(of(chatId).filter { it.epoch !in kept }.map { ClosedEpoch(chatId, it.epoch) })
    }

    /** The group went from the database. */
    suspend fun forget(chatId: Long) = whole {
        groups.remove(chatId)
        close(of(chatId).map { ClosedEpoch(chatId, it.epoch) })
    }

    /**
     * Moves the chains behind what the database counts as had: a gap was given up, or the key store is older. At most
     * [GroupTexts.MAX_STEPS] steps for one turn, whatever the database says; [isBehind] stays when there is more.
     */
    suspend fun catchUp() {
        isBehind = false
        var room = GroupTexts.MAX_STEPS
        for (epoch in epochs.values) for ((author, chain, to) in behind(epoch)) {
            val step = minOf(to, chain.counter + room)
            if (step > chain.counter) move(epoch, author, GroupChain.Content, chain.at(step))
            room -= step - chain.counter
            if (step < to) {
                isBehind = true
                return
            }
        }
    }

    private suspend fun behind(epoch: GroupEpoch): List<Triple<Int, ChainKey, Long>> =
        rows.seenOfMember(epoch.chatId, epoch.epoch, epoch.me).mapNotNull { (author, counter) ->
            epoch.others[author]?.content?.takeIf { counter + 1 > it.counter }?.let { Triple(author, it, counter + 1) }
        }

    /** Takes [keys] for itself, also when it throws. */
    private suspend fun put(row: Group_epoch, id: GroupEpochId, keys: StoredGroupKeys) =
        orElse(keys::destroy) {
            val groupId = (groups[row.chat_id] ?: return@orElse keys.destroy()).row.group_id
            val me = row.me.toInt()
            val people =
                rows.peopleOf(row.chat_id, row.epoch).associate {
                    val index = it.idx.toInt()
                    index to
                        GroupMate(
                            PeerId.of(it.peer_id),
                            it.fingerprint,
                            it.signing_key,
                            it.nickname,
                            GroupSender(groupId, row.epoch, index, it.fingerprint),
                        )
                }
            // As in [read], of an old epoch.
            if (people[me]?.peer != self) return@orElse keys.destroy()
            val last = rows.seenOfAuthor(row.chat_id, row.epoch, me)[me] ?: 0
            val stored = keys.own.chains
            // A key store older than the database, restored or a write that got lost, must not give a counter out
            // again.
            val own = MemberChains(stored.content.notBefore(last + 1), stored.state.notBefore(row.state_counter + 1))
            val epoch =
                GroupEpoch(
                    row,
                    id,
                    people,
                    keys.tagKey,
                    keys.headKey,
                    keys.others.toMutableMap(),
                    own,
                    stored,
                    last,
                    row.skip_from,
                    keys.own.epochKey,
                )
            epochs.put(row.chat_id to row.epoch, epoch)?.destroy()
            tags.clear()
            if (behind(epoch).isNotEmpty()) isBehind = true
        }

    /** A copy also when it is far enough. */
    private fun ChainKey.notBefore(counter: Long) = at(maxOf(counter, this.counter))

    /** When [work] throws, [destroy] ends the keys that nobody took over. */
    private suspend fun <T> orElse(destroy: () -> Unit, work: suspend () -> T): T {
        var isDone = false
        try {
            return work().also { isDone = true }
        } finally {
            if (!isDone) destroy()
        }
    }

    /** What the key store refuses is one failure for the features, as what the database refuses. */
    private suspend fun <T> kept(call: suspend () -> T): T =
        try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw NotStoredException(e)
        }

    /** Reads the database first: a wipe has sealed it before it erases the keys, and none may be written after that. */
    private suspend fun writing(write: suspend () -> Unit) = kept {
        rows.isGroup(0)
        write()
    }

    companion object {
        /** Own keys written ahead in a run, so that not each text waits for the key store. */
        const val AHEAD = 16
        private const val DAY_MS = 86_400_000L

        /** Packets of 72 h, and a clock that is off on either side. */
        private const val MAX_DAYS = 6
    }
}

internal fun MemberChains.of(chain: GroupChain): ChainKey = if (chain == GroupChain.Content) content else state

private fun MemberChains.with(chain: GroupChain, key: ChainKey) =
    if (chain == GroupChain.Content) MemberChains(key, state) else MemberChains(content, key)
