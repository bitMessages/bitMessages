package com.yet1other.bit.messaging.verify

import com.yet1other.bit.messaging.inner.InnerPayload.OneTimeValue
import com.yet1other.bit.transport.PeerId

/**
 * [peer] scanned our code and the user has not answered. [fingerprint]: the whole one, of the keys of its session then.
 */
internal data class Asked(
    val id: Long,
    val peer: PeerId,
    val value: OneTimeValue,
    val fingerprint: ByteArray,
    val until: Long,
    val storing: Boolean = false,
)
