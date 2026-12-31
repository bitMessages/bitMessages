package com.yet1other.bit.transport.frame

import com.yet1other.bit.transport.Channel

/** A frame put back together from segments. */
class Frame(val channel: Channel, val bytes: ByteArray)
