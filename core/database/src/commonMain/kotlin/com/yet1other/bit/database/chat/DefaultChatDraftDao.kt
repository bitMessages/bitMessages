package com.yet1other.bit.database.chat

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.LeftIn
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Each write asks first: an UPDATE or DELETE of no row still makes every query of the table read again. */
@Inject
internal class DefaultChatDraftDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : ChatDraftDao {

    private val queries
        get() = database.chatDraftQueries

    override fun drafts(): Flow<Map<Long, StoredDraft>> =
        queries.drafts().asFlow().mapToList(dispatchers.io).map { rows ->
            rows
                .associate { it.chat_id to StoredDraft(it.body.orEmpty(), it.reply_to, it.written_at ?: 0) }
                .filterValues { !it.isEmpty }
        }

    override suspend fun draft(chatId: Long): StoredDraft? = withContext(dispatchers.io) { left(chatId)?.draft(chatId) }

    override suspend fun setDraft(chatId: Long, draft: StoredDraft?) =
        withContext(dispatchers.io) {
            database.transaction {
                val old = left(chatId)
                val new =
                    draft
                        ?.let { StoredDraft(it.body, it.replyTo.ifIn(chatId), it.writtenAtMs) }
                        ?.takeUnless { it.isEmpty }
                if (new == null) {
                    if (old?.body != null) store(chatId, null, old.place())
                    return@transaction
                }
                val before = old?.draft(chatId)
                if (before != null && before.body == new.body && before.replyTo.contentEquals(new.replyTo))
                    return@transaction
                store(chatId, new, old?.place())
                database.chatQueries.touch(chatId)
            }
        }

    override suspend fun place(chatId: Long): StoredPlace? =
        withContext(dispatchers.io) {
            left(chatId)?.place()?.takeIf { it.messageId.ifIn(chatId) != null }
        }

    override suspend fun setPlace(chatId: Long, place: StoredPlace?) =
        withContext(dispatchers.io) {
            database.transaction {
                val old = left(chatId)
                val before = old?.place()
                val new = place?.takeIf { it.messageId.ifIn(chatId) != null }
                if (before?.offset == new?.offset && before?.messageId.contentEquals(new?.messageId)) return@transaction
                store(chatId, old?.body?.let { StoredDraft(it, old.reply_to, old.written_at ?: 0) }, new)
            }
        }

    private suspend fun left(chatId: Long): LeftIn? = queries.leftIn(chatId).awaitAsOneOrNull()

    private suspend fun LeftIn.draft(chatId: Long): StoredDraft? =
        body?.let { StoredDraft(it, reply_to.ifIn(chatId), written_at ?: 0) }?.takeUnless { it.isEmpty }

    /** As stored: its message may be gone. */
    private fun LeftIn.place(): StoredPlace? = place?.let { StoredPlace(it, place_offset?.toInt() ?: 0) }

    private suspend fun ByteArray?.ifIn(chatId: Long): ByteArray? =
        this?.takeIf { queries.messagesOfChatWithId(message_id = it, chat_id = chatId).awaitAsOne() > 0 }

    private suspend fun store(chatId: Long, draft: StoredDraft?, place: StoredPlace?) {
        if (draft == null && place == null) {
            queries.deleteLeft(chatId)
        } else {
            queries.putLeft(
                body = draft?.body,
                reply_to = draft?.replyTo,
                written_at = draft?.writtenAtMs,
                place = place?.messageId,
                place_offset = place?.offset?.toLong(),
                chat_id = chatId,
            )
        }
    }
}
