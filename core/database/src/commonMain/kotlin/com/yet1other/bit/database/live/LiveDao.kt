package com.yet1other.bit.database.live

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.LiveEntries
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

/**
 * One Live area row. [sender] null = you (a message) or no one (LEFT). [atMs] is the display time and the sort key;
 * [receivedAtMs] is null for your own rows.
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
)

/** The Live area history: the `live_message` rows. */
interface LiveDao {
    /** Oldest first; emits again after every change. */
    fun entries(): Flow<List<LiveEntries>>

    /**
     * Makes the LIVE chat if needed, then the row, and marks the id seen at [seenAtMs]. False for an id seen before
     * (even if its row was deleted since): nothing is written.
     */
    suspend fun insert(entry: NewLiveEntry, seenAtMs: Long): Boolean

    /** Forgets the seen ids older than [cutMs]; the history rows are not touched. */
    suspend fun forgetSeenBefore(cutMs: Long)

    /** Deletes the rows that sort before [cutMs]. */
    suspend fun deleteBefore(cutMs: Long)

    suspend fun deleteAll()
}

@Inject
internal class DefaultLiveDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : LiveDao {

    private val live get() = database.liveQueries

    override fun entries(): Flow<List<LiveEntries>> = live.liveEntries().asFlow().mapToList(dispatchers.io)

    override suspend fun insert(entry: NewLiveEntry, seenAtMs: Long): Boolean = withContext(dispatchers.io) {
        database.transactionWithResult {
            if (live.countSeen(entry.messageId).awaitAsOne() > 0) return@transactionWithResult false
            if (database.messageQueries.countById(entry.messageId).awaitAsOne() > 0) return@transactionWithResult false
            live.insertSeen(entry.messageId, seenAtMs)
            database.chatQueries.insertLiveChat(entry.atMs)
            live.insertEntry(
                message_id = entry.messageId,
                sender = entry.sender,
                sent_at = entry.atMs,
                received_at = entry.receivedAtMs,
                sort_key = entry.atMs,
                kind = entry.kind,
                body = entry.body,
                status = if (entry.receivedAtMs == null) "SENT" else "RECEIVED",
                reply_to = entry.replyTo,
                sender_name = entry.senderName,
            )
            true
        }
    }

    override suspend fun forgetSeenBefore(cutMs: Long) = withContext(dispatchers.io) {
        live.forgetSeenBefore(cutMs)
        Unit
    }

    override suspend fun deleteBefore(cutMs: Long) = withContext(dispatchers.io) {
        live.deleteBefore(cutMs)
        Unit
    }

    override suspend fun deleteAll() = withContext(dispatchers.io) {
        live.deleteAll()
        Unit
    }
}
