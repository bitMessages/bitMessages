package com.yet1other.bit.database.group

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.Group_chat
import com.yet1other.bit.database.group.model.ClosedEpoch
import com.yet1other.bit.database.group.model.GroupAnswerEvent
import com.yet1other.bit.database.group.model.GroupState

// How a group or an open question ends, inside the transaction of whoever ends it: the DAO of the groups, or a block.

/** See [GroupDao.leave]. */
internal suspend fun AppDatabase.leaveGroup(
    chatId: Long,
    answer: GroupAnswerEvent?,
    nowMs: Long,
    membership: String? = null,
): Boolean {
    val group =
        groupQueries.groupOf(chatId).awaitAsOneOrNull()?.takeIf { membership == null || it.membership == membership }
            ?: return false
    remember(group, answer, nowMs)
    groupQueries.deleteGroup(chatId)
    return true
}

/** See [GroupDao.goBack]. */
internal suspend fun AppDatabase.backFromInvitation(
    chatId: Long,
    revision: Long,
    answer: GroupAnswerEvent?,
    nowMs: Long,
): List<ClosedEpoch>? {
    val rows = groupQueries
    val group = rows.groupOf(chatId).awaitAsOneOrNull()?.takeIf { it.membership == GroupState.INVITED } ?: return null
    val from = group.asked_epoch ?: return null
    remember(group, answer, nowMs)
    rows.setMembership(GroupState.REMOVED, chatId)
    rows.setRevision(revision, chatId)
    rows.deleteQuestion(chatId)
    rows.replaceEpochs(at = nowMs, chat_id = chatId, epoch = group.epoch + 1)
    return rows
        .epochsOf(chatId)
        .awaitAsList()
        .filter { it.epoch >= from }
        .map {
            rows.dropKeys(chatId, it.epoch)
            rows.deletePacketsOfEpoch(chatId, it.epoch)
            rows.deleteSeenOfEpoch(chatId, it.epoch)
            ClosedEpoch(chatId, it.epoch)
        }
}

/** Every open question of [creator] ends as with Decline, and without a word to them. Returns the chats. */
internal suspend fun AppDatabase.endInvitationsOf(creator: ByteArray, nowMs: Long): List<Long> {
    val chats =
        groupQueries.openInvitations().awaitAsList().filter { it.creator.contentEquals(creator) }.map { it.chat_id }
    for (chat in chats) if (backFromInvitation(chat, revision = 0, answer = null, nowMs) == null)
        leaveGroup(chat, answer = null, nowMs)
    return chats
}

/** What this phone said no to, and the word of it for the creator. */
private suspend fun AppDatabase.remember(group: Group_chat, answer: GroupAnswerEvent?, nowMs: Long) {
    val me = groupQueries.epochsOf(group.chat_id).awaitAsList().firstOrNull()?.me
    // Null only when the rows make no sense: then nothing is known that could come back.
    groupQueries
        .membersOfEpoch(group.chat_id, group.epoch)
        .awaitAsList()
        .firstOrNull { it.idx == me }
        ?.let {
            groupQueries.insertGone(group.group_id, it.since, nowMs)
            groupQueries.trimGone(GroupDao.MAX_GONE)
        }
    if (answer != null)
        outboxQueries.insertEvent(answer.eventId, answer.creator, KIND_GROUP_ANSWER, answer.expiresAtMs, answer.payload)
}

private const val KIND_GROUP_ANSWER = "GROUP_ANSWER"
