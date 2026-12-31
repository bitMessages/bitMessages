package com.yet1other.bit.database.block

import com.yet1other.bit.database.BlockedPeers
import kotlinx.coroutines.flow.Flow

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
