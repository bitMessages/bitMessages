package com.yet1other.bit.database.saved

import com.yet1other.bit.database.SavedFileOf
import com.yet1other.bit.database.SavedMessages
import com.yet1other.bit.database.SavedReactions
import com.yet1other.bit.database.SavedSummary
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedFile
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.database.saved.model.NewSavedVoice
import com.yet1other.bit.database.saved.model.SavedEdit
import kotlinx.coroutines.flow.Flow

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
