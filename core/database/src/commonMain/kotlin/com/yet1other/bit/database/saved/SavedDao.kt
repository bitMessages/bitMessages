package com.yet1other.bit.database.saved

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.SavedMessages
import com.yet1other.bit.database.SavedSummary
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * One Saved messages row to store. [atMs] is when it was saved; the row sorts after every row already there.
 * [from] is the author's label of a forwarded copy, null for your own note.
 */
class NewSaved(val messageId: ByteArray, val body: String, val atMs: Long, val from: String?)

/** Saved messages (Saved.sq): the one SAVED chat and its rows, all on this phone only. */
interface SavedDao {
    /** Makes the SAVED chat if needed; returns its id. */
    suspend fun ensureChat(nowMs: Long): Long

    /** Null until [ensureChat] made the row. Emits again after every change. */
    fun summary(): Flow<SavedSummary?>

    /** Oldest first. */
    fun messages(): Flow<List<SavedMessages>>

    /** True when [chatId] is the SAVED chat. */
    suspend fun isSavedChat(chatId: Long): Boolean

    /** Makes the chat if needed and stores [rows] in order, in one transaction. A row whose id exists is skipped. */
    suspend fun insert(rows: List<NewSaved>)

    /** Deletes the rows of the SAVED chat among [messageIds]; ids of other chats are not touched. Returns how many. */
    suspend fun delete(messageIds: List<ByteArray>): Int
}

@Inject
internal class DefaultSavedDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : SavedDao {

    private val saved get() = database.savedQueries

    override suspend fun ensureChat(nowMs: Long): Long = withContext(dispatchers.io) {
        database.transactionWithResult {
            saved.insertSavedChat(nowMs)
            saved.savedChatId().awaitAsOne()
        }
    }

    override fun summary(): Flow<SavedSummary?> = saved.savedSummary().asFlow().mapToOneOrNull(dispatchers.io)

    override fun messages(): Flow<List<SavedMessages>> = saved.savedMessages().asFlow().mapToList(dispatchers.io)

    override suspend fun isSavedChat(chatId: Long): Boolean = withContext(dispatchers.io) {
        saved.savedChatId().awaitAsList().contains(chatId)
    }

    override suspend fun insert(rows: List<NewSaved>) = withContext(dispatchers.io) {
        if (rows.isEmpty()) return@withContext
        database.transaction {
            saved.insertSavedChat(rows.first().atMs)
            var last = saved.newestSavedSortKey().awaitAsOne().max_key ?: Long.MIN_VALUE
            for (row in rows) {
                // Past the newest row: two notes saved in one millisecond keep the order they were saved in.
                val sortKey = maxOf(row.atMs, last + 1)
                saved.insertSaved(row.messageId, row.atMs, sortKey, row.body, row.from)
                last = sortKey
            }
            saved.touchSavedChat(rows.maxOf { it.atMs })
        }
    }

    override suspend fun delete(messageIds: List<ByteArray>): Int = withContext(dispatchers.io) {
        database.transactionWithResult { messageIds.sumOf { saved.deleteSaved(it) }.toInt() }
    }
}
