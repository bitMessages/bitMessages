package com.yet1other.bit.feature.live.mapper

import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.LiveAuthor
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.PeerKey
import com.yet1other.bit.feature.live.LiveComponent.LiveEvent
import com.yet1other.bit.feature.live.LiveComponent.Message
import com.yet1other.bit.feature.live.LiveComponent.Quote
import com.yet1other.bit.feature.live.store.ALEX
import com.yet1other.bit.feature.live.store.LiveStore
import com.yet1other.bit.feature.live.store.message
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class LiveStateMapperTest {

    private val otherAlex = LiveAuthor(PeerKey("a04e00"), "alex ", colorIndex = 1, fingerprintSuffix = "A04E")
    private val nino = LiveAuthor(PeerKey("5e1100"), "Nino", colorIndex = 3, fingerprintSuffix = "5E11")

    private fun State(vararg entries: LiveEntry, inArea: Int = 3, text: String = "", replyTo: String? = null) =
        LiveStore.State(inArea, entries.toList(), text, replyTo?.let(::MessageKey))

    private fun LiveStore.State.messages() = toModel(TimeZone.UTC).messages

    @Test
    fun aPeerMessageIsIncomingAndYoursOutgoing() {
        val at = Instant.parse("2026-12-11T14:12:00Z")
        val state = State(
            LiveEntry.Message(MessageKey("a"), at, ALEX, "power bank?", replyTo = null),
            LiveEntry.Message(MessageKey("b"), at, author = null, text = "tent 4", replyTo = null),
        )

        val (incoming, outgoing) = state.messages()

        assertIs<Message.Incoming>(incoming)
        assertEquals("Alex", incoming.author.nickname)
        assertEquals("A", incoming.author.initial)
        assertEquals(6, incoming.author.colorIndex)
        assertFalse(incoming.author.verified, "verified comes with M5")
        assertEquals("14:12", incoming.time)
        assertEquals(Message.Outgoing(MessageKey("b"), "tent 4", "14:12", quote = null), outgoing)
    }

    @Test
    fun theSuffixShowsOnlyWhenTwoPeersShareTheNickname() {
        val alone = State(message("a"), message("b", nino)).messages()
        assertTrue(alone.filterIsInstance<Message.Incoming>().all { it.author.fingerprintSuffix == null })

        val shared = State(message("a"), message("b", nino), message("c", otherAlex)).messages()
            .filterIsInstance<Message.Incoming>()
        assertEquals(listOf("#B71C", null, "#A04E"), shared.map { it.author.fingerprintSuffix })
    }

    @Test
    fun aJoinedLineCountsForTheSuffix() {
        val state = State(LiveEntry.Joined(MessageKey("j"), Instant.fromEpochMilliseconds(0), otherAlex), message("a"))

        val messages = state.messages()

        assertEquals(Message.Event(MessageKey("j"), LiveEvent.Joined("alex ")), messages[0])
        assertEquals("#B71C", (messages[1] as Message.Incoming).author.fingerprintSuffix)
    }

    @Test
    fun youLeftShowsItsTime() {
        val state = State(LiveEntry.YouLeft(MessageKey("l"), Instant.parse("2026-12-11T14:40:00Z")), inArea = 0)

        assertEquals(Message.Event(MessageKey("l"), LiveEvent.YouLeft("14:40")), state.messages().single())
    }

    @Test
    fun aReplyQuotesItsMessageWhileItIsInTheHistory() {
        val state = State(
            message("a", text = "power bank?"),
            message("b", author = null, text = "tent 4", replyTo = "a"),
            message("c", nino, text = "me too", replyTo = "b"),
            message("d", nino, text = "late", replyTo = "gone"),
        )

        val quotes = state.messages().map {
            when (it) {
                is Message.Incoming -> it.quote
                is Message.Outgoing -> it.quote
                is Message.Event -> null
            }
        }

        assertEquals(
            listOf(null, Quote(MessageKey("a"), "Alex", "power bank?"), Quote(MessageKey("b"), null, "tent 4"), null),
            quotes,
        )
    }

    @Test
    fun theComposerQuotesTheReplyAndCountsBytes() {
        val composer = State(message("a", text = "power bank?"), text = "a".repeat(400), replyTo = "a")
            .toModel(TimeZone.UTC).composer

        assertEquals(Quote(MessageKey("a"), "Alex", "power bank?"), composer.replyTo)
        assertEquals(100, composer.counter, "from 80 % of 500 B")
        assertTrue(composer.canSend)
    }

    @Test
    fun sendIsOffAtZeroInAreaEmptyOrOver500Bytes() {
        assertFalse(State(text = "hi", inArea = 0).toModel(TimeZone.UTC).composer.canSend)
        assertFalse(State(text = " ").toModel(TimeZone.UTC).composer.canSend)

        val over = State(text = "a".repeat(501)).toModel(TimeZone.UTC).composer
        assertFalse(over.canSend)
        assertEquals(-1, over.counter)

        assertNull(State(text = "hi").toModel(TimeZone.UTC).composer.counter, "below 80 %")
    }
}
