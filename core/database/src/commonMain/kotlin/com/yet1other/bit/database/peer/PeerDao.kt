package com.yet1other.bit.database.peer

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.PeersByIds
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What an announce says of its sender (ADR-055 §4). [avatarSeed]: 3 bytes as received, unchecked. */
class AnnouncedPeer(val peerId: ByteArray, val nickname: String, val avatarSeed: Int?, val sequence: Long)

/** What the app shows of a peer: the `peer` rows (ADR-055). `ChatDao.recordPeer` and `ensurePrivateChat` make them. */
interface PeerDao {
    /** Null while there is no row. Emits again after every write to a peer or a chat, also when this row stayed. */
    fun peer(peerId: ByteArray): Flow<PeersByIds?>

    /** The rows there are of [peerIds] (distinct, any number), in no order. Emits as [peer] does. */
    fun peers(peerIds: Collection<ByteArray>): Flow<List<PeersByIds>>

    /**
     * Stores the nickname, the avatar and the sequence of an announce newer than the stored one. False when nothing was
     * written: an equal or an older sequence, or no row. It never makes a row.
     */
    suspend fun setAnnounced(announced: AnnouncedPeer): Boolean
}

@Inject
internal class DefaultPeerDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : PeerDao {

    override fun peer(peerId: ByteArray): Flow<PeersByIds?> = peers(listOf(peerId)).map { it.firstOrNull() }

    override fun peers(peerIds: Collection<ByteArray>): Flow<List<PeersByIds>> {
        if (peerIds.isEmpty()) return flowOf(emptyList())
        val parts = peerIds.chunked(MAX_BOUND_IDS).map { ids ->
            database.peerQueries.peersByIds(ids).asFlow().mapToList(dispatchers.io)
        }
        return parts.singleOrNull() ?: combine(parts) { rows -> rows.flatMap { it } }
    }

    override suspend fun setAnnounced(announced: AnnouncedPeer): Boolean = withContext(dispatchers.io) {
        database.peerQueries.setAnnounced(
            nickname = announced.nickname,
            avatar_seed = announced.avatarSeed?.toLong(),
            announce_seq = announced.sequence,
            peer_id = announced.peerId,
        ) > 0
    }

    private companion object {
        /** SQLite before 3.32 (Android 10 and 11) takes 999 bound values in one statement. */
        const val MAX_BOUND_IDS = 999
    }
}
