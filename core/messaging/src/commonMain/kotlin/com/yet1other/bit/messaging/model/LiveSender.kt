package com.yet1other.bit.messaging.model

import com.yet1other.bit.transport.PeerId

/**
 * From the sender's signed ANNOUNCE: [fingerprint] is the 16 bytes people see (ADR-018), [avatarSeed] the 3 bytes of
 * their avatar, unchecked, or null when the announce names none (ADR-055 §4).
 */
class LiveSender(val peer: PeerId, val fingerprint: ByteArray, val nickname: String, val avatarSeed: Int?)
