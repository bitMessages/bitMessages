package com.yet1other.bit.database.identity

import kotlinx.coroutines.flow.Flow

/**
 * The `identity` row: written once by onboarding with the nickname (C1). ADR-005: a new identity is created only if
 * both the vault and this table are empty.
 */
interface IdentityDao {
    suspend fun exists(): Boolean

    /** Null before onboarding finished. A write of both fields is one emission. */
    fun own(): Flow<OwnProfile?>

    /**
     * Writes the row with both fields, so nobody sees the nickname without the avatar. [avatarSeed] as for
     * [setAvatarSeed]; null: nothing chosen.
     */
    suspend fun create(nickname: String, avatarSeed: Int?, nowMs: Long)

    suspend fun setNickname(nickname: String)

    /**
     * [seed]: 3 bytes, else it throws: the announce could not carry it. False when there is no row yet: nothing was
     * written.
     */
    suspend fun setAvatarSeed(seed: Int): Boolean
}
