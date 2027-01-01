package com.yet1other.bit.mesh.wire

import kotlin.jvm.JvmInline

/**
 * A packet type byte (architecture §5.5). Open on purpose: unknown types decode fine and are dropped by the router
 * (§5.9), and a debug-only module may name its own type (raw mode, ADR-027).
 */
@JvmInline
value class PacketType(val code: Int) {
    init {
        require(code in 0..0xFF) { "packet type is one byte" }
    }

    companion object {
        val Announce = PacketType(0x01)
        val LiveMessage = PacketType(0x03)
        val TalkFrame = PacketType(0x05)
        val LiveVoice = PacketType(0x06)
        val GroupMessage = PacketType(0x20)
        val NoiseHandshake = PacketType(0x10)
        val NoiseTransport = PacketType(0x11)
        val Fragment = PacketType(0x30)
        val FileChunk = PacketType(0x40)
    }
}
