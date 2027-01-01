package com.yet1other.bit.data.chat

import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.data.call.pastCall
import com.yet1other.bit.data.peer.peerOf
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.database.ChatById
import com.yet1other.bit.database.ChatSummaries
import com.yet1other.bit.database.MessagesBetween
import com.yet1other.bit.database.ReactionsBetween
import com.yet1other.bit.database.file.model.FileRowState
import com.yet1other.bit.database.message.model.MediaState
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.domain.audio.VoiceCodec
import com.yet1other.bit.domain.call.PastCall
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.FileState
import com.yet1other.bit.domain.chat.model.LastMessage
import com.yet1other.bit.domain.chat.model.MessageFile
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.MessagePhoto
import com.yet1other.bit.domain.chat.model.MessageReactions
import com.yet1other.bit.domain.chat.model.MessageVoice
import com.yet1other.bit.domain.chat.model.PhotoAlbum
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.chat.model.QuotedMessage
import com.yet1other.bit.domain.chat.model.VoiceState
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.PeerId
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.map

private fun peerIdOf(bytes: ByteArray?): PeerId? = bytes?.takeIf { it.size == PeerId.SIZE }?.let(PeerId::of)

internal fun ChatSummaries.toDomain(nearby: Set<PeerId>, showRead: Boolean = true): ChatSummary {
    val peer = peerIdOf(peer_id)
    return ChatSummary(
        id = ChatId(chat_id),
        peerCode = peer?.shortCode().orEmpty(),
        nearby = peer != null && peer in nearby,
        lastMessage =
            last_id?.let { id ->
                val mine = last_mine == true
                val playable = playableVoice(last_media_mime, last_media_codec)
                LastMessage(
                    key = MessageKey(id.toHex()),
                    text = last_body.orEmpty(),
                    mine = mine,
                    status = if (mine) last_status?.toDeliveryStatus(showRead) else null,
                    at = Instant.fromEpochMilliseconds(last_at ?: last_activity),
                    voice = last_voice_ms?.takeIf { playable }?.milliseconds,
                    needsUpdate = last_media_mime != null && !last_photo && (!playable || last_voice_ms == null),
                    photo = last_photo,
                    file = last_file,
                )
            },
        lastActivity = Instant.fromEpochMilliseconds(last_activity),
        pinned = pinned == 1L,
        archived = archived == 1L,
        muted = muted == 1L,
        unread = unread.toInt(),
        peer =
            peer?.let {
                peerOf(
                    it.toDomain(),
                    nickname,
                    avatar_seed,
                    last_seen,
                    known = user_wrote == 1L,
                    blocked = blocked,
                    verified = verified,
                )
            },
        lastCall = lastCall(),
    )
}

/** Null when a message came after it. */
private fun ChatSummaries.lastCall(): PastCall? {
    val at = last_event_at?.takeIf { it >= (last_at ?: 0) } ?: return null
    return pastCall(last_event ?: return null, at, last_event_seconds ?: 0, last_event_outcome ?: return null)
}

internal fun ChatById.toDomain(nearby: Set<PeerId>, typing: Set<PeerId> = emptySet()): ChatHeader {
    val peer = peerIdOf(peer_id)
    // M2: a peer is nearby (reachable) when its session is Established over a Ready link (ADR-029).
    return ChatHeader(
        ChatId(chat_id),
        ChatKind.Private(peer?.shortCode().orEmpty()),
        nearby = peer != null && peer in nearby,
        typing = peer != null && peer in typing,
        muted = muted == 1L,
        peer =
            peer?.let {
                peerOf(
                    it.toDomain(),
                    nickname,
                    avatar_seed,
                    last_seen,
                    known = user_wrote == 1L,
                    blocked = blocked,
                    verified = verified,
                )
            },
    )
}

/**
 * [hasRoom], for so many more bytes, is asked only about a photo or a file that is not whole. [moving]: the files whose
 * bytes come or go now.
 */
internal fun MessagesBetween.toDomain(
    showRead: Boolean,
    moving: Set<MessageId>,
    hasRoom: (Long) -> Boolean,
): ChatMessage {
    val isMine = mine == true
    return ChatMessage(
        key = MessageKey(message_id.toHex()),
        text = body,
        mine = isMine,
        status = if (isMine) status.toDeliveryStatus(showRead) else null,
        at = Instant.fromEpochMilliseconds(sort_key),
        replyTo =
            reply_to?.let { id ->
                QuotedMessage(
                    MessageKey(id.toHex()),
                    text = reply_body,
                    mine = reply_mine.takeIf { reply_body != null },
                    photo = reply_photo,
                    file = reply_file,
                )
            },
        voice = voice(),
        needsUpdate = media_mime != null && voice() == null && photo_width == null,
        edited = edited_at != null,
        photo = photo(isMine, hasRoom),
        file = file(isMine, moving, hasRoom),
    )
}

private fun MessagesBetween.file(mine: Boolean, moving: Set<MessageId>, hasRoom: (Long) -> Boolean): MessageFile? {
    val size = file_size ?: return null
    val here = minOf(size, (file_next ?: 0) * (file_chunk ?: 0))
    val state =
        when (file_state) {
            FileRowState.OFFERED -> FileState.Offered
            FileRowState.COMPLETE -> FileState.Complete
            FileRowState.CANCELLED -> FileState.Cancelled
            FileRowState.EXPIRED -> FileState.Expired
            FileRowState.BROKEN -> FileState.Broken
            FileRowState.REMOVED -> FileState.Removed
            else ->
                when {
                    MessageId.of(message_id) in moving -> FileState.Transferring
                    !mine && !hasRoom(size - here) -> FileState.NoSpace
                    else -> FileState.WaitingNearby
                }
        }
    return MessageFile(
        name = file_name ?: return null,
        size = size,
        state = state,
        bytesHere =
            when (state) {
                FileState.Complete -> size
                FileState.Removed -> 0
                else -> here
            },
        // The rule of FileDao.accept.
        canAskAgain = !mine && file_withdrawn == 0L && (state == FileState.Cancelled || state == FileState.Broken),
    )
}

private fun MessagesBetween.photo(mine: Boolean, hasRoom: (Long) -> Boolean): MessagePhoto? =
    MessagePhoto(
        width = photo_width?.toInt() ?: return null,
        height = photo_height?.toInt() ?: return null,
        blurhash = photo_blurhash ?: return null,
        state =
            when (media_state) {
                MediaState.COMPLETE -> PhotoState.Complete
                MediaState.BROKEN -> PhotoState.Broken
                MediaState.REMOVED -> PhotoState.Removed
                else -> if (hasRoom(0)) PhotoState.Receiving else PhotoState.NoSpace
            },
        partsHere = media_arrived.toInt(),
        parts = media_parts?.toInt() ?: return null,
        album = photoAlbum(photo_album, photo_index, photo_count),
        covered = !mine && user_wrote != 1L,
    )

/** Null for a photo alone. The id is random and only compared. */
internal fun photoAlbum(id: Long?, index: Long?, count: Long?): PhotoAlbum? =
    if (id == null || index == null || count == null) null else PhotoAlbum(id.toString(), index.toInt(), count.toInt())

/** The mime of a voice note this build plays (InnerPayload.VOICE_MIME). */
private const val PLAYABLE_VOICE_MIME = "audio/opus"

/** A voice note this build can play; any other content in parts (a later kind, a later codec) is null. */
/** A voice note this build plays: the voice mime in a codec it knows. */
private fun playableVoice(mime: String?, codec: Long?): Boolean =
    mime == PLAYABLE_VOICE_MIME && codec?.let { VoiceCodec.of(it.toInt()) } == VoiceCodec.OpusFrames

private fun MessagesBetween.voice(): MessageVoice? {
    if (!playableVoice(media_mime, media_codec)) return null
    val duration = media_duration_ms ?: return null
    val parts = media_parts ?: return null
    return MessageVoice(
        duration = duration.milliseconds,
        waveform = media_waveform?.map { it.toInt() and 0xFF }.orEmpty(),
        state =
            when (media_state) {
                MediaState.COMPLETE -> VoiceState.Complete
                MediaState.BROKEN -> VoiceState.Broken
                MediaState.REMOVED -> VoiceState.Removed
                else -> VoiceState.Receiving
            },
        partsHere = media_arrived.toInt(),
        parts = parts.toInt(),
    )
}

/** The rows of one message, already in the order chosen (reactionsBetween). */
internal fun List<ReactionsBetween>.toDomain(): MessageReactions =
    MessageReactions(
        peer = filter { !it.mine }.map { it.emoji },
        mine = filter { it.mine }.map { it.emoji },
        pending = filter { it.pending }.map { it.emoji }.toSet(),
    )

/** A key of this chat's messages (hex of the 16-byte id); null for anything else. */
internal fun MessageKey.toMessageId(): MessageId? = runCatching {
    value.hexToBytes()
}
    .getOrNull()
    ?.takeIf { it.size == MessageId.SIZE }
    ?.let(MessageId::of)

/** [showRead] false: read receipts are off here, so Read shows as Delivered. */
internal fun String.toDeliveryStatus(showRead: Boolean = true): DeliveryStatus =
    when (this) {
        MessageStatus.QUEUED -> DeliveryStatus.Queued
        MessageStatus.SENDING -> DeliveryStatus.Sending
        MessageStatus.SENT -> DeliveryStatus.Sent
        MessageStatus.DELIVERED -> DeliveryStatus.Delivered
        MessageStatus.READ -> if (showRead) DeliveryStatus.Read else DeliveryStatus.Delivered
        MessageStatus.FAILED -> DeliveryStatus.Failed
        else -> DeliveryStatus.Queued
    }
