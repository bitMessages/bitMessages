package com.yet1other.bit.database.group

import com.yet1other.bit.database.Candidates
import com.yet1other.bit.database.GroupDetails
import com.yet1other.bit.database.GroupHeader
import com.yet1other.bit.database.GroupSummaries
import com.yet1other.bit.database.Group_chat
import com.yet1other.bit.database.Group_epoch
import com.yet1other.bit.database.Group_member
import com.yet1other.bit.database.MembersShown
import com.yet1other.bit.database.OtherMembers
import com.yet1other.bit.database.PacketsAfter
import com.yet1other.bit.database.PeopleWithKeys
import com.yet1other.bit.database.ReceiptsOf
import com.yet1other.bit.database.UntriedTexts
import com.yet1other.bit.database.WaitingPackets
import com.yet1other.bit.database.group.model.ClosedEpoch
import com.yet1other.bit.database.group.model.GroupAnswerEvent
import com.yet1other.bit.database.group.model.GroupContent
import com.yet1other.bit.database.group.model.GroupListRow
import com.yet1other.bit.database.group.model.GroupReceived
import com.yet1other.bit.database.group.model.NewGroupLine
import com.yet1other.bit.database.group.model.NewGroupPacket
import com.yet1other.bit.database.group.model.NewGroupText
import com.yet1other.bit.database.group.model.Withdrawn
import kotlinx.coroutines.flow.Flow

/**
 * The groups (Group.sq). Every write is one transaction, before anything goes over the air (ADR-009). The history of
 * the chat is in [GroupHistoryDao].
 */
interface GroupDao {
    fun summaries(): Flow<List<GroupSummaries>>

    fun header(chatId: Long): Flow<GroupHeader?>

    /** The others in every group, for "in reach". */
    fun others(): Flow<List<OtherMembers>>

    /** Everybody whose keys this phone has, without who is blocked. */
    fun candidates(): Flow<List<Candidates>>

    /** The members page. */
    fun members(chatId: Long): Flow<List<MembersShown>>

    /** In a group this phone is in, joined or only asked. */
    suspend fun sharesGroupWith(peerId: ByteArray): Boolean

    fun group(chatId: Long): Flow<Group_chat?>

    suspend fun isGroup(chatId: Long): Boolean

    suspend fun groups(): List<Group_chat>

    suspend fun byId(groupId: ByteArray): Group_chat?

    /** The epochs whose keys this phone still has, of all groups. A key store entry of no such epoch must go. */
    suspend fun epochsWithKeys(): List<Group_epoch>

    /** Those of [peers], 999 at most, whose keys this phone has, without who is blocked. */
    suspend fun peopleWithKeys(peers: Collection<ByteArray>): List<PeopleWithKeys>

    suspend fun peopleOf(chatId: Long, epoch: Long): List<Group_member>

    /** Everybody this phone has a row of, those taken out too (`epoch_to`). */
    suspend fun everybody(chatId: Long): List<Group_member>

    /** The people in the list now, those who left too. */
    suspend fun peopleNow(chatId: Long): List<Group_member>

    /**
     * The chat of a new group; [joined] are the indices of who has joined. Null when this phone has the group, or left
     * or declined it since the same revision added it.
     */
    suspend fun create(
        groupId: ByteArray,
        nonce: ByteArray,
        membership: String,
        list: GroupListRow,
        joined: Set<Int>,
        lines: List<NewGroupLine>,
        nowMs: Long,
    ): Long?

    /**
     * Takes a newer list; [membership] null leaves it as it is. False when this phone has this revision or a higher
     * one.
     */
    suspend fun change(
        chatId: Long,
        list: GroupListRow,
        joined: Set<Int>,
        lines: List<NewGroupLine>,
        nowMs: Long,
        membership: String? = null,
    ): Boolean

    /** [line] is of a call, and written once by its id. False: this phone is not in the group. */
    suspend fun called(chatId: Long, line: NewGroupLine): Boolean

    /** The creator took this phone out with [revision]. False when it is out already. */
    suspend fun removed(chatId: Long, revision: Long, line: NewGroupLine, nowMs: Long): Boolean

    /** [packet]: the own one that tells the others. False when no question is open. */
    suspend fun join(chatId: Long, line: NewGroupLine, packet: NewGroupPacket): Boolean

    /**
     * The group goes from this phone, and an invitation of the same revision does not come back. [answer] waits for the
     * creator. [membership]: only while it is that, as a block can end a question first. False: nothing was written.
     */
    suspend fun leave(chatId: Long, answer: GroupAnswerEvent?, nowMs: Long, membership: String? = null): Boolean

    /**
     * The answer Decline, or [answer] null: the invitation was taken back, of a group this phone was in before: that is
     * REMOVED again, with what is here, and an invitation of the same revision does not ask again. Returns the epochs
     * whose keys go; null when it was not in it or nothing is open.
     */
    suspend fun goBack(chatId: Long, revision: Long, answer: GroupAnswerEvent?, nowMs: Long): List<ClosedEpoch>?

    /** Since when this phone, which declined or left the group, was in its list; null when it did not. */
    suspend fun goneSince(groupId: ByteArray): Long?

    /** The open questions, by creator. */
    suspend fun openInvitations(): Map<Long, ByteArray>

    /**
     * The person who came with revision [since], in the list or taken out of it, confirmed [revision] to the creator,
     * this phone.
     */
    suspend fun confirmed(chatId: Long, index: Int, since: Long, revision: Long)

    /** The list as it was at [revision]. */
    suspend fun peopleAt(chatId: Long, revision: Long): List<Group_member>

    /** Who was taken out and did not confirm it. */
    suspend fun untold(chatId: Long): List<Group_member>

    /** Own content: the packets, with the text or the line they carry. False when the group or the epoch went. */
    suspend fun sent(chatId: Long, packets: List<NewGroupPacket>, text: NewGroupText?, nowMs: Long): Boolean

    /** A link took the own packet with [counter]. */
    suspend fun markSent(chatId: Long, epoch: Long, counter: Long)

    suspend fun received(chatId: Long, packet: NewGroupPacket, content: GroupContent): GroupReceived

    /**
     * A packet for a group this phone has not joined: it is opened after that ([waiting], then [received]). False: it
     * is here.
     */
    suspend fun keep(chatId: Long, packet: NewGroupPacket): Boolean

    suspend fun waiting(chatId: Long, count: Int): List<WaitingPackets>

    /** One of [waiting] does not open. */
    suspend fun discard(chatId: Long, epoch: Long, author: Int, counter: Long)

    /** [member] says that it has [counters] (author to counter). True when that is news. */
    suspend fun has(chatId: Long, epoch: Long, member: Int, counters: Map<Int, Long>): Boolean

    /** Author to counter: what [member] has; for this phone's index what this phone has. */
    suspend fun seenOfMember(chatId: Long, epoch: Long, member: Int): Map<Int, Long>

    /** Member to counter: who has how much of [author]. */
    suspend fun seenOfAuthor(chatId: Long, epoch: Long, author: Int): Map<Int, Long>

    /** In their order. */
    suspend fun packetsAfter(chatId: Long, epoch: Long, author: Int, counter: Long, count: Int): List<PacketsAfter>

    /** The first counter that the oldest packet of [author] here stands for; null without any. */
    suspend fun firstKept(chatId: Long, epoch: Long, author: Int): Long?

    /**
     * What is missing of [author] up to [counter] is not waited for any more: only its author can say so. False when
     * nothing was missing.
     */
    suspend fun skipTo(chatId: Long, epoch: Long, author: Int, counter: Long): Boolean

    /**
     * Nobody can have the own content up to [counter] any more. What a member who joined lacks of it is lost for them,
     * and a text in it never counts as delivered, also when they then say that nothing is missing. [member]: only for
     * this one.
     */
    suspend fun lose(chatId: Long, epoch: Long, counter: Long, member: Int? = null)

    suspend fun stateCounter(chatId: Long, epoch: Long, counter: Long)

    suspend fun details(chatId: Long, messageId: ByteArray): GroupDetails?

    /** Who had joined when your own text was sent, those without it first. */
    suspend fun receipts(chatId: Long, messageId: ByteArray): List<ReceiptsOf>

    /** Before the own packet with [counter] is given to a link: what is not tried never left this phone. */
    suspend fun tried(chatId: Long, epoch: Long, counter: Long)

    /** The own texts of [epoch] of which nothing was [tried], nor anything after them. */
    suspend fun untriedTexts(chatId: Long, epoch: Long): List<UntriedTexts>

    /**
     * Only from this phone. The packets stay for who lacks them, but those [withdrawn]. Returns how many there were.
     */
    suspend fun delete(chatId: Long, messageIds: List<ByteArray>, withdrawn: List<Withdrawn> = emptyList()): Int

    /**
     * Packets of before [packetsBeforeMs] go, and a gap they leave is given up. Then epochs replaced before
     * [epochsBeforeMs], and all but the newest [maxEpochs].
     */
    suspend fun sweep(packetsBeforeMs: Long, epochsBeforeMs: Long, maxEpochs: Int = MAX_EPOCHS): List<ClosedEpoch>

    /** All epochs of a group but the newest [maxEpochs] go, right after a new one came. */
    suspend fun closeOld(chatId: Long, maxEpochs: Int = MAX_EPOCHS): List<ClosedEpoch>

    companion object {
        /** Old epochs with keys, the one in use included. */
        const val MAX_EPOCHS = 8

        /** Of one group, 10 MB at the most; the oldest go. A group this phone has not joined: a tenth. */
        const val MAX_PACKETS = 10_000
        const val MAX_WAITING = 1_000

        /** Groups declined or left. */
        const val MAX_GONE = 500L
    }
}
