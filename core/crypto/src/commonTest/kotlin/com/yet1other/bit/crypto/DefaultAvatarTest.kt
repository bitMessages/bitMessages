package com.yet1other.bit.crypto

import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultAvatarTest {
    /** The table of ADR-055 §3, a part of the protocol: written out, never computed. */
    @Test
    fun theVectorsOfTheAdr() {
        val vectors = mapOf(
            "0000000000000000" to 0x002E00,
            "3F2A9C1E77B0D45A" to 0x00220F,
            "FF2A123456789ABC" to 0x002C0F,
            "8000000000000000" to 0x001C08,
            "0102030405060708" to 0x001E01,
            "FFFFFFFFFFFFFFFF" to 0x00350F,
        )
        for ((peerId, seed) in vectors) {
            assertEquals(seed, DefaultAvatar.seed(peerId.toULong(16).toLong()), peerId)
        }
    }
}
