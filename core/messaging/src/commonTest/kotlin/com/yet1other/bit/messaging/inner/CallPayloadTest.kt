package com.yet1other.bit.messaging.inner

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CallPayloadTest {
    private val key = ByteArray(32) { (it + 1).toByte() }
    private val k = "20" + key.toHex()
    private val talk = "81080102030405060708"
    private val talkId = 0x0102030405060708

    @Test
    fun everyPayloadMatchesItsGoldenBytesAndComesBack() {
        val golden =
            mapOf(
                CallPayload.Offer(talkId, key) to "0b${talk}82${k}830101",
                CallPayload.Answer(talkId, CallAnswer.Accepted, key) to "0c${talk}82010103$k",
                CallPayload.Answer(talkId, CallAnswer.Declined) to "0c${talk}820102",
                CallPayload.Answer(talkId, CallAnswer.Busy) to "0c${talk}820103",
                CallPayload.Answer(talkId, CallAnswer.Cannot) to "0c${talk}820104",
                CallPayload.End(talkId, CallEnd.Ended) to "0d${talk}820101",
                CallPayload.End(talkId, CallEnd.Lost) to "0d${talk}820103",
                CallPayload.End(talkId, CallEnd.AppLeft) to "0d${talk}820104",
                CallPayload.Answer(talkId, CallAnswer.Full) to "0c${talk}820105",
                CallPayload.Places(talkId, mapOf(0 to PeerId(1), 5 to PeerId(2))) to
                    "0f${talk}8212" + "000000000000000001" + "050000000000000002",
            )
        for ((payload, hex) in golden) {
            val bytes = InnerPayload.encode(payload)
            assertEquals(hex, bytes.toHex())
            val back = (InnerPayload.decode(bytes) as Decoded.Ok).value
            assertEquals(hex, InnerPayload.encode(back).toHex())
            assertEquals(PeerCapabilities.CALLS, InnerPayload.featureOf(bytes))
            for (size in 1 until bytes.size) assertIs<Decoded.Malformed>(
                InnerPayload.decode(bytes.copyOf(size)),
                "$hex cut to $size",
            )
            assertIs<Decoded.Malformed>(InnerPayload.decode(bytes + 0))
        }
    }

    @Test
    fun anOfferCanAskForACallOfAGroup() {
        val bytes = InnerPayload.encode(CallPayload.Offer(talkId, key, groupCall = 9))
        assertEquals("0b${talk}82${k}830101" + "84080000000000000009", bytes.toHex())
        assertEquals(9, ((InnerPayload.decode(bytes) as Decoded.Ok).value as CallPayload.Offer).groupCall)
        for (size in bytes.size - 9 until bytes.size) assertIs<Decoded.Malformed>(
            InnerPayload.decode(bytes.copyOf(size)),
        )
    }

    @Test
    fun aPlaceIsOfOnePersonAndThereAreSix() {
        fun places(people: String) =
            InnerPayload.decode(
                ("0f${talk}82" + (people.length / 2).toString(16).padStart(2, '0') + people).hexToBytes(),
            )
        assertIs<Decoded.Ok<InnerPayload>>(places("000000000000000001"))
        assertIs<Decoded.Malformed>(places("060000000000000001"), "a seventh place")
        assertIs<Decoded.Malformed>(places("800000000000000001"), "a place below the first")
        assertIs<Decoded.Malformed>(places("000000000000000001" + "000000000000000002"), "two in one place")
        assertIs<Decoded.Malformed>(places("000000000000000001" + "010000000000000001"), "one in two places")
        assertIs<Decoded.Malformed>(places("0000000000000000"), "half a person")
        assertFailsWith<IllegalArgumentException> { CallPayload.Places(talkId, mapOf(6 to PeerId(1))) }
    }

    @Test
    fun aKeyGoesWithAnAcceptedCallAndWithNoOther() {
        assertFailsWith<IllegalArgumentException> { CallPayload.Answer(talkId, CallAnswer.Accepted) }
        assertFailsWith<IllegalArgumentException> { CallPayload.Answer(talkId, CallAnswer.Busy, key) }

        val accepted = InnerPayload.encode(CallPayload.Answer(talkId, CallAnswer.Accepted, key))
        assertIs<Decoded.Malformed>(InnerPayload.decode(accepted.copyOf(accepted.size - 34)), "accepted without a key")
        accepted[13] = CallAnswer.Busy.code
        assertIs<Decoded.Malformed>(InnerPayload.decode(accepted), "busy with a key")
    }

    @Test
    fun whatALaterBuildSaysIsStillAnAnswerAndAnEnd() {
        val answer = InnerPayload.encode(CallPayload.Answer(talkId, CallAnswer.Busy)).also { it[it.lastIndex] = 99 }
        val end = InnerPayload.encode(CallPayload.End(talkId, CallEnd.Lost)).also { it[it.lastIndex] = 99 }

        assertEquals(
            CallAnswer.Cannot,
            ((InnerPayload.decode(answer) as Decoded.Ok).value as CallPayload.Answer).answer,
        )
        assertEquals(CallEnd.Ended, ((InnerPayload.decode(end) as Decoded.Ok).value as CallPayload.End).reason)
    }

    @Test
    fun theKeyStaysOutOfTheBuffersAndOfEveryText() {
        val offer = CallPayload.Offer(talkId, key)
        val bytes = InnerPayload.encode(offer)
        val (rest, found) = KeyInPayload.apart(bytes)

        assertContentEquals(key, found)
        assertFalse(key.toHex() in rest.toHex())
        assertTrue(key.toHex() in bytes.toHex(), "what came in is left as it was")
        assertFalse(key.toHex().take(8) in offer.toString())
        KeyInPayload.forget(bytes)
        assertTrue(bytes.all { it == 0.toByte() })
        assertNull(KeyInPayload.apart(InnerPayload.encode(CallPayload.End(talkId, CallEnd.Ended))).second)
    }
}
