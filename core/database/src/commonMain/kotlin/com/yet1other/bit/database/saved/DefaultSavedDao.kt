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
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedFile
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.database.saved.model.NewSavedVoice
import com.yet1other.bit.database.saved.model.SavedEdit
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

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
