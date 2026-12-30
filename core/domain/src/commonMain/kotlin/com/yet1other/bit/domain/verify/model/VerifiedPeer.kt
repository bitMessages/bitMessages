package com.yet1other.bit.domain.verify.model

import com.yet1other.bit.domain.peer.model.Peer
import kotlin.time.Instant

data class VerifiedPeer(val peer: Peer, val since: Instant)
