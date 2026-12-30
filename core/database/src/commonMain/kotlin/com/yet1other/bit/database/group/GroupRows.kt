package com.yet1other.bit.database.group

/** The `membership` values of `group_chat` (Group.sq). */
object GroupState {
    const val INVITED = "INVITED"
    const val MEMBER = "MEMBER"
    const val REMOVED = "REMOVED"
}

/** The `kind` values of `group_message`. */
object GroupMessageKind {
    const val TEXT = "TEXT"

    /** Content of a later version. */
    const val UNKNOWN = "UNKNOWN"

    const val CREATED = "CREATED"
    const val INVITED = "INVITED"
    const val REMOVED = "REMOVED"
    const val RENAMED = "RENAMED"
    const val AVATAR = "AVATAR"
    const val JOINED = "JOINED"
    const val LEFT = "LEFT"
}

object GroupMessageStatus {
    const val QUEUED = "QUEUED"
    const val SENT = "SENT"
    const val RECEIVED = "RECEIVED"
}

/** One entry of the list the creator signs. [since]: the revision that added this person. */
class GroupPerson(
    val index: Int,
    val since: Long,
    val fingerprint: ByteArray,
    val noiseKey: ByteArray,
    val signingKey: ByteArray,
    val nickname: String,
)

/** A list whose signature was checked. [me]: this phone's index in it. [avatar]: 3 bytes, as they came. */
class GroupListRow(
    val name: String,
    val revision: Long,
    val epoch: Long,
    val listHash: ByteArray,
    val keyCheck: ByteArray,
    val people: List<GroupPerson>,
    val me: Int,
    val avatar: Int = NO_AVATAR,
) {
    companion object {
        /** FF FF FF: the creator chose none, and every phone draws the one made from the group's id. */
        const val NO_AVATAR = 0xFF_FFFF
    }
}

/**
 * A line about the group. [sender]: the 16 bytes of who did it, null for you. [body]: the name, in CREATED and RENAMED.
 */
class NewGroupLine(
    val messageId: ByteArray,
    val kind: String,
    val sender: ByteArray?,
    val senderName: String?,
    val atMs: Long,
    val body: String = "",
    val people: List<LinePerson> = emptyList(),
)

/** [fingerprint]: 16 bytes, null for you. */
class LinePerson(val fingerprint: ByteArray?, val name: String?)

/**
 * A text of the group. [sender] is null for your own. [counter] is of its first part in the epoch, [parts] how many it
 * has. [receivedAtMs]: null for your own. [kind]: [GroupMessageKind.TEXT] or [GroupMessageKind.UNKNOWN].
 */
class NewGroupText(
    val messageId: ByteArray,
    val sender: ByteArray?,
    val senderName: String?,
    val counter: Long,
    val body: String,
    val replyTo: ByteArray?,
    val sentAtMs: Long,
    val receivedAtMs: Long?,
    val parts: Int = 1,
    val kind: String = GroupMessageKind.TEXT,
)

/**
 * A packet of the content chain as it goes over the air. [first] is below [counter] when its author skipped some.
 * [atMs]: its author's time. [tried]: an own one that goes to a link now, see [GroupDao.tried].
 */
class NewGroupPacket(
    val epoch: Long,
    val author: Int,
    val counter: Long,
    val packet: ByteArray,
    val atMs: Long,
    val first: Long = counter,
    val tried: Boolean = false,
)

/**
 * Own texts of [epoch] that never left this phone go: the packets from the counter [from] on. The texts among them that
 * stay have new [packets] and are [renumbered]; with none, the next own packet names the counters from [from] on as
 * skipped.
 */
class Withdrawn(
    val epoch: Long,
    val author: Int,
    val from: Long,
    val packets: List<NewGroupPacket>,
    val renumbered: List<Renumbered>,
)

class Renumbered(val oldId: ByteArray, val newId: ByteArray, val counter: Long)

/** What was inside a packet that opened. */
sealed interface GroupContent {
    class Text(val text: NewGroupText) : GroupContent

    /**
     * One of [count] parts of a text; their counters follow each other. [whole] makes the text of all of them, in
     * order, once they are here; null: together they are no text.
     */
    class Part(val index: Int, val count: Int, val body: ByteArray, val whole: (List<ByteArray>) -> NewGroupText?) :
        GroupContent

    class Joined(val line: NewGroupLine) : GroupContent

    class Left(val line: NewGroupLine) : GroupContent

    /** Counted as had, and nothing to show. */
    data object Nothing : GroupContent
}

/** What [GroupDao.received] wrote. */
sealed interface GroupReceived {
    /** It was here, or its counter is behind what is here. */
    data object Known : GroupReceived

    /** The epoch or the group went meanwhile. */
    data object NoEpoch : GroupReceived

    /**
     * [upTo]: nothing of this author is missing up to there now. [text]: a new text is in the chat, [hidden] when its
     * author is blocked.
     */
    class Stored(val upTo: Long, val text: NewGroupText?, val hidden: Boolean, val trimmed: Boolean) : GroupReceived
}

/** What this phone answers to the creator of a group (GROUP_ANSWER): it waits in the Outbox. */
class GroupAnswerEvent(val eventId: ByteArray, val creator: ByteArray, val payload: ByteArray, val expiresAtMs: Long)

/** An epoch whose keys must go. */
data class ClosedEpoch(val chatId: Long, val epoch: Long)
