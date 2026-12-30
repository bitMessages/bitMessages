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

/**
 * What an announce says of its sender (ADR-055 §4). [fingerprint]: the whole one, 32 bytes; the peer id is its
 * first 8. [avatarSeed]: 3 bytes as received, unchecked.
 */
class AnnouncedPeer(val fingerprint: ByteArray, val nickname: String, val avatarSeed: Int?, val sequence: Long) {
    init {
        require(fingerprint.size == 32) { "the whole fingerprint" }
    }

    val peerId: ByteArray
        get() = fingerprint.copyOf(8)
}

/** What became of an announce that should be stored. All but [Written] changed nothing. */
enum class AnnounceWrite {
    Written,

    /** The row holds a newer announce. */
    OldSequence,

    /** The row belongs to another key with the same peer id. */
    OtherKey,
    NoRow,
}

/** What the app shows of a peer: the `peer` rows (ADR-055). `ChatDao.recordPeer` and `ensurePrivateChat` make them. */
interface PeerDao {
    /** Null while there is no row. Emits again after every write to a peer or a chat, also when this row stayed. */
    fun peer(peerId: ByteArray): Flow<PeersByIds?>

    /** The rows there are of [peerIds] (distinct, any number), in no order. Emits as [peer] does. */
    fun peers(peerIds: Collection<ByteArray>): Flow<List<PeersByIds>>

    /** The peers this phone had a session with, each with its private chat, in no order. Emits as [peer] does. */
    fun people(): Flow<List<People>>

    /** The peers that have a row. Emits as [peer] does. */
    fun ids(): Flow<List<ByteArray>>

    /**
     * Stores the nickname, the avatar and the sequence of an announce newer than the stored one, and the fingerprint
     * when the row has none yet. It never makes a row.
     */
    suspend fun setAnnounced(announced: AnnouncedPeer): AnnounceWrite

    /**
     * The peer was heard at [seenAtMs], with [announced] as its newest announce: stores both, also when the stored one
     * is equal. `last_seen` never goes back. It never makes a row.
     */
    suspend fun setSeen(announced: AnnouncedPeer, seenAtMs: Long): AnnounceWrite

    /**
     * Deletes the peers last seen before [seenBeforeMs] whose private chat nobody touched, with that chat, except those
     * that [stays] keeps. All in one transaction, so none of them can change in between. Returns how many went.
     */
    suspend fun deleteUntouched(seenBeforeMs: Long, stays: (PeersByIds) -> Boolean): Int
}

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
