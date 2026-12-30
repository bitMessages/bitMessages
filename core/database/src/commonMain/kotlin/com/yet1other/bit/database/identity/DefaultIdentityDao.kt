package com.yet1other.bit.database.identity

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Inject
internal class DefaultIdentityDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : IdentityDao {
    override suspend fun exists(): Boolean =
        withContext(dispatchers.io) {
            database.identityQueries.count().awaitAsOne() > 0
        }

    override fun own(): Flow<OwnProfile?> =
        database.identityQueries.own().asFlow().mapToOneOrNull(dispatchers.io).map { row ->
            row?.nickname?.let { OwnProfile(it, row.avatar_seed?.toInt()) }
        }

    override suspend fun create(nickname: String, avatarSeed: Int?, nowMs: Long) {
        avatarSeed?.let(::requireSeed)
        withContext(dispatchers.io) { database.identityQueries.insert(nickname, nowMs, avatarSeed?.toLong()) }
    }

    override suspend fun setNickname(nickname: String) =
        withContext(dispatchers.io) {
            database.identityQueries.setNickname(nickname)
            Unit
        }

    override suspend fun setAvatarSeed(seed: Int): Boolean {
        requireSeed(seed)
        return withContext(dispatchers.io) { database.identityQueries.setAvatarSeed(seed.toLong()) > 0 }
    }

    private fun requireSeed(seed: Int) = require(seed in 0..MAX_SEED) { "an avatar seed is 3 bytes" }

    private companion object {
        const val MAX_SEED = 0xFFFFFF
    }
}
