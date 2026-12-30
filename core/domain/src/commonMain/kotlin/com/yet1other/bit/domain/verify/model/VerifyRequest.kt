package com.yet1other.bit.domain.verify.model

import com.yet1other.bit.domain.peer.model.Peer

/** [fingerprint]: theirs, 8 groups of 4 hex. */
class VerifyRequest(val id: Long, val peer: Peer, val fingerprint: List<String>, val checkCode: CheckCode)
