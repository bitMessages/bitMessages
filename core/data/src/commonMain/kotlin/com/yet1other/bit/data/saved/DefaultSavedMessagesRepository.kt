package com.yet1other.bit.data.saved

import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.SavedMessages
import com.yet1other.bit.database.saved.EraseSavedOnWipe
import com.yet1other.bit.database.saved.NewSaved
import com.yet1other.bit.database.saved.NewSavedVoice
import com.yet1other.bit.database.saved.SavedDao
import com.yet1other.bit.database.saved.SavedEdit
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.audio.VoiceCodec
import com.yet1other.bit.domain.audio.VoiceFormat
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.EditResult
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.MessageReactions
import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.chat.MessageVoice
import com.yet1other.bit.domain.chat.QuotedMessage
import com.yet1other.bit.domain.chat.ReactionEmoji
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import com.yet1other.bit.domain.chat.VoiceState
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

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
) : SavedMessagesRepository, SavedRestore, SavedChat {

    override suspend fun chat(): ChatId = stored { ChatId(saved.ensureChat(wall.nowEpochMs())) }

    /** Only reads, except on the first look of a new database: with no chat yet it makes one, and the row comes with that write. */
    override val summary: Flow<SavedSummary>
        get() = saved.summary()
            .onEach { row -> if (row == null) saved.ensureChat(wall.nowEpochMs()) }
            .filterNotNull()
            .map { row ->
                SavedSummary(
                    id = ChatId(row.chat_id),
                    lastText = row.last_body,
                    lastActivity = Instant.fromEpochMilliseconds(row.last_at ?: row.last_activity),
                    lastVoice = row.last_voice_ms?.milliseconds,
                )
            }
            .shown("read the Saved messages row")

    /** A blank or too long text is left out and the others are stored; false when any was left out. */
    override suspend fun save(items: List<SavedItem>): Boolean {
        val rows = rows(items)
        if (rows.isNotEmpty()) stored { saved.insert(rows) }
        return rows.size == items.size
    }

    override suspend fun restoreOnce(items: List<SavedItem>) = stored { saved.restoreOnce(rows(items), wall.nowEpochMs()) }

    private fun rows(items: List<SavedItem>): List<NewSaved> {
        val now = wall.nowEpochMs()
        return items.mapNotNull { item -> MessageText.normalize(item.text)?.let { NewSaved(newId(), it, now, item.from) } }
    }

    /** A choice that cannot be read counts as erase (ADR-052, rule 1), until it can be read again. */
    override val eraseOnWipe: Flow<Boolean>
        get() = settings.value(EraseSavedOnWipe.KEY).map { it != EraseSavedOnWipe.OFF }
            .shown("read a Saved messages setting") { emit(true) }

    override suspend fun setEraseOnWipe(erase: Boolean) =
        stored { settings.put(EraseSavedOnWipe.KEY, if (erase) EraseSavedOnWipe.ON else EraseSavedOnWipe.OFF) }

    override suspend fun isSaved(chat: ChatId): Boolean = saved.isSavedChat(chat.value)

    override fun header(chat: ChatId): ChatHeader = ChatHeader(chat, ChatKind.Saved, nearby = false)

    override fun messages(): Flow<List<ChatMessage>> = combine(saved.messages(), saved.reactions()) { rows, reactions ->
        val mine = reactions.groupBy({ it.message_id.toHex() }, { it.emoji })
        rows.map { row ->
            val message = row.toDomain()
            mine[message.key.value]?.let { message.copy(reactions = MessageReactions(emptyList(), it, emptySet())) } ?: message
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
        val stored = saved.insertVoice(row, NewSavedVoice(VoiceFormat.CODEC.id.toLong(), voice.durationMs, waveform, voice.content))
        return if (stored) SendResult.Committed else SendResult.Invalid
    }

    override suspend fun voiceContent(key: MessageKey): ByteArray? = key.toId()?.let { saved.voiceData(it) }

    override suspend fun edit(key: MessageKey, text: String): EditResult {
        val body = MessageText.normalize(text) ?: return EditResult.Invalid
        val id = key.toId() ?: return EditResult.Gone
        return when (saved.edit(id, body, wall.nowEpochMs())) {
            SavedEdit.Done -> EditResult.Done
            SavedEdit.NotAllowed -> EditResult.NotAllowed
            SavedEdit.NoSuchMessage -> EditResult.Gone
        }
    }

    override suspend fun setReactions(key: MessageKey, emoji: List<String>): SetReactionsResult {
        // The rules a private chat takes from its wire format.
        val valid = emoji.size <= MessageReactions.MAX_PER_PERSON && emoji.distinct().size == emoji.size && emoji.all(ReactionEmoji::isValid)
        if (!valid) return SetReactionsResult.Invalid
        val id = key.toId() ?: return SetReactionsResult.NoSuchMessage
        return if (saved.setReactions(id, emoji)) SetReactionsResult.Committed else SetReactionsResult.NoSuchMessage
    }

    /** How many of [keys] were Saved messages rows (now deleted). */
    override suspend fun delete(keys: List<MessageKey>): Int =
        saved.delete(keys.mapNotNull { it.toId() })

    private fun newId(): ByteArray = random.next(ID_SIZE)

    private fun MessageKey.toId(): ByteArray? = runCatching { value.hexToBytes() }.getOrNull()?.takeIf { it.size == ID_SIZE }

    private companion object {
        /** As every message id (16 B): an id is in one message table only (ADR-045). */
        const val ID_SIZE = 16
    }
}

/** What saved_voice takes: whole frames, 1 ms to 60 s, 1..64 bars of 0..255, at most [NewSavedVoice.MAX_BYTES]. */
private fun EncodedVoice.fits(): Boolean =
    content.size in 1..NewSavedVoice.MAX_BYTES && durationMs in 1..VoiceFormat.MAX_MS &&
        waveform.size in 1..MAX_WAVEFORM && waveform.all { it in 0..0xFF } && wholeFrames(content)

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
        state = VoiceState.Complete,
        partsHere = 1,
        parts = 1,
    )
}

private fun SavedMessages.toDomain(): ChatMessage = ChatMessage(
    key = MessageKey(message_id.toHex()),
    text = body,
    mine = true,
    status = null,
    at = Instant.fromEpochMilliseconds(sort_key),
    replyTo = reply_to?.let { id ->
        QuotedMessage(MessageKey(id.toHex()), reply_body, mine = (reply_from == null).takeIf { reply_body != null }, from = reply_from)
    },
    forwardedFrom = forwarded_from,
    voice = voice(),
    edited = edited_at != null,
)
