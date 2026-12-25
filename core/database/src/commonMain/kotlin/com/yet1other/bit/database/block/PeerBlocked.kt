package com.yet1other.bit.database.block

import app.cash.sqldelight.async.coroutines.awaitAsOne
import com.yet1other.bit.database.AppDatabase

/**
 * Thrown by a transaction that would store something of a blocked peer, or queue something for one (ADR-060): it is rolled back, so nothing is
 * stored and no ack is owed. No refusal of the database: trying again changes nothing.
 */
class PeerBlocked : Exception("the peer is blocked")

/** Inside the transaction it decides for: a block made a moment ago counts. */
internal suspend fun AppDatabase.isBlocked(peerId: ByteArray): Boolean = blockedQueries.isBlocked(peerId).awaitAsOne()

internal suspend fun AppDatabase.refuseBlocked(peerId: ByteArray) {
    if (isBlocked(peerId)) throw PeerBlocked()
}
