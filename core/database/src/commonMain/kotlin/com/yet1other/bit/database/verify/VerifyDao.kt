package com.yet1other.bit.database.verify

import com.yet1other.bit.database.KeysOf
import com.yet1other.bit.database.VerifiedPeers
import kotlinx.coroutines.flow.Flow

/**
 * Whom the user verified (ADR-013). Read by `:core:data`; the writes belong to messaging, which knows how the user did
 * it.
 */
interface VerifyDao {
    /**
     * The user checked in person that [fingerprint], the whole one, is that of [peerId]; again: the time is the new
     * one. False, and nothing changed: no session proved these keys here, or the peer is blocked.
     */
    suspend fun verify(peerId: ByteArray, fingerprint: ByteArray, atMs: Long): Boolean

    suspend fun unverify(peerId: ByteArray)

    /** The newest first. Emits again after every write to a peer or a chat. */
    fun verified(): Flow<List<VerifiedPeers>>

    suspend fun ids(): List<ByteArray>

    /** The keys a session proved; null before the first one. Emits as [verified] does. */
    fun keys(peerId: ByteArray): Flow<KeysOf?>
}
