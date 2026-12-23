package com.yet1other.bit.domain.identity

import com.yet1other.bit.domain.peer.Avatar
import kotlinx.coroutines.flow.StateFlow

/**
 * This phone's identity as people see it (C1, C10). [fingerprint]: 8 groups of 4 hex digits (ADR-018);
 * [colorIndex]: the identity colour, first fingerprint byte mod 8, the same on every phone.
 */
data class MyIdentity(
    val nickname: String,
    val keys: IdentityKeysView,
    /** Always one that can be drawn: your choice, else the default of your key (ADR-055 §3). */
    val avatar: Avatar,
)

/**
 * What the keys show: fingerprint, colour, the QR text (a fingerprint placeholder until M5 verification) and
 * [defaultAvatar], the one everybody sees until you choose another (ADR-055 §3).
 */
data class IdentityKeysView(
    val fingerprint: String,
    val colorIndex: Int,
    val qrText: String,
    val defaultAvatar: Avatar,
)

sealed interface IdentityState {
    data object Loading : IdentityState

    /** No identity yet (or onboarding not finished): show C1. */
    data object NeedsOnboarding : IdentityState
    data class Ready(val identity: MyIdentity) : IdentityState

    /** The device was not unlocked since boot: keys are not readable now (architecture §3.8). */
    data object Locked : IdentityState
    data object Failed : IdentityState
}

interface IdentityRepository {
    val state: StateFlow<IdentityState>

    /**
     * Makes the identity keys when the vault has none (onboarding only, ADR-005) and returns what they show, so
     * step 4 can show the colour before the nickname is set. Null when the vault cannot be read or written.
     */
    suspend fun prepare(): IdentityKeysView?

    /**
     * Ends onboarding: stores the nickname and [avatar] in one write, so the first announce already has both; the mesh
     * starts once Bluetooth is allowed. [avatar] is null when nothing was chosen: the default of the key stays.
     */
    suspend fun finish(nickname: String, avatar: Avatar?): Boolean

    suspend fun rename(nickname: String): Boolean

    /** Stores your avatar; the mesh announces it at once. False before onboarding ended: there is no identity to change. */
    suspend fun setAvatar(avatar: Avatar): Boolean
}
