package com.yet1other.bit.transport

/** The neighbor on [link] asks for the ANNOUNCE of [peerId] (control frame ANNOUNCE_REQUEST, ADR-033 §7). */
data class AnnounceRequest(val link: LinkId, val peerId: PeerId)
