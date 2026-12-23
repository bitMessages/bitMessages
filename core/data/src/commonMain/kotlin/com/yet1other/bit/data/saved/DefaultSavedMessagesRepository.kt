package com.yet1other.bit.data.saved

import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.SavedMessages
import com.yet1other.bit.database.saved.EraseSavedOnWipe
import com.yet1other.bit.database.saved.NewSaved
import com.yet1other.bit.database.saved.SavedDao
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.MessageReactions
import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.chat.QuotedMessage
import com.yet1other.bit.domain.chat.ReactionEmoji
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.database.failure.readAgain
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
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

    override suspend fun chat(): ChatId = ChatId(saved.ensureChat(wall.nowEpochMs()))

    override val summary: Flow<SavedSummary> = flow {
        saved.ensureChat(wall.nowEpochMs())
        emitAll(
            saved.summary().filterNotNull().map { row ->
                SavedSummary(
                    id = ChatId(row.chat_id),
                    lastText = row.last_body,
                    lastActivity = Instant.fromEpochMilliseconds(row.last_at ?: row.last_activity),
                )
            },
        )
        // It makes the chat's row first, and the lists that show it are read as long as the app is open.
    }.readAgain("make the Saved messages chat")

    /** A blank or too long text is left out and the others are stored; false when any was left out. */
    override suspend fun save(items: List<SavedItem>): Boolean {
        val rows = rows(items)
        if (rows.isNotEmpty()) saved.insert(rows)
        return rows.size == items.size
    }

    override suspend fun restoreOnce(items: List<SavedItem>) = saved.restoreOnce(rows(items), wall.nowEpochMs())

    private fun rows(items: List<SavedItem>): List<NewSaved> {
        val now = wall.nowEpochMs()
        return items.mapNotNull { item -> MessageText.normalize(item.text)?.let { NewSaved(newId(), it, now, item.from) } }
    }

    override val eraseOnWipe: Flow<Boolean> get() = settings.value(EraseSavedOnWipe.KEY).map { it != EraseSavedOnWipe.OFF }

    override suspend fun setEraseOnWipe(erase: Boolean) =
        settings.put(EraseSavedOnWipe.KEY, if (erase) EraseSavedOnWipe.ON else EraseSavedOnWipe.OFF)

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
)
