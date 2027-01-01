package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.database.group.model.GroupMessageKind
import com.yet1other.bit.database.group.model.NewGroupLine
import com.yet1other.bit.mesh.BroadcastResult
import com.yet1other.bit.messaging.group.model.GroupCallWord
import com.yet1other.bit.messaging.group.model.GroupMate
import com.yet1other.bit.messaging.model.MessageId

/**
 * The calls of the groups, as far as their members hear of them: what the host says (ADR-065 §2) and one line of each
 * call in the chat. Everything here runs in a turn of [on].
 */
internal class GroupCallWords(
    private val on: GroupContext,
    private val texts: GroupTexts,
    private val onWord: (chatId: Long, GroupCallWord) -> Unit,
) {
    /** The last calls that have their line. */
    private val written = LinkedHashSet<Long>()

    /** To everybody in reach, over relays too. Nobody is asked whether they heard it: it is said again. */
    suspend fun say(chatId: Long, word: GroupCallWord) {
        val group = on.epochs.group(chatId)?.takeIf { it.isMember } ?: return
        val epoch = on.epochs.current(group) ?: return
        val people = word.people.mapNotNull { epoch.byPeer[it] }
        val sent = texts.sayState(epoch, GroupInner.Call(word.callId, word.seconds, people))
        if (sent is BroadcastResult.Sent) on.count { it.copy(callWords = it.callWords + 1) }
        write(chatId, word, host = null)
    }

    suspend fun heard(epoch: GroupEpoch, host: GroupMate, call: GroupInner.Call) {
        val group = on.epochs.group(epoch.chatId)?.takeIf { it.isMember } ?: return
        if (on.isBlocked(host.peer) || !on.isIn(group, host.peer)) return
        val people = call.people.mapNotNull { epoch.people[it]?.peer }
        val word = GroupCallWord(call.id, host.peer, call.seconds.coerceAtMost(MAX_SECONDS), people)
        write(epoch.chatId, word, host)
        onWord(epoch.chatId, word)
    }

    /** [host] null: this phone. */
    private suspend fun write(chatId: Long, word: GroupCallWord, host: GroupMate?) {
        if (word.people.isEmpty() || !written.add(word.callId)) return
        if (written.size > MAX_WRITTEN) written.remove(written.first())
        // The same on each phone and after a restart: a call has one line.
        val id = Sha256.hash(LINE_ID + word.callId.toBytes()).copyOf(MessageId.SIZE)
        val line =
            NewGroupLine(
                id,
                GroupMessageKind.CALL,
                host?.fingerprint?.copyOf(GroupTexts.SENDER_SIZE),
                host?.nickname,
                on.wall.nowEpochMs() - word.seconds * 1_000,
            )
        on.rows.called(chatId, line)
    }

    private companion object {
        const val MAX_SECONDS = 24 * 3_600L
        const val MAX_WRITTEN = 64
        val LINE_ID = "bitMessages group call".encodeToByteArray()
    }
}
