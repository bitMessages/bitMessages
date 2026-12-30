package com.yet1other.bit.data.saved

import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.EditResult
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.photo.Photo
import kotlinx.coroutines.flow.Flow

/**
 * The part of Saved messages (C16, ADR-052) that
 * [DefaultChatRepository][com.yet1other.bit.data.chat.DefaultChatRepository] sends the Saved chat to: whether a chat is
 * the Saved one, and its header, messages, notes, voice notes, photos, files, reactions and deletes. Internal to
 * `:core:data`, where both sides live, so the chat repository depends on this narrow view and not on
 * [DefaultSavedMessagesRepository][com.yet1other.bit.data.saved.DefaultSavedMessagesRepository] itself. The public
 * contract towards the features stays [com.yet1other.bit.domain.saved.SavedMessagesRepository].
 */
internal interface SavedChat {
    suspend fun isSaved(chat: ChatId): Boolean

    fun header(chat: ChatId): ChatHeader

    fun messages(): Flow<List<ChatMessage>>

    /** A note to yourself: stored at once, never sent. [replyTo] quotes another Saved row. */
    suspend fun note(text: String, replyTo: MessageKey?): SendResult

    /**
     * A voice note to yourself (ADR-052 amendment 1): kept whole on this phone at once, never sent.
     * [SendResult.Invalid] when it is empty, not whole frames, longer than 60 s or too big, or its waveform is out of
     * range.
     */
    suspend fun voice(voice: EncodedVoice, replyTo: MessageKey?): SendResult

    /** The whole frames of the Saved voice note [key]; null when it is no Saved voice note. */
    suspend fun voiceContent(key: MessageKey): ByteArray?

    /**
     * Photos to yourself, one album, with [caption] on the first: kept whole on this phone at once, never sent. Checked
     * as before a send.
     */
    suspend fun photos(photos: List<Photo>, caption: String, replyTo: MessageKey?): SendResult

    /** The JPEG of the Saved photo [key]; null when it is no Saved photo. */
    suspend fun photoContent(key: MessageKey): ByteArray?

    /**
     * The file at [path] with [caption], for yourself: a copy is kept whole on this phone at once, never sent. Checked
     * as before a send.
     */
    suspend fun file(path: String, name: String, caption: String, replyTo: MessageKey?): SendResult

    /** The path of a readable copy of the Saved file [key]; null when it is no Saved file. */
    suspend fun openableFile(key: MessageKey): String?

    /** Replaces the text of your own note or the caption of your photo, whenever it was written. */
    suspend fun edit(key: MessageKey, text: String): EditResult

    /** Replaces your reactions on a Saved row. They stay on this phone. */
    suspend fun setReactions(key: MessageKey, emoji: List<String>): SetReactionsResult

    /** How many of [keys] were Saved messages rows (now deleted). */
    suspend fun delete(keys: List<MessageKey>): Int
}
