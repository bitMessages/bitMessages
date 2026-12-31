package com.yet1other.bit.domain.identity

import com.yet1other.bit.domain.peer.model.Avatar
import kotlinx.coroutines.flow.StateFlow

interface IdentityRepository {
    val state: StateFlow<IdentityState>

    /**
     * Makes the identity keys when the vault has none (onboarding only, ADR-005) and returns what they show, so step 4
     * can show the colour before the nickname is set. Null when the vault cannot be read or written.
     */
    suspend fun prepare(): IdentityKeysView?

    /**
     * Ends onboarding: stores the nickname and [avatar] in one write, so the first announce already has both; the mesh
     * starts once Bluetooth is allowed. [avatar] is null when nothing was chosen: the default of the key stays.
     */
    suspend fun finish(nickname: String, avatar: Avatar?): Boolean

    suspend fun rename(nickname: String): Boolean

    /**
     * Stores your avatar; the mesh announces it at once. False before onboarding ended: there is no identity to change.
     */
    suspend fun setAvatar(avatar: Avatar): Boolean
}
