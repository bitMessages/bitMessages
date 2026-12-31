package com.yet1other.bit.messaging.verify

import com.yet1other.bit.messaging.inner.InnerPayload.OneTimeValue
import com.yet1other.bit.transport.PeerId

/** This phone scanned the code of [peer] and waits for its user. */
internal data class Scan(val id: Long, val peer: PeerId, val value: OneTimeValue, val until: Long)
