package com.yet1other.bit.database.peer

import com.yet1other.bit.database.PeersByIds
import com.yet1other.bit.database.People
import kotlinx.coroutines.flow.Flow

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
