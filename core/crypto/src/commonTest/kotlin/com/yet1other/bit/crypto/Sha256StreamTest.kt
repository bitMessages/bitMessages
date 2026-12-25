package com.yet1other.bit.crypto

import kotlin.test.Test
import kotlin.test.assertContentEquals

class Sha256StreamTest {
    @Test
    fun thePiecesGiveTheHashOfTheWhole() {
        val data = ByteArray(100_000) { (it * 7).toByte() }
        for (piece in listOf(1_000, 16_384, 99_999, 100_000)) {
            val stream = Sha256Stream()
            data.indices.step(piece).forEach { stream.update(data.copyOfRange(it, minOf(it + piece, data.size))) }
            assertContentEquals(Sha256.hash(data), stream.digest(), "$piece")
        }
        assertContentEquals(Sha256.hash(ByteArray(0)), Sha256Stream().digest())
    }
}
