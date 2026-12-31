package com.yet1other.bit.domain.identity

sealed interface IdentityState {
    data object Loading : IdentityState

    /** No identity yet (or onboarding not finished): show C1. */
    data object NeedsOnboarding : IdentityState

    data class Ready(val identity: MyIdentity) : IdentityState

    /** The device was not unlocked since boot: keys are not readable now (architecture §3.8). */
    data object Locked : IdentityState

    data object Failed : IdentityState
}
