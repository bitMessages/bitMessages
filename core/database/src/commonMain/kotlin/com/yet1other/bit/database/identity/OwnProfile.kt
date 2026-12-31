package com.yet1other.bit.database.identity

/**
 * What others learn of you from an announce. [avatarSeed]: your choice (ADR-055 §3); null = the default of your key.
 */
data class OwnProfile(val nickname: String, val avatarSeed: Int?)
