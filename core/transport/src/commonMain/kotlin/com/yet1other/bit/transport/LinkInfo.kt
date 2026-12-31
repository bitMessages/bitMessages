package com.yet1other.bit.transport

/** A Ready link (architecture §2.1). [neighborHint] comes from LINK_HELLO and is not authenticated in M1. */
data class LinkInfo(
    val id: LinkId,
    val role: LinkRole,
    val bearer: Bearer,
    val neighborHint: PeerId,
    val maxSegment: Int,
    /** There from the first moment, and the same for as long as [id] lives. Null only in test doubles. */
    val nonces: LinkNonces? = null,
)
