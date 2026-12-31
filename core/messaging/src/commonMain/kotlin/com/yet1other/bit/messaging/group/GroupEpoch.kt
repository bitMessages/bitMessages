package com.yet1other.bit.messaging.group

import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.database.Group_epoch
import com.yet1other.bit.messaging.group.model.GroupMate
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.GroupEpochId
import com.yet1other.bit.vault.MemberChains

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
