package com.yet1other.bit.database.chat

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.ChatById
import com.yet1other.bit.database.ChatSummaries
import com.yet1other.bit.database.block.PeerBlocked
import com.yet1other.bit.database.block.isBlocked
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Inject
internal class DefaultChatDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : ChatDao {

    override suspend fun ensurePrivateChat(peerId: ByteArray, nowMs: Long): Long =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                if (database.isBlocked(peerId))
                    return@transactionWithResult database.chatQueries.chatIdForPeer(peerId).awaitAsOneOrNull()
                        ?: throw PeerBlocked()
                database.chatQueries.insertPeer(peerId, nowMs)
                database.chatQueries.touchPeer(nowMs, peerId)
                database.chatQueries.insertPrivateChat(peerId, nowMs)
                database.chatQueries.chatIdForPeer(peerId).awaitAsOne()
            }
        }

    override suspend fun recordPeer(peer: ProvenPeer, nowMs: Long): Long? =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                database.chatQueries.insertPeer(peer.peerId, nowMs)
                database.chatQueries.touchPeer(nowMs, peer.peerId)
                database.chatQueries.setPeerKeys(peer.fingerprint, peer.noiseKey, peer.signingKey, peer.peerId)
                peer.capabilities?.let {
                    database.chatQueries.setCapabilities(it.toLong(), peer.peerId, peer.fingerprint)
                }
                database.verifiedQueries.endVerifiedOfOtherKeys(peer_id = peer.peerId, fingerprint = peer.fingerprint)
                if (!database.isBlocked(peer.peerId)) {
                    database.chatQueries.insertPrivateChat(peer.peerId, nowMs)
                    database.chatQueries.showOpenedChat(now = nowMs, peer_id = peer.peerId)
                }
                database.chatQueries.chatIdForPeer(peer.peerId).awaitAsOneOrNull()
            }
        }

    override suspend fun openPrivateChat(peerId: ByteArray, nowMs: Long): Long =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                database.chatQueries.insertPeerFromLive(peer_id = peerId, now = nowMs)
                database.chatQueries.insertOpenedChat(peerId)
                database.chatQueries.chatIdForPeer(peerId).awaitAsOne().also { database.chatQueries.touch(it) }
            }
        }

    override suspend fun markOpened(chatId: Long) =
        withContext(dispatchers.io) {
            database.transaction {
                database.chatQueries.touch(chatId)
                if (database.groupQueries.isUnseen(chatId).awaitAsOne()) database.groupQueries.seeInvitation(chatId)
            }
        }

    override fun chatSummaries(): Flow<List<ChatSummaries>> =
        database.chatQueries.chatSummaries(only_muted = 0).asFlow().mapToList(dispatchers.io)

    override fun mutedSummaries(): Flow<List<ChatSummaries>> =
        database.chatQueries.chatSummaries(only_muted = 1).asFlow().mapToList(dispatchers.io)

    override fun chat(chatId: Long): Flow<ChatById?> =
        database.chatQueries.chatById(chatId).asFlow().mapToOneOrNull(dispatchers.io)

    override suspend fun peerOf(chatId: Long): ByteArray? =
        withContext(dispatchers.io) {
            database.chatQueries.chatById(chatId).awaitAsOneOrNull()?.peer_id
        }

    override suspend fun peersUserWroteTo(): List<ByteArray> =
        withContext(dispatchers.io) {
            database.chatQueries.peersUserWroteTo().awaitAsList()
        }

    override suspend fun setPinned(chatIds: Collection<Long>, on: Boolean) {
        if (chatIds.isEmpty()) return
        withContext(dispatchers.io) { database.chatQueries.setPinned(on.toFlag(), chatIds) }
    }

    override suspend fun setArchived(chatIds: Collection<Long>, on: Boolean) {
        if (chatIds.isEmpty()) return
        withContext(dispatchers.io) { database.chatQueries.setArchived(on.toFlag(), chatIds) }
    }

    override suspend fun setMuted(chatIds: Collection<Long>, on: Boolean) {
        if (chatIds.isEmpty()) return
        withContext(dispatchers.io) { database.chatQueries.setMuted(on.toFlag(), chatIds) }
    }
}

private fun Boolean.toFlag(): Long = if (this) 1L else 0L
