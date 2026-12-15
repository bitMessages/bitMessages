package com.yet1other.bit.crypto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class TransportCipherDestroyTest {
    @Test
    fun aDestroyedCipherOpensNothingAndSealsNothing() {
        val a = ByteArray(32) { 1 }
        val b = ByteArray(32) { 2 }
        val sender = TransportCipher(TransportKeys(send = a, receive = b))
        val receiver = TransportCipher(TransportKeys(send = b, receive = a))
        val first = sender.seal(byteArrayOf(7))
        val second = sender.seal(byteArrayOf(8))
        assertIs<OpenResult.Ok>(receiver.open(first))
        receiver.destroy()
        assertEquals(OpenResult.Invalid, receiver.open(second))
        assertFailsWith<IllegalStateException> { receiver.seal(byteArrayOf(9)) }
    }
}
