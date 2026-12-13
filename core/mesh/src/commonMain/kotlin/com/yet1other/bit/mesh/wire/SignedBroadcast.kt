package com.yet1other.bit.mesh.wire

/** A payload mesh sends as a signed broadcast (architecture §5.5): ANNOUNCE or LIVE_MESSAGE in M3 phase 1. */
sealed interface SignedBroadcast {
    val type: PacketType

    fun encode(): ByteArray
}
