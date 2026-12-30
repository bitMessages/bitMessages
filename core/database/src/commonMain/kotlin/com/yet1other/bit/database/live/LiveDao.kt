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

/** The `kind` and `body` values of Live area rows (Live.sq). */
object LiveKind {
    const val TEXT = "TEXT"
    const val SYSTEM = "SYSTEM"

    /** SYSTEM body: the sender joined the area. */
    const val JOINED = "JOINED"

    /** SYSTEM body: you left the area (no sender). */
    const val LEFT = "LEFT"
}

/** The `status` values of `live_message` (Live.sq). */
object LiveStatus {
    const val SENT = "SENT"
    const val RECEIVED = "RECEIVED"

    /** Your own message that no phone took (ADR-046 §7). */
    const val NOT_SENT = "NOT_SENT"
}

/**
 * One Live area row. [sender] null = you (a message) or no one (LEFT). [atMs] is the display time and the sort key;
 * [receivedAtMs] is null for your own rows. [avatarSeed]: the sender's, 3 bytes. [sentAtMs]: what the sender says.
 * [sent]: false for your own message that no phone took.
 */
class NewLiveEntry(
    val messageId: ByteArray,
    val sender: ByteArray?,
    val senderName: String?,
    val kind: String,
    val body: String,
    val replyTo: ByteArray?,
    val atMs: Long,
    val receivedAtMs: Long?,
    val avatarSeed: Int? = null,
    val sentAtMs: Long = atMs,
    val sent: Boolean = true,
)

/** The Live area history: the `live_message` rows. */
interface LiveDao {
    /** The LIVE chat's id; the row is made on first use. */
    suspend fun ensureChat(nowMs: Long): Long

    /** True when [chatId] is the LIVE chat. */
    suspend fun isLiveChat(chatId: Long): Boolean

    /** The message with this id; null for a system line and for an id of another chat. */
    suspend fun details(messageId: ByteArray): LiveDetails?

    /**
     * Oldest first, without what a blocked peer wrote or did; emits again after every change, also one of any peer or
     * chat.
     */
    fun entries(): Flow<List<LiveEntries>>

    /**
     * Makes the LIVE chat if needed, then the row, and marks the id seen at [seenAtMs]. False for an id seen before
     * (even if its row was deleted since) and for one of a blocked peer: nothing is written.
     */
    suspend fun insert(entry: NewLiveEntry, seenAtMs: Long): Boolean

    /** Your own message with this id if no phone took it; null for every other. */
    suspend fun notSent(messageId: ByteArray): NotSent?

    /**
     * [entry], your message that was [notSent], went out: it is sent now and has the time of [entry]. It is written
     * anew if the history was cleared meanwhile, as others have it. Works for an id seen before.
     */
    suspend fun markSent(entry: NewLiveEntry)

    /** Forgets the seen ids older than [cutMs]; the history rows are not touched. */
    suspend fun forgetSeenBefore(cutMs: Long)

    /** Deletes the rows that sort before [cutMs]. */
    suspend fun deleteBefore(cutMs: Long)

    /** Deletes all but your messages that no phone took ([LiveStatus.NOT_SENT]). */
    suspend fun clearHistory()
}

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
