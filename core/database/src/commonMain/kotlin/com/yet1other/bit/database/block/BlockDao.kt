package com.yet1other.bit.database.block

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.BlockedPeers
import com.yet1other.bit.database.file.FileRows
import com.yet1other.bit.database.file.model.FileRowState
import com.yet1other.bit.database.group.endInvitationsOf
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * What ended with a block: Outbox [entries] that delivery must drop, messages whose [files] must not move any more, and
 * [invitations], by chat, whose keys must go.
 */
class BlockEnds(
    val entries: List<ByteArray> = emptyList(),
    val files: List<ByteArray> = emptyList(),
    val invitations: List<Long> = emptyList(),
)

/** Whom this phone blocks (ADR-060). The transactions of the other DAOs ask the same table ([PeerBlocked]). */
interface BlockDao {
    /** The newest first, each with what is known of the peer now. Emits again after every write to a peer or a chat. */
    fun blocked(): Flow<List<BlockedPeers>>

    /** Emits again only when somebody is blocked or unblocked. */
    fun blockedIds(): Flow<List<ByteArray>>

    suspend fun ids(): List<ByteArray>

    /**
     * Blocks [peerId] and ends in the same transaction what is under way: own messages that wait fail, as when their
     * time is over; events for the peer are dropped, and the acks and the read mark it is owed; files stop; an open
     * invitation of theirs to a group ends as with Decline. Nothing tells the peer. One that is blocked already stays
     * as it is.
     */
    suspend fun block(peerId: ByteArray, nowMs: Long): BlockEnds

    /** Nothing that the block ended starts again. */
    suspend fun unblock(peerId: ByteArray)
}

@Inject
internal class DefaultBlockDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : BlockDao {
    private val rows
        get() = database.blockedQueries

    private val outbox
        get() = database.outboxQueries

    private val messages
        get() = database.messageQueries

    private val files
        get() = database.fileQueries

    override fun blocked(): Flow<List<BlockedPeers>> = rows.blockedPeers().asFlow().mapToList(dispatchers.io)

    override fun blockedIds(): Flow<List<ByteArray>> = rows.blockedIds().asFlow().mapToList(dispatchers.io)

    override suspend fun ids(): List<ByteArray> = withContext(dispatchers.io) { rows.blockedIds().awaitAsList() }

    override suspend fun block(peerId: ByteArray, nowMs: Long): BlockEnds =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                if (database.isBlocked(peerId)) return@transactionWithResult BlockEnds()
                rows.insertBlocked(peer_id = peerId, since = nowMs)
                val entries = rows.openEntriesTo(peerId).awaitAsList()
                for (entry in entries) if (entry.kind in EVENTS) drop(entry.message_id) else fail(entry.message_id)
                rows.deleteAcksTo(peerId)
                rows.dropReadMarkTo(peerId)
                BlockEnds(
                    entries.map { it.message_id },
                    rows.filesUnderWay(peerId).awaitAsList().onEach { stop(it) },
                    database.endInvitationsOf(peerId, nowMs),
                )
            }
        }

    private suspend fun drop(event: ByteArray) {
        outbox.markDone(event)
        messages.messageOfEdit(event).awaitAsOneOrNull()?.let { messages.editAcked(it) }
    }

    /**
     * The entry of a message, of a part of one or of a file's offer. EXPIRED, so that Send again finds it after an
     * unblock.
     */
    private suspend fun fail(entry: ByteArray) {
        val message =
            database.mediaQueries.ownMessageOfPart(entry).awaitAsOneOrNull()
                ?: files.messageOfOffer(entry).awaitAsOneOrNull()
                ?: entry
        outbox.markExpired(entry)
        messages.setFailed(message)
    }

    private suspend fun stop(messageId: ByteArray) {
        val file = files.fileOf(messageId).awaitAsOneOrNull() ?: return
        val own = file.sender == null
        files.setFileState(
            state = FileRowState.CANCELLED,
            // The peer's offer stands: it can be asked for again after an unblock.
            withdrawn = if (own) 1 else 0,
            next_chunk = 0,
            stored_name = file.stored_name.takeIf { own },
            stored_key = file.stored_key.takeIf { own },
            kept_since = null,
            message_id = messageId,
        )
        files.setWanted(wanted = 0, message_id = messageId)
    }

    override suspend fun unblock(peerId: ByteArray) =
        withContext(dispatchers.io) {
            rows.deleteBlocked(peerId)
            Unit
        }

    private companion object {
        /** The Outbox kinds that are about a message, not one. */
        val EVENTS = setOf("REACTION", "DELETE", "EDIT", "GROUP_ANSWER", FileRows.KIND_FILE_EVENT)
    }
}
