package com.yet1other.bit.domain.identity

import com.yet1other.bit.domain.peer.model.Avatar

/**
 * This phone's identity as people see it (C1, C10). [fingerprint]: 8 groups of 4 hex digits (ADR-018); [colorIndex]:
 * the identity colour, first fingerprint byte mod 8, the same on every phone.
 */
data class MyIdentity(
    val nickname: String,
    val keys: IdentityKeysView,
    /** Always one that can be drawn: your choice, else the default of your key (ADR-055 §3). */
    val avatar: Avatar,
)
