package com.yet1other.bit.database.live

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.LiveDetails
import com.yet1other.bit.database.LiveEntries
import com.yet1other.bit.database.NotSent
import com.yet1other.bit.database.block.isBlocked
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Inject
internal class DefaultLiveDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : LiveDao {

    private val live
        get() = database.liveQueries

    override suspend fun ensureChat(nowMs: Long): Long =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                database.chatQueries.insertLiveChat(nowMs)
                database.chatQueries.liveChatId().awaitAsOne()
            }
        }

    override suspend fun isLiveChat(chatId: Long): Boolean =
        withContext(dispatchers.io) {
            database.chatQueries.liveChatId().awaitAsList().contains(chatId)
        }

    override suspend fun details(messageId: ByteArray): LiveDetails? =
        withContext(dispatchers.io) {
            live.liveDetails(messageId).awaitAsOneOrNull()
        }

    override fun entries(): Flow<List<LiveEntries>> = live.liveEntries().asFlow().mapToList(dispatchers.io)

    override suspend fun insert(entry: NewLiveEntry, seenAtMs: Long): Boolean =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                if (entry.sender?.let { database.isBlocked(it.copyOf(PEER_ID_SIZE)) } == true)
                    return@transactionWithResult false
                if (live.countSeen(entry.messageId).awaitAsOne() > 0) return@transactionWithResult false
                if (database.messageQueries.countById(entry.messageId).awaitAsOne() > 0)
                    return@transactionWithResult false
                live.insertSeen(entry.messageId, seenAtMs)
                database.chatQueries.insertLiveChat(entry.atMs)
                insertRow(entry)
                true
            }
        }

    override suspend fun notSent(messageId: ByteArray): NotSent? =
        withContext(dispatchers.io) {
            live.notSent(messageId).awaitAsOneOrNull()
        }

    override suspend fun markSent(entry: NewLiveEntry) =
        withContext(dispatchers.io) {
            database.transaction {
                live.markSent(at = entry.atMs, message_id = entry.messageId)
                insertRow(entry) // Does nothing while the row is there.
            }
        }

    private suspend fun insertRow(entry: NewLiveEntry) {
        live.insertEntry(
            message_id = entry.messageId,
            sender = entry.sender,
            sent_at = entry.sentAtMs,
            received_at = entry.receivedAtMs,
            sort_key = entry.atMs,
            kind = entry.kind,
            body = entry.body,
            status =
                when {
                    !entry.sent -> LiveStatus.NOT_SENT
                    entry.receivedAtMs == null -> LiveStatus.SENT
                    else -> LiveStatus.RECEIVED
                },
            reply_to = entry.replyTo,
            sender_name = entry.senderName,
            avatar_seed = entry.avatarSeed?.toLong(),
        )
    }

    override suspend fun forgetSeenBefore(cutMs: Long) =
        withContext(dispatchers.io) {
            live.forgetSeenBefore(cutMs)
            Unit
        }

    override suspend fun deleteBefore(cutMs: Long) =
        withContext(dispatchers.io) {
            live.deleteBefore(cutMs)
            Unit
        }

    override suspend fun clearHistory() =
        withContext(dispatchers.io) {
            live.clearHistory()
            Unit
        }

    private companion object {
        /** A peer id is the start of the fingerprint. */
        const val PEER_ID_SIZE = 8
    }
}
