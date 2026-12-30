package com.yet1other.bit.domain.saved

import com.yet1other.bit.domain.chat.model.ChatId
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/**
 * Saved messages (C16, ADR-052), as in Telegram but only on this phone: notes to yourself and copies of messages
 * forwarded here. Nothing in it is ever sent. Its messages, notes and deletes go through
 * [com.yet1other.bit.domain.chat.ChatRepository] with [chat]'s id, whose header's kind is
 * [com.yet1other.bit.domain.chat.model.ChatKind.Saved].
 */
interface SavedMessagesRepository {
    /** The Saved messages chat; made on first use. */
    suspend fun chat(): ChatId

    /** The row on Chats ("On this phone"). The chat is made when this is first collected. */
    val summary: Flow<SavedSummary>

    /**
     * Copies [items] into Saved messages, in this order, as new rows. False when a text could not be stored, such as a
     * blank one or one over the limit; the others are stored all the same.
     */
    suspend fun save(items: List<SavedItem>): Boolean

    /** C10 Privacy "Also erase Saved messages", on by default: off, an emergency wipe keeps them. */
    val eraseOnWipe: Flow<Boolean>

    suspend fun setEraseOnWipe(erase: Boolean)
}

/**
 * The Chats row of Saved messages. [lastVoice] is the length of the newest note when it is a voice note; [lastPhoto]:
 * it is a photo, and [lastText] its caption, often empty. [lastFile]: the name of a file, and [lastText] its caption in
 * the same way.
 */
data class SavedSummary(
    val id: ChatId,
    val lastText: String?,
    val lastActivity: Instant,
    val lastVoice: Duration? = null,
    val lastPhoto: Boolean = false,
    val lastFile: String? = null,
)

/** One message to keep: its text and, for someone else's message, the author's label ("3F2A"). */
data class SavedItem(val text: String, val from: String?)
