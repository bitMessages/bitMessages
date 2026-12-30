package com.yet1other.bit.database.saved

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.SavedFileOf
import com.yet1other.bit.database.SavedMessages
import com.yet1other.bit.database.SavedReactions
import com.yet1other.bit.database.SavedSummary
import com.yet1other.bit.database.message.model.NewPhoto
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * One Saved messages row to store. [atMs] is when it was saved; the row sorts after every row already there. [from] is
 * the author's label of a forwarded copy, null for your own note. [replyTo] is the row a note replies to.
 */
class NewSaved(
    val messageId: ByteArray,
    val body: String,
    val atMs: Long,
    val from: String?,
    val replyTo: ByteArray? = null,
)

/**
 * The voice of a Saved note (ADR-052 amendment 1): [data] is the whole note in [codec], at most [MAX_BYTES]; [waveform]
 * its 1..64 bars. It stays on this phone and an emergency wipe always erases it.
 */
class NewSavedVoice(val codec: Long, val durationMs: Long, val waveform: ByteArray, val data: ByteArray) {
    companion object {
        /**
         * The CHECK of `saved_voice.data`: 93 KiB, 60 s of Opus at 12 kbit/s with its length bytes and room to spare.
         */
        const val MAX_BYTES = 93 * 1024
    }
}

/**
 * A photo in Saved (ADR-049): [jpeg] whole, at most 128 KiB; the row's body is its caption. An emergency wipe always
 * erases it.
 */
class NewSavedPhoto(val row: NewSaved, val shape: NewPhoto, val jpeg: ByteArray)

/**
 * A file in Saved (ADR-049 §7): its content is on disk under [storedName], encrypted with [storedKey]; the row's body
 * is its caption.
 */
class NewSavedFile(
    val row: NewSaved,
    val name: String,
    val size: Long,
    val storedName: String,
    val storedKey: ByteArray,
)

/**
 * The outcome of [SavedDao.edit]. [Done]: also when the note already has that text; nothing is written then. [Invalid]:
 * no text, or no caption, that it can have.
 */
enum class SavedEdit {
    Done,
    NotAllowed,
    NoSuchMessage,
    Invalid,
}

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
     * Only makes the chat when the mark is there. The mark is a row of `setting`, so it goes with the database at the
     * next wipe.
     */
    suspend fun restoreOnce(rows: List<NewSaved>, nowMs: Long)

    /**
     * Makes the chat if needed and stores the voice note [row] (its body empty) with [voice], in one transaction. False
     * when a row with its id exists; nothing is stored then.
     */
    suspend fun insertVoice(row: NewSaved, voice: NewSavedVoice): Boolean

    /**
     * The frames of the voice note [messageId]; null when it is no Saved voice note, or they were removed from this
     * phone.
     */
    suspend fun voiceData(messageId: ByteArray): ByteArray?

    /** Makes the chat if needed and stores [photos] in order, all in one transaction or none. */
    suspend fun insertPhotos(photos: List<NewSavedPhoto>)

    /** The JPEG of the photo [messageId]; null when it is no Saved photo, or it was removed from this phone. */
    suspend fun photoData(messageId: ByteArray): ByteArray?

    /** Makes the chat if needed and stores [file], in one transaction. */
    suspend fun insertFile(file: NewSavedFile)

    /**
     * Where the content of the file [messageId] is; null when it is no Saved file. Its name and key on the disk are
     * null when it was removed from this phone.
     */
    suspend fun file(messageId: ByteArray): SavedFileOf?

    /**
     * Replaces the text of your own note with [text], or the caption of your photo with [caption] ("" takes it away);
     * null is what the user wrote when it is not valid as that. A voice note, a file or a forwarded copy is
     * [SavedEdit.NotAllowed]. The row keeps its place.
     */
    suspend fun edit(messageId: ByteArray, text: String?, nowMs: Long, caption: String? = null): SavedEdit

    /**
     * Deletes the rows of the SAVED chat among [messageIds], their voice, photo or file with them; ids of other chats
     * are not touched. Returns how many.
     */
    suspend fun delete(messageIds: List<ByteArray>): Int

    /** Your reactions on Saved rows, in the order chosen. */
    fun reactions(): Flow<List<SavedReactions>>

    /**
     * Replaces your reactions on [messageId]; empty removes them. Nothing is queued: they stay on this phone. False
     * when there is no such Saved row.
     */
    suspend fun setReactions(messageId: ByteArray, emoji: List<String>): Boolean
}

@Inject
internal class DefaultSavedDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : SavedDao {

    private val saved
        get() = database.savedQueries

    override suspend fun ensureChat(nowMs: Long): Long =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                saved.insertSavedChat(nowMs)
                saved.savedChatId().awaitAsOne()
            }
        }

    override fun summary(): Flow<SavedSummary?> = saved.savedSummary().asFlow().mapToOneOrNull(dispatchers.io)

    override fun messages(): Flow<List<SavedMessages>> = saved.savedMessages().asFlow().mapToList(dispatchers.io)

    override suspend fun isSavedChat(chatId: Long): Boolean =
        withContext(dispatchers.io) {
            saved.savedChatId().awaitAsList().contains(chatId)
        }

    override suspend fun insert(rows: List<NewSaved>) =
        withContext(dispatchers.io) {
            database.transaction { store(rows) }
        }

    override suspend fun restoreOnce(rows: List<NewSaved>, nowMs: Long) =
        withContext(dispatchers.io) {
            database.transaction {
                // The write first: with the JDBC driver (host tests only) a transaction that starts with a read can
                // fail at its first write.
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

    override suspend fun insertVoice(row: NewSaved, voice: NewSavedVoice): Boolean =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                // The write first: with the JDBC driver (host tests only) a transaction that starts with a read can
                // fail at its first write.
                saved.insertSavedChat(row.atMs)
                if (saved.countSaved(row.messageId).awaitAsOne() > 0) return@transactionWithResult false
                store(listOf(row))
                saved.insertSavedVoice(row.messageId, voice.codec, voice.durationMs, voice.waveform, voice.data)
                true
            }
        }

    override suspend fun voiceData(messageId: ByteArray): ByteArray? =
        withContext(dispatchers.io) {
            saved.savedVoiceData(messageId).awaitAsOneOrNull()?.data_
        }

    override suspend fun insertPhotos(photos: List<NewSavedPhoto>) =
        withContext(dispatchers.io) {
            database.transaction {
                store(photos.map { it.row })
                for (photo in photos) {
                    val album = photo.shape.album
                    saved.insertSavedPhoto(
                        message_id = photo.row.messageId,
                        width = photo.shape.width.toLong(),
                        height = photo.shape.height.toLong(),
                        blurhash = photo.shape.blurhash,
                        album_id = album?.albumId,
                        album_index = album?.index?.toLong(),
                        album_count = album?.count?.toLong(),
                        data_ = photo.jpeg,
                    )
                }
            }
        }

    override suspend fun photoData(messageId: ByteArray): ByteArray? =
        withContext(dispatchers.io) {
            saved.savedPhotoData(messageId).awaitAsOneOrNull()?.data_
        }

    override suspend fun insertFile(file: NewSavedFile) =
        withContext(dispatchers.io) {
            database.transaction {
                store(listOf(file.row))
                saved.insertSavedFile(file.row.messageId, file.name, file.size, file.storedName, file.storedKey)
            }
        }

    override suspend fun file(messageId: ByteArray): SavedFileOf? =
        withContext(dispatchers.io) {
            saved.savedFileOf(messageId).awaitAsOneOrNull()
        }

    override suspend fun edit(messageId: ByteArray, text: String?, nowMs: Long, caption: String?): SavedEdit =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                // The write first: with the JDBC driver (host tests only) a transaction that starts with a read can
                // fail at its first write.
                val replaced =
                    (text != null && saved.replaceSavedText(body = text, at = nowMs, message_id = messageId) > 0) ||
                        (caption != null &&
                            saved.replaceSavedCaption(caption = caption, at = nowMs, message_id = messageId) > 0)
                if (replaced) return@transactionWithResult SavedEdit.Done
                val row =
                    saved.savedTextToEdit(messageId).awaitAsOneOrNull()
                        ?: return@transactionWithResult SavedEdit.NoSuchMessage
                when {
                    !row.editable -> SavedEdit.NotAllowed
                    (if (row.is_photo) caption else text) == null -> SavedEdit.Invalid
                    else -> SavedEdit.Done
                }
            }
        }

    override suspend fun delete(messageIds: List<ByteArray>): Int =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                messageIds.count { id ->
                    val deleted = saved.deleteSaved(id) > 0
                    if (deleted) database.reactionQueries.deleteReactionsOfMessage(id)
                    deleted
                }
            }
        }

    override fun reactions(): Flow<List<SavedReactions>> = saved.savedReactions().asFlow().mapToList(dispatchers.io)

    override suspend fun setReactions(messageId: ByteArray, emoji: List<String>): Boolean =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                // The write first: with the JDBC driver (host tests only) a transaction that starts with a read can
                // fail at its first write.
                saved.clearSavedReactions(messageId)
                val here = saved.countSaved(messageId).awaitAsOne() > 0
                if (here)
                    emoji.forEachIndexed { place, e ->
                        database.reactionQueries.insertReaction(messageId, ME, e, place.toLong())
                    }
                here
            }
        }

    private companion object {
        /** The reactor of this phone's own reactions (Reaction.sq). */
        val ME = ByteArray(0)
        const val RESTORED_KEY = "saved_restored"
        const val RESTORED = "1"
    }
}
