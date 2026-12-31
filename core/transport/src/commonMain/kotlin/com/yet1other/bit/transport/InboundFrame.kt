package com.yet1other.bit.transport

/** One whole link frame from a Ready link. */
class InboundFrame(val link: LinkId, val channel: Channel, val bytes: ByteArray)
