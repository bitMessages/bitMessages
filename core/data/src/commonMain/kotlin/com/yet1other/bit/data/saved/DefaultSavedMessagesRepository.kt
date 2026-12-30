package com.yet1other.bit.data.saved

import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.chat.photoAlbum
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.SavedMessages
import com.yet1other.bit.database.message.model.AlbumPlace
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.saved.EraseSavedOnWipe
import com.yet1other.bit.database.saved.SavedDao
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedFile
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.database.saved.model.NewSavedVoice
import com.yet1other.bit.database.saved.model.SavedEdit
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.audio.VoiceCodec
import com.yet1other.bit.domain.audio.VoiceFormat
import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.chat.ReactionEmoji
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.EditResult
import com.yet1other.bit.domain.chat.model.FileState
import com.yet1other.bit.domain.chat.model.MessageFile
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.MessagePhoto
import com.yet1other.bit.domain.chat.model.MessageReactions
import com.yet1other.bit.domain.chat.model.MessageVoice
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.chat.model.QuotedMessage
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.chat.model.VoiceState
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.domain.file.FileName
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.media.file.FileStore
import com.yet1other.bit.media.file.StoredFile
import com.yet1other.bit.messaging.photo.PhotoContent
import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

/**
 * Saved messages over the SAVED chat row (Saved.sq). Nothing here touches messaging: the rows never reach the mesh.
 * [DefaultChatRepository][com.yet1other.bit.data.chat.DefaultChatRepository] sends the Saved chat's header, messages,
 * notes and deletes here.
 */
@Inject
internal class DefaultSavedMessagesRepository(
    private val saved: SavedDao,
    private val settings: SettingDao,
    private val wall: WallClock,
    private val random: RandomBytes,
    private val files: FileStore,
) : SavedMessagesRepository, SavedRestore, SavedChat {

    override suspend fun chat(): ChatId = stored { ChatId(saved.ensureChat(wall.nowEpochMs())) }

    /**
     * Only reads, except on the first look of a new database: with no chat yet it makes one, and the row comes with
     * that write.
     */
    override val summary: Flow<SavedSummary>
        get() =
            saved
                .summary()
                .onEach { row -> if (row == null) saved.ensureChat(wall.nowEpochMs()) }
                .filterNotNull()
                .map { row ->
                    SavedSummary(
                        id = ChatId(row.chat_id),
                        lastText = row.last_body,
                        lastActivity = Instant.fromEpochMilliseconds(row.last_at ?: row.last_activity),
                        lastVoice = row.last_voice_ms?.milliseconds,
                        lastPhoto = row.last_photo,
                        lastFile = row.last_file,
                    )
                }
                .shown("read the Saved messages row")

    /** A blank or too long text is left out and the others are stored; false when any was left out. */
    override suspend fun save(items: List<SavedItem>): Boolean {
        val rows = rows(items)
        if (rows.isNotEmpty()) stored { saved.insert(rows) }
        return rows.size == items.size
    }

    override suspend fun restoreOnce(items: List<SavedItem>) = stored {
        saved.restoreOnce(rows(items), wall.nowEpochMs())
    }

    private fun rows(items: List<SavedItem>): List<NewSaved> {
        val now = wall.nowEpochMs()
        return items.mapNotNull { item ->
            MessageText.normalize(item.text)?.let { NewSaved(newId(), it, now, item.from) }
        }
    }

    /** A choice that cannot be read counts as erase (ADR-052, rule 1), until it can be read again. */
    override val eraseOnWipe: Flow<Boolean>
        get() =
            settings
                .value(EraseSavedOnWipe.KEY)
                .map { it != EraseSavedOnWipe.OFF }
                .shown("read a Saved messages setting") { emit(true) }

    override suspend fun setEraseOnWipe(erase: Boolean) = stored {
        settings.put(EraseSavedOnWipe.KEY, if (erase) EraseSavedOnWipe.ON else EraseSavedOnWipe.OFF)
    }

    override suspend fun isSaved(chat: ChatId): Boolean = saved.isSavedChat(chat.value)

    override fun header(chat: ChatId): ChatHeader = ChatHeader(chat, ChatKind.Saved, nearby = false)

    override fun messages(): Flow<List<ChatMessage>> =
        combine(saved.messages(), saved.reactions()) { rows, reactions ->
            val mine = reactions.groupBy({ it.message_id.toHex() }, { it.emoji })
            rows.map { row ->
                val message = row.toDomain()
                mine[message.key.value]?.let { message.copy(reactions = MessageReactions(emptyList(), it, emptySet())) }
                    ?: message
            }
        }

    /** A note to yourself: stored at once, never sent. */
    override suspend fun note(text: String, replyTo: MessageKey?): SendResult {
        val body = MessageText.normalize(text) ?: return SendResult.Invalid
        saved.insert(listOf(NewSaved(newId(), body, wall.nowEpochMs(), from = null, replyTo = replyTo?.toId())))
        return SendResult.Committed
    }

    /** A voice note to yourself: kept whole at once, never sent, no parts and no Outbox. */
    override suspend fun voice(voice: EncodedVoice, replyTo: MessageKey?): SendResult {
        if (!voice.fits()) return SendResult.Invalid
        val row = NewSaved(newId(), body = "", atMs = wall.nowEpochMs(), from = null, replyTo = replyTo?.toId())
        val waveform = ByteArray(voice.waveform.size) { voice.waveform[it].toByte() }
        val stored =
            saved.insertVoice(
                row,
                NewSavedVoice(VoiceFormat.CODEC.id.toLong(), voice.durationMs, waveform, voice.content),
            )
        return if (stored) SendResult.Committed else SendResult.Invalid
    }

    override suspend fun voiceContent(key: MessageKey): ByteArray? = key.toId()?.let { saved.voiceData(it) }

    override suspend fun photos(photos: List<Photo>, caption: String, replyTo: MessageKey?): SendResult {
        val text = PhotoContent.caption(caption) ?: return SendResult.Invalid
        if (!PhotoContent.isAlbum(photos)) return SendResult.Invalid
        val album = PhotoContent.albumId(photos.size, random)
        val now = wall.nowEpochMs()
        val rows = photos.mapIndexed { index, photo ->
            val first = index == 0
            NewSavedPhoto(
                NewSaved(
                    newId(),
                    if (first) text else "",
                    now,
                    from = null,
                    replyTo = replyTo?.toId().takeIf { first },
                ),
                NewPhoto(photo.width, photo.height, photo.blurhash, album?.let { AlbumPlace(it, index, photos.size) }),
                photo.jpeg,
            )
        }
        saved.insertPhotos(rows)
        return SendResult.Committed
    }

    override suspend fun photoContent(key: MessageKey): ByteArray? = key.toId()?.let { saved.photoData(it) }

    override suspend fun edit(key: MessageKey, text: String): EditResult {
        val id = key.toId() ?: return EditResult.Gone
        return when (saved.edit(id, MessageText.normalize(text), wall.nowEpochMs(), PhotoContent.caption(text))) {
            SavedEdit.Done -> EditResult.Done
            SavedEdit.Invalid -> EditResult.Invalid
            SavedEdit.NotAllowed -> EditResult.NotAllowed
            SavedEdit.NoSuchMessage -> EditResult.Gone
        }
    }

    override suspend fun setReactions(key: MessageKey, emoji: List<String>): SetReactionsResult {
        // The rules a private chat takes from its wire format.
        val valid =
            emoji.size <= MessageReactions.MAX_PER_PERSON &&
                emoji.distinct().size == emoji.size &&
                emoji.all(ReactionEmoji::isValid)
        if (!valid) return SetReactionsResult.Invalid
        val id = key.toId() ?: return SetReactionsResult.NoSuchMessage
        return if (saved.setReactions(id, emoji)) SetReactionsResult.Committed else SetReactionsResult.NoSuchMessage
    }

    /** How many of [keys] were Saved messages rows (now deleted). */
    override suspend fun delete(keys: List<MessageKey>): Int = saved.delete(keys.mapNotNull { it.toId() })

    override suspend fun file(path: String, name: String, caption: String, replyTo: MessageKey?): SendResult {
        val clean = FileName.clean(name) ?: return SendResult.Invalid
        val text = caption.trim()
        if (text.encodeToByteArray().size > FileLimits.MAX_CAPTION_BYTES) return SendResult.Invalid
        val kept = files.keep(path, FileLimits.MAX_BYTES)?.file ?: return SendResult.Invalid
        val row = NewSaved(newId(), text, wall.nowEpochMs(), from = null, replyTo = replyTo?.toId())
        try {
            saved.insertFile(NewSavedFile(row, clean, kept.size, kept.name, kept.key))
        } catch (e: Exception) {
            // Cancelled or refused by the disk: without a row nothing names the copy.
            withContext(NonCancellable) { if (saved.file(row.messageId) == null) files.delete(listOf(kept.name)) }
            throw e
        }
        return SendResult.Committed
    }

    override suspend fun openableFile(key: MessageKey): String? {
        val file = saved.file(key.toId() ?: return null) ?: return null
        // Removed from this phone, both are null.
        val stored = StoredFile(file.stored_name ?: return null, file.stored_key ?: return null, file.size)
        return files.copy(stored, file.name)
    }

    private fun newId(): ByteArray = random.next(ID_SIZE)

    private fun MessageKey.toId(): ByteArray? = runCatching {
        value.hexToBytes()
    }
        .getOrNull()
        ?.takeIf { it.size == ID_SIZE }

    private companion object {
        /** As every message id (16 B): an id is in one message table only (ADR-045). */
        const val ID_SIZE = 16
    }
}

/** What saved_voice takes: whole frames, 1 ms to 60 s, 1..64 bars of 0..255, at most [NewSavedVoice.MAX_BYTES]. */
private fun EncodedVoice.fits(): Boolean =
    content.size in 1..NewSavedVoice.MAX_BYTES &&
        durationMs in 1..VoiceFormat.MAX_MS &&
        waveform.size in 1..MAX_WAVEFORM &&
        waveform.all { it in 0..0xFF } &&
        wholeFrames(content)

/** Each frame is `length(1) ‖ frame` with a length of 1..255 and nothing left over (VoiceCodec.OpusFrames). */
private fun wholeFrames(content: ByteArray): Boolean {
    var at = 0
    while (at < content.size) {
        val length = content[at].toInt() and 0xFF
        if (length == 0) return false
        at += 1 + length
    }
    return at == content.size
}

/** The bars of a waveform, as the mesh's voice notes have them. */
private const val MAX_WAVEFORM = 64

/** A note in a codec this build knows; another one shows as a text row with no voice. */
private fun SavedMessages.voice(): MessageVoice? {
    val codec = voice_codec?.let { VoiceCodec.of(it.toInt()) } ?: return null
    if (codec != VoiceCodec.OpusFrames) return null
    val duration = voice_duration_ms ?: return null
    return MessageVoice(
        duration = duration.milliseconds,
        waveform = voice_waveform?.map { it.toInt() and 0xFF }.orEmpty(),
        state = if (content_removed) VoiceState.Removed else VoiceState.Complete,
        partsHere = if (content_removed) 0 else 1,
        parts = 1,
    )
}

/** Kept whole at once, until it is removed from this phone, and your own: never covered. */
private fun SavedMessages.photo(): MessagePhoto? =
    MessagePhoto(
        width = photo_width?.toInt() ?: return null,
        height = photo_height?.toInt() ?: return null,
        blurhash = photo_blurhash ?: return null,
        state = if (content_removed) PhotoState.Removed else PhotoState.Complete,
        partsHere = if (content_removed) 0 else 1,
        parts = 1,
        album = photoAlbum(photo_album, photo_index, photo_count),
    )

/** Whole from the start: nobody has to ask for it. */
private fun SavedMessages.file(): MessageFile? {
    val size = file_size ?: return null
    val name = file_name ?: return null
    return if (content_removed) MessageFile(name, size, FileState.Removed, bytesHere = 0)
    else MessageFile(name, size, FileState.Complete, bytesHere = size)
}

private fun SavedMessages.toDomain(): ChatMessage =
    ChatMessage(
        key = MessageKey(message_id.toHex()),
        text = body,
        mine = true,
        status = null,
        at = Instant.fromEpochMilliseconds(sort_key),
        replyTo =
            reply_to?.let { id ->
                QuotedMessage(
                    MessageKey(id.toHex()),
                    reply_body,
                    mine = (reply_from == null).takeIf { reply_body != null },
                    from = reply_from,
                    photo = reply_photo,
                    file = reply_file,
                )
            },
        forwardedFrom = forwarded_from,
        voice = voice(),
        photo = photo(),
        file = file(),
        edited = edited_at != null,
    )
