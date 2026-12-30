package com.yet1other.bit.database.peer

/**
 * What an announce says of its sender (ADR-055 §4). [fingerprint]: the whole one, 32 bytes; the peer id is its
 * first 8. [avatarSeed]: 3 bytes as received, unchecked.
 */
class AnnouncedPeer(val fingerprint: ByteArray, val nickname: String, val avatarSeed: Int?, val sequence: Long) {
    init {
        require(fingerprint.size == 32) { "the whole fingerprint" }
    }

    val peerId: ByteArray
        get() = fingerprint.copyOf(8)
}
