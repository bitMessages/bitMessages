package com.yet1other.bit.database.verify

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.KeysOf
import com.yet1other.bit.database.VerifiedPeers
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Inject
internal class DefaultVerifyDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : VerifyDao {
    private val rows
        get() = database.verifiedQueries

    override suspend fun verify(peerId: ByteArray, fingerprint: ByteArray, atMs: Long): Boolean =
        withContext(dispatchers.io) {
            rows.setVerified(at = atMs, peer_id = peerId, fingerprint = fingerprint) > 0
        }

    override suspend fun unverify(peerId: ByteArray) =
        withContext(dispatchers.io) {
            rows.clearVerified(peerId)
            Unit
        }

    override fun verified(): Flow<List<VerifiedPeers>> = rows.verifiedPeers().asFlow().mapToList(dispatchers.io)

    override suspend fun ids(): List<ByteArray> = withContext(dispatchers.io) { rows.verifiedIds().awaitAsList() }

    override fun keys(peerId: ByteArray): Flow<KeysOf?> = rows.keysOf(peerId).asFlow().mapToOneOrNull(dispatchers.io)
}
