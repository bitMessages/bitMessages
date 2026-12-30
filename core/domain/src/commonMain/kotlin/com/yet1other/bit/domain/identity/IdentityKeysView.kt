package com.yet1other.bit.domain.identity

import com.yet1other.bit.domain.peer.model.Avatar

/**
 * What the keys show: fingerprint, colour and [defaultAvatar], the one everybody sees until you choose another (ADR-055
 * §3).
 */
data class IdentityKeysView(
    val fingerprint: String,
    val colorIndex: Int,
    val defaultAvatar: Avatar,
)
