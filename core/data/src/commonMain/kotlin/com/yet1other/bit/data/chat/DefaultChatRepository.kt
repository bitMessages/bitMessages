package com.yet1other.bit.data.chat

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.group.GroupChat
import com.yet1other.bit.data.live.LiveChat
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.data.peer.toTransport
import com.yet1other.bit.data.saved.SavedChat
import com.yet1other.bit.data.storage.now
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.ChatSummaries
import com.yet1other.bit.database.chat.ChatDao
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult as DomainDeleteMessagesResult
import com.yet1other.bit.domain.chat.model.EditResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult as DomainSetReactionsResult
import com.yet1other.bit.domain.peer.model.PeerId as DomainPeerId
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.model.DeleteMessagesResult
import com.yet1other.bit.messaging.model.EditTextResult
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.SendFileResult
import com.yet1other.bit.messaging.model.SendPhotosResult
import com.yet1other.bit.messaging.model.SendTextResult
import com.yet1other.bit.messaging.model.SendVoiceResult
import com.yet1other.bit.messaging.model.SetReactionsResult
import com.yet1other.bit.messaging.model.VoiceNote
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.KeyVault
import com.yet1other.bit.vault.KeyVaultResult
import dev.zacsweers.metro.Inject
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Read receipts and the typing indicator work both ways ([SettingsRepository]): off, this phone sends none and its own
 * messages show Delivered instead of Read, or the header shows no typing. The Saved messages chat goes to [saved]: its
 * rows never reach messaging. The Live area goes to [live], and what it has no function for is refused here (ADR-044
 * §12), whatever a screen offers. A group goes to [groups] in the same way (ADR-061).
 *
 * The rows are read again after every write to a chat, a message or a peer, so only a changed list or header is passed
 * on, and it is mapped on the default dispatcher: a store collects on the main thread.
 */
@Inject
internal class DefaultChatRepository(
    private val chats: ChatDao,
    private val messages: MessageDao,
    private val messaging: Messaging,
    private val settings: SettingsRepository,
    private val saved: SavedChat,
    private val live: LiveChat,
    private val groups: GroupChat,
    private val vault: KeyVault,
    private val dispatchers: AppDispatchers,
    private val wall: WallClock,
) : ChatRepository {

    override fun chats(): Flow<List<ChatSummary>> = rows(chats.chatSummaries(), groups.chats()).shown("read the chats")

    /**
     * Saved messages and the Live area cannot be muted ([setMuted]); a group is in [GroupChat.chats] with or without a
     * message.
     */
    override fun mutedChats(): Flow<List<ChatSummary>> =
        rows(chats.mutedSummaries(), groups.chats().map { all -> all.filter { it.muted } })
            .shown("read the muted chats")

    private fun rows(private: Flow<List<ChatSummaries>>, groups: Flow<List<ChatSummary>>): Flow<List<ChatSummary>> =
        combine(private, groups, messaging.nearby, settings.readReceipts) { rows, groups, nearby, showRead ->
                // Both come sorted. The newer chat first when two were active in the same moment, as in the queries.
                (rows.map { it.toDomain(nearby, showRead) } + groups).sortedWith(
                    compareByDescending<ChatSummary> { it.lastActivity }.thenByDescending { it.id.value },
                )
            }
            .distinctUntilChanged()
            .flowOn(dispatchers.default)

    override fun chat(id: ChatId): Flow<ChatHeader?> = flow {
        if (saved.isSaved(id)) {
            emit(saved.header(id))
            return@flow
        }
        if (live.isLive(id)) {
            emitAll(live.header(id))
            return@flow
        }
        if (groups.isGroup(id)) {
            emitAll(groups.header(id))
            return@flow
        }
        emitAll(
            combine(chats.chat(id.value), messaging.nearby, messaging.typing, settings.typingIndicator) {
                    row,
                    nearby,
                    typing,
                    on ->
                    row?.toDomain(nearby, if (on) typing else emptySet())
                }
                .distinctUntilChanged()
                .flowOn(dispatchers.default),
        )
    }
        .shown("read a chat")

    /**
     * Also null while the keys cannot be read: then this phone cannot tell whether [peer] is you, nor send anything.
     */
    override suspend fun privateChat(peer: DomainPeerId): ChatId? = stored {
        val own = (vault.identity() as? KeyVaultResult.Present)?.value ?: return@stored null
        val id = peer.toTransport()
        if (id == PeerId.of(own.peerId)) return@stored null
        ChatId(chats.openPrivateChat(id.toBytes(), wall.nowEpochMs()))
    }

    override suspend fun markOpened(chat: ChatId) = stored { chats.markOpened(chat.value) }

    /** Saved messages keep no such times; with read receipts off the read time is not shown, as Read is not. */
    override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = stored {
        if (saved.isSaved(chat)) return@stored null
        if (live.isLive(chat)) return@stored live.messageDetails(key)
        if (groups.isGroup(chat)) return@stored groups.messageDetails(chat, key)
        val id =
            runCatching { key.value.hexToBytes() }.getOrNull()?.takeIf { it.size == MessageId.SIZE }
                ?: return@stored null
        val row = messages.details(chat.value, id) ?: return@stored null
        val showRead = settings.readReceipts.now()
        MessageDetails(
            sentAt = Instant.fromEpochMilliseconds(row.sent_at),
            receivedAt = row.received_at?.let(Instant::fromEpochMilliseconds),
            deliveredAt = row.delivered_at?.let(Instant::fromEpochMilliseconds),
            readAt = row.read_at?.takeIf { showRead }?.let(Instant::fromEpochMilliseconds),
            hops = row.hops?.toInt(),
            editedAt = row.edited_at?.let(Instant::fromEpochMilliseconds),
            editWaiting = row.edit_waiting,
        )
    }

    override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): DomainSetReactionsResult =
        stored {
            if (saved.isSaved(chat)) return@stored saved.setReactions(key, emoji)
            // Until reactions have a packet of their own there (ADR-046, ADR-061).
            if (isPublicOrGroup(chat)) return@stored DomainSetReactionsResult.Invalid
            val id = key.toMessageId()?.takeIf { it.isIn(chat) } ?: return@stored DomainSetReactionsResult.NoSuchMessage
            when (messaging.setReactions(id, emoji)) {
                is SetReactionsResult.Committed -> DomainSetReactionsResult.Committed
                SetReactionsResult.Unchanged -> DomainSetReactionsResult.Unchanged
                SetReactionsResult.NoSuchMessage -> DomainSetReactionsResult.NoSuchMessage
                SetReactionsResult.Invalid -> DomainSetReactionsResult.Invalid
            }
        }

    /**
     * A note is edited here at any time, a private text goes to messaging; the Live area and groups have no edits
     * (ADR-048 §5).
     */
    override suspend fun editText(chat: ChatId, key: MessageKey, text: String): EditResult = stored {
        if (saved.isSaved(chat)) return@stored saved.edit(key, text)
        if (isPublicOrGroup(chat)) return@stored EditResult.NotAllowed
        val id = key.toMessageId() ?: return@stored EditResult.Gone
        when (messaging.editText(chat.value, id, text)) {
            EditTextResult.Done -> EditResult.Done
            EditTextResult.Invalid -> EditResult.Invalid
            EditTextResult.NotAllowed -> EditResult.NotAllowed
            EditTextResult.NoSuchMessage -> EditResult.Gone
        }
    }

    /**
     * A Saved chat's rows are deleted here and only on this phone; a private chat's delete goes to messaging. The Live
     * area deletes nothing: others keep what was public. A group deletes on this phone only.
     */
    override suspend fun deleteMessages(
        chat: ChatId,
        keys: List<MessageKey>,
        forEveryone: Boolean,
    ): DomainDeleteMessagesResult = stored {
        if (saved.isSaved(chat)) return@stored DomainDeleteMessagesResult.Committed(saved.delete(keys.distinct()))
        if (live.isLive(chat)) return@stored DomainDeleteMessagesResult.Committed(0)
        if (groups.isGroup(chat)) {
            return@stored if (forEveryone) DomainDeleteMessagesResult.NotOwn
            else DomainDeleteMessagesResult.Committed(groups.delete(chat, keys.distinct()))
        }
        val ids = keys.distinct().mapNotNull { it.toMessageId() }.filter { it.isIn(chat) }
        if (ids.isEmpty()) return@stored DomainDeleteMessagesResult.Committed(0)
        when (val result = messaging.deleteMessages(ids, forEveryone)) {
            is DeleteMessagesResult.Committed -> DomainDeleteMessagesResult.Committed(result.deleted)
            DeleteMessagesResult.NotOwn -> DomainDeleteMessagesResult.NotOwn
        }
    }

    /**
     * Messaging finds a message by id alone, so a key of another chat stops here. A message never changes its chat, so
     * the answer still holds when messaging writes.
     */
    private suspend fun MessageId.isIn(chat: ChatId): Boolean = messages.details(chat.value, toBytes()) != null

    /**
     * Off: a start already sent still gets its stop. Saved messages has nobody to tell, the Live area and a group are
     * not told.
     */
    override suspend fun setTyping(chat: ChatId, typing: Boolean) = stored {
        if (!isPrivate(chat)) return@stored
        messaging.setTyping(chat.value, typing && settings.typingIndicator.now())
    }

    // Saved messages and the Live row take no flags: the queries change private chats and groups only.
    override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = stored {
        this.chats.setPinned(chats.map { it.value }, on)
    }

    override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = stored {
        this.chats.setArchived(chats.map { it.value }, on)
    }

    override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = stored {
        this.chats.setMuted(chats.map { it.value }, on)
    }

    /** In Saved messages the text is a note: stored at once, never sent. In the Live area it is a broadcast. */
    override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult = stored {
        if (saved.isSaved(chat)) return@stored saved.note(text, replyTo)
        if (live.isLive(chat)) return@stored live.sendText(text, replyTo)
        if (groups.isGroup(chat)) return@stored groups.sendText(chat, text, replyTo)
        when (messaging.sendText(chat.value, text, replyTo?.toMessageId())) {
            is SendTextResult.Committed -> SendResult.Committed
            SendTextResult.Invalid -> SendResult.Invalid
            SendTextResult.NoSuchChat -> SendResult.NoSuchChat
            SendTextResult.Blocked -> SendResult.NotAllowed
        }
    }

    /**
     * In Saved messages the note is kept on this phone (ADR-052 amendment 1); the Live area takes no voice (ADR-044
     * §12), nor does a group yet.
     */
    override suspend fun sendVoice(chat: ChatId, voice: EncodedVoice, replyTo: MessageKey?): SendResult = stored {
        if (saved.isSaved(chat)) return@stored saved.voice(voice, replyTo)
        if (isPublicOrGroup(chat)) return@stored SendResult.NotAllowed
        val note = VoiceNote(voice.content, voice.durationMs, voice.waveform)
        when (messaging.sendVoice(chat.value, note, replyTo?.toMessageId())) {
            is SendVoiceResult.Committed -> SendResult.Committed
            SendVoiceResult.Invalid -> SendResult.Invalid
            SendVoiceResult.NoSuchChat -> SendResult.NoSuchChat
            SendVoiceResult.Blocked -> SendResult.NotAllowed
        }
    }

    override suspend fun voiceContent(chat: ChatId, key: MessageKey): ByteArray? = stored {
        if (saved.isSaved(chat)) return@stored saved.voiceContent(key)
        if (isPublicOrGroup(chat)) return@stored null
        val id = key.toMessageId()?.toBytes() ?: return@stored null
        if (messages.details(chat.value, id) == null) return@stored null
        messages.mediaArrived(id)
    }

    /** In Saved messages the photos are kept on this phone; the Live area takes none (ADR-049 §6). */
    override suspend fun sendPhotos(
        chat: ChatId,
        photos: List<Photo>,
        caption: String,
        replyTo: MessageKey?,
    ): SendResult = stored {
        if (saved.isSaved(chat)) return@stored saved.photos(photos, caption, replyTo)
        if (isPublicOrGroup(chat)) return@stored SendResult.NotAllowed
        when (messaging.sendPhotos(chat.value, photos, caption, replyTo?.toMessageId())) {
            is SendPhotosResult.Committed -> SendResult.Committed
            SendPhotosResult.Invalid -> SendResult.Invalid
            SendPhotosResult.NoSuchChat -> SendResult.NoSuchChat
            SendPhotosResult.Blocked -> SendResult.NotAllowed
        }
    }

    /** Every COMPLETE one was checked: a peer's with its last part, an own one before it was stored. */
    override suspend fun photoContent(chat: ChatId, key: MessageKey): ByteArray? = stored {
        if (saved.isSaved(chat)) return@stored saved.photoContent(key)
        if (isPublicOrGroup(chat)) return@stored null
        val id = key.toMessageId()?.toBytes() ?: return@stored null
        if (messages.details(chat.value, id) == null || messages.media(id)?.width == null) return@stored null
        messages.mediaContent(id)
    }

    /** In Saved messages the file is kept on this phone; the Live area takes none (ADR-049 §6). */
    override suspend fun sendFile(
        chat: ChatId,
        path: String,
        name: String,
        caption: String,
        replyTo: MessageKey?,
    ): SendResult = stored {
        if (saved.isSaved(chat)) return@stored saved.file(path, name, caption, replyTo)
        if (isPublicOrGroup(chat)) return@stored SendResult.NotAllowed
        when (messaging.sendFile(chat.value, path, name, caption, replyTo?.toMessageId())) {
            is SendFileResult.Committed -> SendResult.Committed
            SendFileResult.Invalid -> SendResult.Invalid
            SendFileResult.NoSuchChat -> SendResult.NoSuchChat
            SendFileResult.Blocked -> SendResult.NotAllowed
        }
    }

    override suspend fun acceptFile(chat: ChatId, key: MessageKey) = stored {
        if (isPrivate(chat)) key.toMessageId()?.let { messaging.acceptFile(chat.value, it) }
        Unit
    }

    override suspend fun cancelFile(chat: ChatId, key: MessageKey) = stored {
        if (isPrivate(chat)) key.toMessageId()?.let { messaging.cancelFile(chat.value, it) }
        Unit
    }

    override suspend fun openableFile(chat: ChatId, key: MessageKey): String? = stored {
        if (saved.isSaved(chat)) return@stored saved.openableFile(key)
        if (isPublicOrGroup(chat)) return@stored null
        messaging.openableFile(chat.value, key.toMessageId() ?: return@stored null)
    }

    private suspend fun isPublicOrGroup(chat: ChatId) = live.isLive(chat) || groups.isGroup(chat)

    private suspend fun isPrivate(chat: ChatId) = !saved.isSaved(chat) && !isPublicOrGroup(chat)

    /** Only the Live area keeps such messages: a private one waits in the Outbox, a note is never sent. */
    override suspend fun sendAgain(chat: ChatId, key: MessageKey): SendResult = stored {
        if (live.isLive(chat)) live.sendAgain(key) else SendResult.NotAllowed
    }
}
