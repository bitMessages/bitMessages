package com.yet1other.bit.database.assistant

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** One line of the assistant chat (Assistant.sq). [outcome] null = complete. */
data class AssistantRow(
    val id: Long,
    val mine: Boolean,
    val body: String,
    val model: String?,
    val tool: String?,
    val outcome: String?,
    val newChat: Boolean,
    val createdAtMs: Long,
)

/** The `assistant_message` table: the assistant chat, only on this phone (ADR-050). */
interface AssistantDao {
    /** Oldest first; emits again after every change. */
    fun messages(): Flow<List<AssistantRow>>

    suspend fun message(id: Long): AssistantRow?

    /** The new row's id. */
    suspend fun insert(
        mine: Boolean,
        body: String,
        model: String?,
        tool: String?,
        outcome: String?,
        newChat: Boolean,
        createdAtMs: Long,
    ): Long

    suspend fun clear()
}

@Inject
internal class DefaultAssistantDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : AssistantDao {

    private val queries get() = database.assistantQueries

    override fun messages(): Flow<List<AssistantRow>> =
        queries.assistantMessages(::row).asFlow().mapToList(dispatchers.io)

    override suspend fun message(id: Long): AssistantRow? = withContext(dispatchers.io) {
        queries.assistantMessageById(id, ::row).awaitAsOneOrNull()
    }

    override suspend fun insert(
        mine: Boolean,
        body: String,
        model: String?,
        tool: String?,
        outcome: String?,
        newChat: Boolean,
        createdAtMs: Long,
    ): Long = withContext(dispatchers.io) {
        database.transactionWithResult {
            queries.insertAssistantMessage(
                mine = if (mine) 1 else 0,
                body = body,
                model = model,
                tool = tool,
                outcome = outcome,
                new_chat = if (newChat) 1 else 0,
                created_at = createdAtMs,
            )
            queries.lastAssistantMessageId().awaitAsOne()
        }
    }

    override suspend fun clear() = withContext(dispatchers.io) {
        queries.clearAssistantMessages()
        Unit
    }

    private fun row(
        id: Long,
        mine: Long,
        body: String,
        model: String?,
        tool: String?,
        outcome: String?,
        newChat: Long,
        createdAt: Long,
    ) = AssistantRow(id, mine == 1L, body, model, tool, outcome, newChat == 1L, createdAt)
}
