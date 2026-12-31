package com.yet1other.bit.transport

/**
 * [link] reached [phase] at [atMs] (the app's `MonotonicClock`, read when it happened). No device or peer identifiers
 * (architecture §9.2). AdvertisementSeen has the id of the link it led to.
 */
data class LinkUpEvent(val link: LinkId, val phase: LinkUpPhase, val role: LinkRole, val atMs: Long)
