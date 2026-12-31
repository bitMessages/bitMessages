package com.yet1other.bit.protocol

import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId

/**
 * [bound]: it came over the link of [SessionLayer.bound], with no hop between, and opened with the keys of the current
 * session. Only this says that the peer is near: [hops] can be changed by any phone on the way.
 */
class InboundPayload(
    val from: PeerId,
    val hops: Int,
    val ingress: LinkId,
    val inner: ByteArray,
    val bound: Boolean = false,
)
