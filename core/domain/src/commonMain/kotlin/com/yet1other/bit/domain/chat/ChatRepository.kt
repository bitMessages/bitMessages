package com.yet1other.bit.domain.chat

import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoLimits
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

interface ChatRepository {
    /** Home rows, most recent activity first; emits again after every change. */
    fun chats(): Flow<List<ChatSummary>>

    /** Every muted chat, in the order of [chats], also one without a message, which [chats] leaves out. */
    fun mutedChats(): Flow<List<ChatSummary>> = chats().map { all -> all.filter { it.muted } }

    fun chat(id: ChatId): Flow<ChatHeader?>

    /**
     * The private chat with [peer], made when there is none ("Message privately", ADR-046 §10). Opening it does not
     * make the peer known (ADR-055), and a chat made here is not in [chats] before it has a message or the two phones
     * have had a session. Null when there can be none: [peer] is you.
     */
    suspend fun privateChat(peer: PeerId): ChatId? = null

    /**
     * The user opened [chat]. A private chat that they never opened, wrote in, got a message in, pinned, archived or
     * muted goes 30 days after its peer was last seen, together with the peer (ADR-055 §7.6). An open invitation to a
     * group is no longer unread ([ChatSummary.unread]). Nothing is told to anybody.
     */
    suspend fun markOpened(chat: ChatId) = Unit

    /**
     * The stored times and hop count of one message of a private chat; null when it is not there (or [chat] is of
     * another kind).
     */
    suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails?

    /**
     * Returns once the message is committed (it is in the chat's history then); delivery goes on in the background.
     * [replyTo] quotes a message of the same chat. In Saved messages the text is a note: stored, never sent. In the
     * Live area it goes to everybody near at once, never through the Outbox. When nobody takes it, it is stored as
     * [ChatMessage.notSent] ([SendResult.OutOfArea]).
     */
    suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey? = null): SendResult

    /**
     * Sends a recorded voice note to a private chat (draft ADR-040 amendment 1); returns once it is committed, like
     * [sendText]. In Saved messages it is a note kept on this phone, whole and at once (ADR-052 amendment 1).
     * [SendResult.NotAllowed] in a chat that takes no voice notes (the Live area), [SendResult.Invalid] when [voice] is
     * empty, not whole frames or too long.
     */
    suspend fun sendVoice(chat: ChatId, voice: EncodedVoice, replyTo: MessageKey? = null): SendResult =
        SendResult.NotAllowed

    /**
     * The content of the voice note [key] of [chat] that can be played now: the whole note once it is
     * [VoiceState.Complete], while it is [VoiceState.Receiving] the parts from part 0 up to the first one missing. Null
     * when nothing can be played yet, the note is [VoiceState.Broken], or [key] is no voice note.
     */
    suspend fun voiceContent(chat: ChatId, key: MessageKey): ByteArray? = null

    /**
     * Sends [photos], 1..[PhotoLimits.MAX_ALBUM], as one album with [caption] on the first (blank: none; ADR-049 §2).
     * Each becomes a message of its own and goes through the Outbox as a voice note does; all are committed together,
     * or none. In Saved messages they stay on this phone. [SendResult.NotAllowed] where [ChatCapabilities.canAttach] is
     * off, [SendResult.Invalid] for no photos, too many, a caption over [PhotoLimits.MAX_CAPTION_BYTES], or a photo
     * that is not clean: the JPEG is checked again here.
     */
    suspend fun sendPhotos(
        chat: ChatId,
        photos: List<Photo>,
        caption: String = "",
        replyTo: MessageKey? = null,
    ): SendResult = SendResult.NotAllowed

    /**
     * The JPEG of the photo [key] of [chat], checked: nothing but a picture of the size it claims. Null until it is
     * [PhotoState.Complete], when it is [PhotoState.Broken], or when [key] is no photo.
     */
    suspend fun photoContent(chat: ChatId, key: MessageKey): ByteArray? = null

    /**
     * Offers the file at [path], a copy in the app's own cache that the caller deletes after this returns; it is taken
     * as it is, with everything saved inside it (ADR-049 §3). [name] is cleaned here. In Saved messages it is kept on
     * this phone, whole and at once. [SendResult.NotAllowed] where [ChatCapabilities.canAttach] is off,
     * [SendResult.Invalid] for an empty file, one over [FileLimits.MAX_BYTES], no name, or a caption over
     * [FileLimits.MAX_CAPTION_BYTES].
     */
    suspend fun sendFile(
        chat: ChatId,
        path: String,
        name: String,
        caption: String = "",
        replyTo: MessageKey? = null,
    ): SendResult = SendResult.NotAllowed

    /**
     * Asks for the peer's file [key], from the first byte this phone does not have; does nothing when it is asked for
     * or here already.
     */
    suspend fun acceptFile(chat: ChatId, key: MessageKey) = Unit

    /** Stops the file [key] on both phones, yours or the peer's; what came of it is deleted. */
    suspend fun cancelFile(chat: ChatId, key: MessageKey) = Unit

    /**
     * The path of a readable copy of the [FileState.Complete] file [key] under its own name, to open, save or share.
     * The copy is in the app's cache and goes at the next start or 10 minutes after the app was left. Null when there
     * is none to give.
     */
    suspend fun openableFile(chat: ChatId, key: MessageKey): String? = null

    /**
     * Sends your [ChatMessage.notSent] message once more, the same one with a new time, and moves it to the end. Only
     * when the user asks: a public message must not go out by itself later, in another place. [SendResult.OutOfArea]:
     * still nobody, nothing changed. [SendResult.NotAllowed]: [key] is no such message.
     */
    suspend fun sendAgain(chat: ChatId, key: MessageKey): SendResult = SendResult.NotAllowed

    /**
     * Replaces your reactions on [key] of [chat] with [emoji] (empty removes them); committed when this returns, sent
     * to the peer in the background, or kept on this phone in Saved messages. [SetReactionsResult.NoSuchMessage] when
     * [chat] has no such message (any more).
     */
    suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult

    /**
     * Replaces the text of your own message [key] of [chat] (ADR-048); committed when this returns, sent to the peer in
     * the background. Only where [ChatCapabilities.canEdit], see [ChatMessage.canBeEdited]. The peer's phone keeps the
     * earlier text until it is reached: [MessageDetails.editWaiting]. For a photo it is the caption: at most
     * [PhotoLimits.MAX_CAPTION_BYTES], and empty takes it away.
     */
    suspend fun editText(chat: ChatId, key: MessageKey, text: String): EditResult = EditResult.NotAllowed

    /**
     * Deletes messages of [chat]; committed when this returns. [forEveryone]: your own messages only, also removed from
     * the peer's phone when it is reached (a message that never left this phone is just not sent); in Saved messages
     * there is nobody else, so it changes nothing. A key that is not a message of [chat] is skipped, also one of
     * another chat. [DeleteMessagesResult.NotOwn] when [forEveryone] names a peer's message: nothing is deleted then.
     */
    suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean): DeleteMessagesResult

    /** Your composer in [chat] has text, or was cleared. Cheap to call on every change; the peer sees "typing". */
    suspend fun setTyping(chat: ChatId, typing: Boolean)

    /** Pins or unpins private chats (C2). An archived chat is not pinned. Committed when this returns. */
    suspend fun setPinned(chats: Set<ChatId>, on: Boolean)

    /**
     * Archives (and unpins) or unarchives private chats. An archived chat comes back by itself when its peer sends a
     * new message, unless it is muted, and when you send in it.
     */
    suspend fun setArchived(chats: Set<ChatId>, on: Boolean)

    /** Mutes or unmutes private chats. */
    suspend fun setMuted(chats: Set<ChatId>, on: Boolean)
}

sealed interface SendResult {
    data object Committed : SendResult

    data object Invalid : SendResult

    data object NoSuchChat : SendResult

    /** The Live area: nobody took it. The message is in the chat as [ChatMessage.notSent]. */
    data object OutOfArea : SendResult

    /**
     * [forwardText] into a chat that takes none, [ChatRepository.sendAgain] of a message that is not waiting for it.
     */
    data object NotAllowed : SendResult
}

/**
 * Sends a copy of a message to [chat]. Every forward goes through here and not through [ChatRepository.sendText], so
 * the rule of [ChatCapabilities.acceptsForwards] holds whatever a screen offers (ADR-044 §12).
 */
suspend fun ChatRepository.forwardText(chat: ChatId, text: String): SendResult {
    val kind = chat(chat).first()?.kind ?: return SendResult.NoSuchChat
    return if (kind.capabilities.acceptsForwards) sendText(chat, text) else SendResult.NotAllowed
}

/** The outcome of [ChatRepository.setReactions]. */
sealed interface SetReactionsResult {
    data object Committed : SetReactionsResult

    /** The same set as stored: nothing sent. */
    data object Unchanged : SetReactionsResult

    data object NoSuchMessage : SetReactionsResult

    /** Too many, a duplicate, or not an emoji (see [MessageReactions.MAX_PER_PERSON]). */
    data object Invalid : SetReactionsResult
}

/** The outcome of [ChatRepository.deleteMessages]. */
sealed interface DeleteMessagesResult {
    /** [deleted] messages were removed from this phone; fewer than asked when some were already gone. */
    data class Committed(val deleted: Int) : DeleteMessagesResult

    /** Delete for everyone named a message that is not this phone's own; nothing was deleted. */
    data object NotOwn : DeleteMessagesResult
}

enum class EditResult {
    /** Stored; also when [ChatRepository.editText] got the text the message already has. */
    Done,

    /** The text is empty or too long: nothing changed. */
    Invalid,

    /** Not your text message or photo, too old ([ChatMessage.EDIT_TIME]), or a chat without edits. */
    NotAllowed,

    /** The message is not there any more. */
    Gone,
}
