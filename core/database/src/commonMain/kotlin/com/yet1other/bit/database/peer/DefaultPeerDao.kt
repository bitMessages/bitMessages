package com.yet1other.bit.database.peer

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.MAX_BOUND_IDS
import com.yet1other.bit.database.PeersByIds
import com.yet1other.bit.database.People
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Inject
internal class DefaultPeerDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : PeerDao {

    override fun peer(peerId: ByteArray): Flow<PeersByIds?> = peers(listOf(peerId)).map { it.firstOrNull() }

    override fun peers(peerIds: Collection<ByteArray>): Flow<List<PeersByIds>> {
        if (peerIds.isEmpty()) return flowOf(emptyList())
        val parts =
            peerIds.chunked(MAX_BOUND_IDS).map { ids ->
                database.peerQueries.peersByIds(ids).asFlow().mapToList(dispatchers.io)
            }
        return parts.singleOrNull() ?: combine(parts) { rows -> rows.flatMap { it } }
    }

    override fun people(): Flow<List<People>> = database.peerQueries.people().asFlow().mapToList(dispatchers.io)

    override fun ids(): Flow<List<ByteArray>> = database.peerQueries.peerIds().asFlow().mapToList(dispatchers.io)

    override suspend fun setAnnounced(announced: AnnouncedPeer): AnnounceWrite =
        write(announced) {
            database.peerQueries.setAnnounced(
                nickname = announced.nickname,
                avatar_seed = announced.avatarSeed?.toLong(),
                announce_seq = announced.sequence,
                peer_id = announced.peerId,
                fingerprint = announced.fingerprint,
            )
        }

    override suspend fun setSeen(announced: AnnouncedPeer, seenAtMs: Long): AnnounceWrite =
        write(announced) {
            database.peerQueries.setSeen(
                nickname = announced.nickname,
                avatar_seed = announced.avatarSeed?.toLong(),
                announce_seq = announced.sequence,
                seen_at = seenAtMs,
                peer_id = announced.peerId,
                fingerprint = announced.fingerprint,
            )
        }

    override suspend fun deleteUntouched(seenBeforeMs: Long, stays: (PeersByIds) -> Boolean): Int =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val gone =
                    database.peerQueries
                        .untouchedPeers(seenBeforeMs)
                        .awaitAsList()
                        .chunked(MAX_BOUND_IDS)
                        .flatMap { database.peerQueries.peersByIds(it).awaitAsList() }
                        .filterNot(stays)
                for (peer in gone) {
                    database.peerQueries.deleteChatOfPeer(peer.peer_id)
                    database.peerQueries.deletePeer(peer.peer_id)
                }
                gone.size
            }
        }

    /** One transaction, so the reason of a refusal is the one of that moment. */
    private suspend fun write(announced: AnnouncedPeer, update: suspend () -> Long): AnnounceWrite =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                if (update() > 0) return@transactionWithResult AnnounceWrite.Written
                when (database.peerQueries.sameKey(announced.fingerprint, announced.peerId).awaitAsOneOrNull()) {
                    null -> AnnounceWrite.NoRow
                    false -> AnnounceWrite.OtherKey
                    true -> AnnounceWrite.OldSequence
                }
            }
        }
}
