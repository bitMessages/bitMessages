package com.yet1other.bit.data.live

/**
 * Who sent a Live packet, from their signed ANNOUNCE: [fingerprint] (16 B), the announced nickname and avatar (3 B).
 */
class LiveSender(val fingerprint: ByteArray, val nickname: String, val avatarSeed: Int? = null)
