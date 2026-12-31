package com.yet1other.bit.mesh.wire

import kotlin.jvm.JvmInline

/** 8 random bytes per transmission attempt (architecture §5.7). Drives mesh dedup; never the message identity. */
@JvmInline value class PacketId(val value: Long)
