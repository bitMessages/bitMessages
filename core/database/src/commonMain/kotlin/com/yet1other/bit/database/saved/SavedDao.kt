package com.yet1other.bit.database.saved

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.SavedMessages
import com.yet1other.bit.database.SavedReactionsOfChat
import com.yet1other.bit.database.SavedSummary
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * One Saved messages row to store. [atMs] is when it was saved; the row sorts after every row already there.
 * [from] is the author's label of a forwarded copy, null for your own note. [replyTo] is the Saved row it replies
 * to, null for a note or a copy.
 */
class NewSaved(
    val messageId: ByteArray,
    val body: String,
    val atMs: Long,
    val from: String?,
    val replyTo: ByteArray? = null,
)

/** What became of setting this phone's local reactions on a Saved row. */
enum class SavedReactionsResult { Committed, Unchanged, NoSuchMessage }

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

    /**
     * Puts back what a wipe kept, once per database: [rows] as [insert], the choice to keep them
     * ([EraseSavedOnWipe.OFF]) unless the user has chosen since, and the mark that it was done, in one transaction.
     * Only makes the chat when the mark is there. The mark is a row of `setting`, so it goes with the database at the next wipe.
     */
    suspend fun restoreOnce(rows: List<NewSaved>, nowMs: Long)

    /** Deletes the rows of the SAVED chat among [messageIds]; ids of other chats are not touched. Returns how many. */
    suspend fun delete(messageIds: List<ByteArray>): Int

    /** This phone's own local reactions on Saved rows, in the order chosen. */
    fun reactions(): Flow<List<SavedReactionsOfChat>>

    /** Replaces this phone's local reactions on Saved row [target]. Never queued or sent. */
    suspend fun setReactions(target: ByteArray, emoji: List<String>, eventId: ByteArray, version: Long): SavedReactionsResult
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
        database.transaction { store(rows) }
    }

    override suspend fun restoreOnce(rows: List<NewSaved>, nowMs: Long) = withContext(dispatchers.io) {
        database.transaction {
            // A write first: a transaction that starts with a read fails at its first write when another one is writing.
            saved.insertSavedChat(nowMs)
            val settings = database.settingQueries
            if (settings.valueOf(RESTORED_KEY).awaitAsOneOrNull() != null) return@transaction
            store(rows)
            if (settings.valueOf(EraseSavedOnWipe.KEY).awaitAsOneOrNull() == null) {
                settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)
            }
            settings.put(RESTORED_KEY, RESTORED)
        }
    }

    /** Inside a transaction. */
    private suspend fun store(rows: List<NewSaved>) {
        if (rows.isEmpty()) return
        saved.insertSavedChat(rows.first().atMs)
        var last = saved.newestSavedSortKey().awaitAsOne().max_key ?: Long.MIN_VALUE
        for (row in rows) {
            // Past the newest row: two notes saved in one millisecond keep the order they were saved in.
            val sortKey = maxOf(row.atMs, last + 1)
            saved.insertSaved(row.messageId, row.atMs, sortKey, row.body, row.replyTo, row.from)
            last = sortKey
        }
        saved.touchSavedChat(rows.maxOf { it.atMs })
    }

    override suspend fun delete(messageIds: List<ByteArray>): Int = withContext(dispatchers.io) {
        database.transactionWithResult {
            val reactions = database.reactionQueries
            messageIds.sumOf { id ->
                val count = saved.deleteSaved(id)
                if (count > 0) {
                    reactions.deleteReactionsOfMessage(id)
                    reactions.deleteSetsOfMessage(id)
                }
                count
            }.toInt()
        }
    }

    override fun reactions(): Flow<List<SavedReactionsOfChat>> =
        saved.savedReactionsOfChat().asFlow().mapToList(dispatchers.io)

    override suspend fun setReactions(
        target: ByteArray,
        emoji: List<String>,
        eventId: ByteArray,
        version: Long,
    ): SavedReactionsResult = withContext(dispatchers.io) {
        database.transactionWithResult {
            if (saved.countSaved(target).awaitAsOne() == 0L) return@transactionWithResult SavedReactionsResult.NoSuchMessage
            val reactions = database.reactionQueries
            val last = reactions.setOf(target, OWN).awaitAsOneOrNull()
            if (last != null && reactions.reactionsOf(target, OWN).awaitAsList() == emoji) {
                return@transactionWithResult SavedReactionsResult.Unchanged
            }
            if (last == null && emoji.isEmpty()) return@transactionWithResult SavedReactionsResult.Unchanged
            reactions.clearReactions(target, OWN)
            emoji.forEachIndexed { i, e -> reactions.insertReaction(target, OWN, e, i.toLong()) }
            reactions.putSet(target, OWN, maxOf(version, (last?.version ?: 0) + 1), eventId)
            SavedReactionsResult.Committed
        }
    }

    private companion object {
        val OWN = ByteArray(0)
        const val RESTORED_KEY = "saved_restored"
        const val RESTORED = "1"
    }
}
