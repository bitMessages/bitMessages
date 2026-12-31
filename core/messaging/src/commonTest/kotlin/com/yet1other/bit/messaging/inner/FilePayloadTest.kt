package com.yet1other.bit.messaging.inner

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.mesh.wire.Tlv
import com.yet1other.bit.messaging.inner.InnerPayload.FileAction
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.protocol.PeerCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** FILE_OFFER and its four events (ADR-049 §3). */
class FilePayloadTest {
    private fun id(n: Int) = MessageId.of(ByteArray(16) { n.toByte() })

    private fun offer(
        name: String = "report.pdf",
        size: Long = 1_000,
        chunk: Int = 1_024,
        caption: String? = null,
        replyTo: MessageId? = null,
    ) =
        InnerPayload.FileOffer(
            id(4),
            id(1),
            7,
            1_800_000_000_000,
            name,
            size,
            ByteArray(32) { 2 },
            ByteArray(32) { 3 },
            chunk,
            version = 9,
            caption,
            replyTo,
        )

    /** The fields of an offer by their type, for a sender that keeps to no rule. */
    private fun fields() =
        linkedMapOf(
            0x81 to ByteArray(16) { 1 },
            0x82 to byteArrayOf(0, 0, 0, 7),
            0x83 to 1_800_000_000_000.toBytes(),
            0x84 to "report.pdf".encodeToByteArray(),
            0x85 to 1_000L.toBytes(),
            0x86 to ByteArray(32) { 2 },
            0x87 to ByteArray(32) { 3 },
            0x88 to byteArrayOf(0x04, 0),
            0x89 to 9L.toBytes(),
            0x8A to ByteArray(16) { 4 },
        )

    private fun encoded(code: Int, fields: Map<Int, ByteArray>): ByteArray =
        byteArrayOf(code.toByte()) +
            Tlv.Writer().also { fields.forEach { (type, value) -> it.put(type, value) } }.toByteArray()

    private fun decoded(change: Pair<Int, ByteArray>) = InnerPayload.decode(encoded(0x20, fields() + change))

    private fun assertMalformed(what: String, bytes: ByteArray) {
        assertIs<Decoded.Malformed>(InnerPayload.decode(bytes), what)
    }

    @Test
    fun anOfferIsReadAsItWasWritten() {
        val offers =
            listOf(
                offer(),
                offer(caption = "read this", replyTo = id(2)),
                offer(name = "Отчёт 📄.pdf"),
                offer(size = FileLimits.MAX_BYTES, chunk = 512),
                offer(size = 1, chunk = 256),
            )
        for (sent in offers) assertEquals(Decoded.Ok(sent), InnerPayload.decode(InnerPayload.encode(sent)))
        assertEquals(
            encoded(0x20, fields()).toList(),
            InnerPayload.encode(offer()).toList(),
            "the layout of ADR-049, amendment 2",
        )
    }

    @Test
    fun aHostileNameIsCleanedAndOneOfWhichNothingIsLeftIsRefused() {
        val cleaned =
            mapOf(
                "../../etc/passwd" to "passwd",
                "C:\\Windows\\a.exe" to "a.exe",
                "a\u0000b\n.pdf" to "ab.pdf",
                "photo\u202Egpj.exe" to "photogpj.exe",
                "  a.pdf " to "a.pdf",
                "/" + "a".repeat(200) to "a".repeat(200),
            )
        for ((raw, name) in cleaned) {
            val offer = assertIs<Decoded.Ok<InnerPayload>>(decoded(0x84 to raw.encodeToByteArray()), raw).value
            assertEquals(name, assertIs<InnerPayload.FileOffer>(offer).name)
        }
        for (raw in listOf("", ".", "..", "a/..", "/", " ", "\u202E", "\n")) assertIs<Decoded.Malformed>(
            decoded(0x84 to raw.encodeToByteArray()),
            raw,
        )
        assertIs<Decoded.Malformed>(decoded(0x84 to byteArrayOf(0x61, 0xFF.toByte())), "not UTF-8")
        assertIs<Decoded.Malformed>(decoded(0x84 to ByteArray(256) { 0x61 }), "256 bytes")
        assertFailsWith<IllegalArgumentException> { offer(name = "a/b") }
    }

    @Test
    fun anOfferWithAWrongFieldIsRefused() {
        for ((type, value) in fields()) {
            assertMalformed("without 0x${type.toString(16)}", encoded(0x20, fields() - type))
            if (type == 0x84) continue
            assertIs<Decoded.Malformed>(decoded(type to value.copyOf(value.size - 1)), "a short 0x${type.toString(16)}")
            assertIs<Decoded.Malformed>(decoded(type to value.copyOf(value.size + 1)), "a long 0x${type.toString(16)}")
        }
        for (size in listOf(0, -1, FileLimits.MAX_BYTES + 1, Long.MAX_VALUE, Long.MIN_VALUE)) assertIs<
            Decoded.Malformed,
        >(
            decoded(0x85 to size.toBytes()),
            "size $size",
        )
        for (chunk in listOf(0, 128, 255, 257, 1_000, 1_025, 2_048, 16_384, 32_768)) {
            assertIs<Decoded.Malformed>(
                decoded(0x88 to byteArrayOf((chunk ushr 8).toByte(), chunk.toByte())),
                "chunks of $chunk",
            )
        }
        for (version in listOf(0L, -5L)) assertIs<Decoded.Malformed>(
            decoded(0x89 to version.toBytes()),
            "version $version",
        )
        assertIs<Decoded.Malformed>(decoded(0x0D to ByteArray(0)), "an empty caption")
        assertIs<Decoded.Malformed>(decoded(0x0D to ByteArray(1_025) { 0x61 }), "a long caption")
        assertIs<Decoded.Malformed>(decoded(0x05 to ByteArray(15)), "a short replyTo")
        assertIs<Decoded.Malformed>(decoded(0x06 to ByteArray(17)), "a long readUpTo")
        assertIs<Decoded.Malformed>(decoded(0x90 to ByteArray(1)), "a critical field nobody knows")
        assertIs<Decoded.Ok<InnerPayload>>(decoded(0x11 to ByteArray(1)), "an optional one is left out")
    }

    @Test
    fun aCutOfferNeverPasses() {
        val whole = InnerPayload.encode(offer(caption = "read this"))
        // The caption is the last field: without it the rest is an offer of its own.
        val withoutCaption = InnerPayload.encode(offer()).size
        for (size in 0 until whole.size) if (size != withoutCaption) assertMalformed("$size bytes", whole.copyOf(size))
    }

    private val actions =
        mapOf(
            0x21 to FileAction.Accept(0),
            0x22 to FileAction.Decline,
            0x24 to FileAction.Complete,
            0x25 to FileAction.Cancel(over = false),
        )

    @Test
    fun anEventIsReadAsItWasWritten() {
        for ((code, action) in
            actions + (0x21 to FileAction.Accept(Int.MAX_VALUE.toLong())) + (0x25 to FileAction.Cancel(over = true))) {
            val sent = InnerPayload.FileEvent(id(1), id(2), offer = 5, version = 6, action)
            val bytes = InnerPayload.encode(sent)
            assertEquals(code, bytes[0].toInt())
            assertEquals(Decoded.Ok(sent), InnerPayload.decode(bytes))
        }
        val reasons =
            (0..255).associateWith { reason ->
                val event = encoded(0x25, event() + (0x85 to byteArrayOf(reason.toByte())))
                assertIs<InnerPayload.FileEvent>(assertIs<Decoded.Ok<InnerPayload>>(InnerPayload.decode(event)).value)
                    .action
            }
        assertEquals(
            setOf(1),
            reasons.filterValues { it == FileAction.Cancel(over = true) }.keys,
            "a reason of a later build is the user's",
        )
    }

    private fun event() =
        linkedMapOf(
            0x81 to ByteArray(16) { 1 },
            0x82 to ByteArray(16) { 2 },
            0x83 to 6L.toBytes(),
            0x84 to 5L.toBytes(),
        )

    @Test
    fun anEventWithAWrongFieldIsRefused() {
        val more = mapOf(0x21 to ByteArray(4), 0x25 to ByteArray(1))
        for (code in actions.keys) {
            val all = event() + listOfNotNull(more[code]?.let { 0x85 to it })
            assertIs<Decoded.Ok<InnerPayload>>(InnerPayload.decode(encoded(code, all)))
            for ((type, value) in all) {
                assertMalformed("$code without $type", encoded(code, all - type))
                assertMalformed("$code with a short $type", encoded(code, all + (type to value.copyOf(value.size - 1))))
                assertMalformed("$code with a long $type", encoded(code, all + (type to value.copyOf(value.size + 1))))
            }
            if (code !in more) assertMalformed("$code with a chunk", encoded(code, all + (0x85 to ByteArray(4))))
        }
        assertMalformed("a chunk over Int", encoded(0x21, event() + (0x85 to byteArrayOf(-1, -1, -1, -1))))
        assertMalformed("0x23 is free", encoded(0x23, event()))
    }

    @Test
    fun allGoOnlyToAPeerWithFiles() {
        for (code in listOf(0x20, 0x21, 0x22, 0x24, 0x25)) assertEquals(
            PeerCapabilities.FILE,
            InnerPayload.featureOf(byteArrayOf(code.toByte())),
        )
        assertTrue(PeerCapabilities.SUPPORTED.has(PeerCapabilities.FILE), "this build takes files")
    }

    @Test
    fun noLogShowsTheNameTheCaptionOrTheKey() {
        val shown = offer(name = "secret.pdf", caption = "for you").toString()
        for (part in listOf("secret", "for you", "3, 3", "0303")) assertFalse(part in shown, shown)
    }
}
