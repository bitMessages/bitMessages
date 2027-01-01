package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TalkCipherTest {
    private val a = PeerId(1)
    private val b = PeerId(2)
    private val plain = ByteArray(TalkFrame.PLAIN_SIZE) { it.toByte() }

    private fun key(fill: Int) = ByteArray(32) { fill.toByte() }

    private val anna = TalkCipher(7, a, b, ownKey = key(1), theirKey = key(2))
    private val ben = TalkCipher(7, b, a, ownKey = key(2), theirKey = key(1))

    @Test
    fun eachOpensWhatTheOtherSealedAndOnlyOnce() {
        val frame = assertNotNull(anna.seal(plain))
        assertEquals(0, frame.seq)
        assertContentEquals(plain, ben.open(frame))
        assertNull(ben.open(frame), "the same one again")
        assertNull(anna.open(frame), "sent back to who said it")
        assertEquals(1, anna.seal(plain)?.seq)
        assertContentEquals(plain, anna.open(assertNotNull(ben.seal(plain))))
    }

    @Test
    fun aChangedFrameIsRefusedAndTheRealOneStillCounts() {
        val frame = assertNotNull(anna.seal(plain))
        val sealed = frame.sealed.copyOf().also { it[5] = (it[5] + 1).toByte() }
        assertNull(ben.open(TalkFrame(7, frame.seq, sealed)))
        assertNull(ben.open(TalkFrame(8, frame.seq, frame.sealed)), "another call")
        assertNull(ben.open(TalkFrame(7, 900_000, frame.sealed)), "another number")
        assertNull(TalkCipher(7, b, PeerId(3), key(2), key(1)).open(frame), "another speaker")
        assertContentEquals(plain, ben.open(frame), "the window did not move for the false ones")
    }

    @Test
    fun framesInAnotherOrderOpenWithinTheWindow() {
        val frames = List(70) { assertNotNull(anna.seal(plain)) }
        assertNotNull(ben.open(frames[69]))
        assertNotNull(ben.open(frames[6]), "63 behind")
        assertNull(ben.open(frames[5]), "64 behind")
        assertNull(ben.open(frames[6]))
        assertNotNull(ben.open(frames[68]))
    }

    @Test
    fun theKeysAreGoneAfterTheEnd() {
        val own = key(1)
        val their = key(2)
        val cipher = TalkCipher(7, a, b, own, their)
        cipher.close()
        assertTrue((own + their).all { it == 0.toByte() })
        assertNull(cipher.seal(plain))
        assertNull(cipher.open(assertNotNull(ben.seal(plain))))
    }
}
