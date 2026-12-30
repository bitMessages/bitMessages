package com.yet1other.bit.database.storage

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import dev.zacsweers.metro.Inject
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The kinds of the view `stored_content` (Storage.sq). */
object ContentKind {
    const val PHOTO = "PHOTO"
    const val VOICE = "VOICE"
    const val FILE = "FILE"

    /** Everything in Saved messages. */
    const val SAVED = "SAVED"
}

/** [bytes] of [kind] are here, of which [removable] may go now. */
class ContentAmount(val kind: String, val bytes: Long, val removable: Long)

/** [bytes] of the private chat [chatId], and how many [items] of each kind have theirs. */
class ChatContent(val chatId: Long, val bytes: Long, val items: Map<String, Int>)

/**
 * [contents], and what the database and its log take without them ([other]). [chats]: those with content, the largest
 * first; without Saved messages.
 */
class StorageAmounts(val contents: List<ContentAmount>, val other: Long, val chats: List<ChatContent>)

/** What one batch let go. [items] 0: nothing is left to go. */
class RemovedContent(val items: Int, val bytes: Long)

/**
 * The space that photos, voice notes and files take, and letting them go from this phone (ADR-063). Storage.sq decides
 * what may go. The message stays, nobody is told, and the files on the disk go after their rows, by the list of
 * [com.yet1other.bit.database.file.FileDao.left].
 */
interface StorageDao {
    suspend fun amounts(): StorageAmounts

    /**
     * Lets go of up to [BATCH] contents of [kind], in one short transaction, so that a message from the air does not
     * wait.
     */
    suspend fun removeBatch(kind: String): RemovedContent

    /**
     * As [removeBatch] for the private chats, of what counts from before [before]. That is given what stands under
     * [setting] in the same transaction, so a period the user just took back removes nothing more. Null: nothing goes.
     */
    suspend fun removeBatchBefore(setting: String, before: (value: String?) -> Long?): RemovedContent

    /**
     * Gives free pages of the database back to the phone, in small steps. After each one the database is free for as
     * long as the step took, so a write that waits goes first. Nothing when there are fewer than [atLeast].
     */
    suspend fun giveBack(atLeast: Long = 1)

    companion object {
        /** At most 2 MiB of photos. */
        const val BATCH = 16L

        /** 4 MiB in pages of 4 KiB: under it the database uses them again itself. */
        const val WORTH_GIVING_BACK = 1_024L
    }
}

@Inject
internal class DefaultStorageDao(
    private val database: AppDatabase,
    private val driver: SqlDriver,
    private val dispatchers: AppDispatchers,
) : StorageDao {
    private val rows
        get() = database.storageQueries

    override suspend fun amounts(): StorageAmounts =
        withContext(dispatchers.io) {
            val amounts = rows.amounts().awaitAsList()
            val inDatabase = amounts.filter { it.in_file == 0L }.sumOf { it.bytes ?: 0 }
            val contents =
                amounts
                    .groupBy { it.kind }
                    .map { (kind, of) ->
                        ContentAmount(kind, of.sumOf { it.bytes ?: 0 }, of.sumOf { it.removable ?: 0 })
                    }
            // The older chat first when two are equal, so that they do not change places.
            val chats =
                amounts
                    .groupBy { it.chat_id }
                    .mapNotNull { (chat, of) ->
                        chat?.let {
                            ChatContent(
                                it,
                                of.sumOf { it.bytes ?: 0 },
                                of.associate { it.kind to (it.items ?: 0).toInt() },
                            )
                        }
                    }
                    .filter { it.bytes > 0 }
                    .sortedWith(compareByDescending<ChatContent> { it.bytes }.thenBy { it.chatId })
            StorageAmounts(contents, other = maxOf(0, databaseBytes() - inDatabase), chats)
        }

    /** The file and what is in its log. */
    private fun databaseBytes(): Long {
        val page = number("PRAGMA page_size")
        // -1 without a log.
        val log = maxOf(0, number("PRAGMA wal_checkpoint(PASSIVE)", column = 1))
        return number("PRAGMA page_count") * page + log * (page + LOG_FRAME_HEADER)
    }

    override suspend fun removeBatch(kind: String): RemovedContent =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val batch = rows.removableOf(kind, StorageDao.BATCH).awaitAsList()
                batch.forEach { remove(it.message_id, kind) }
                RemovedContent(batch.size, batch.sumOf { it.bytes ?: 0 })
            }
        }

    override suspend fun removeBatchBefore(setting: String, before: (value: String?) -> Long?): RemovedContent =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val time =
                    before(database.settingQueries.valueOf(setting).awaitAsOneOrNull())
                        ?: return@transactionWithResult RemovedContent(0, 0)
                val batch = rows.removableBefore(time, StorageDao.BATCH).awaitAsList()
                batch.forEach { remove(it.message_id, it.kind) }
                RemovedContent(batch.size, batch.sumOf { it.bytes ?: 0 })
            }
        }

    /** The acks still owed for the parts of a peer's photo stay: they say that they came, which is true. */
    private suspend fun remove(messageId: ByteArray, kind: String) {
        when (kind) {
            ContentKind.PHOTO,
            ContentKind.VOICE -> {
                database.mediaQueries.deleteParts(messageId)
                rows.removeMedia(messageId)
            }
            ContentKind.FILE -> rows.removeFile(messageId)
            ContentKind.SAVED -> {
                rows.removeSavedVoice(messageId)
                rows.removeSavedPhoto(messageId)
                rows.removeSavedFile(messageId)
            }
        }
    }

    override suspend fun giveBack(atLeast: Long) =
        withContext(dispatchers.io) {
            var free = number(FREE_PAGES)
            if (free < atLeast) return@withContext
            while (free > 0) {
                val start = TimeSource.Monotonic.markNow()
                // It frees one page for each row it answers with, so it is read to its end. In a transaction it is on
                // the connection that writes.
                database.transaction {
                    driver.executeQuery(
                        null,
                        "PRAGMA incremental_vacuum($STEP)",
                        {
                            while (it.next().value) Unit
                            QueryResult.Unit
                        },
                        0,
                    )
                }
                delay(start.elapsedNow())
                // A database that cannot give back stays as it is.
                val left = number(FREE_PAGES)
                if (left >= free) break
                free = left
            }
            // The file gets smaller with the log's end. When somebody reads now, a later checkpoint does it.
            number("PRAGMA wal_checkpoint(TRUNCATE)")
            Unit
        }

    private fun number(sql: String, column: Int = 0): Long =
        driver
            .executeQuery(null, sql, { QueryResult.Value(if (it.next().value) it.getLong(column) else null) }, 0)
            .value ?: 0

    private companion object {
        /**
         * 256 KiB: a step holds the writer for about 10 ms on the emulator; four times as much took as long in all, and
         * held it six times as long.
         */
        const val STEP = 64
        const val FREE_PAGES = "PRAGMA freelist_count"
        const val LOG_FRAME_HEADER = 24
    }
}
