package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.wire.PacketCodec

private val LABEL = PacketCodec.SIGNATURE_LABEL

internal fun hasPacketLabel(bytes: ByteArray): Boolean =
    bytes.size > LABEL.size && LABEL.indices.all { bytes[it] == LABEL[it] }
