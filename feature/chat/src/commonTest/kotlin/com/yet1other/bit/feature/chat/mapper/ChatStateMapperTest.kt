package com.yet1other.bit.feature.chat.mapper

import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.QuotedMessage
import com.yet1other.bit.feature.chat.ChatComponent.Body
import com.yet1other.bit.feature.chat.ChatComponent.Counter
import com.yet1other.bit.feature.chat.ChatComponent.Item
import com.yet1other.bit.feature.chat.ChatComponent.Note
import com.yet1other.bit.feature.chat.ChatComponent.Quote
import com.yet1other.bit.feature.chat.ChatComponent.Reach
import com.yet1other.bit.feature.chat.ChatComponent.ReactionChip
import com.yet1other.bit.feature.chat.ChatComponent.Transport
import com.yet1other.bit.feature.chat.ChatComponent.Voice
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.PeerName
import com.yet1other.bit.feature.chat.store.ChatStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class ChatStateMapperTest {

    @Test
    fun theCounterShowsFrom80PercentOfTheLimit() {
        assertNull(counterOf("a".repeat(3_276)))
        assertEquals(Counter(left = 819, over = false), counterOf("a".repeat(3_277)))
    }

    @Test
    fun theCounterMatchesTheLimitsBoard() {
        assertEquals(Counter(left = 312, over = false), counterOf("a".repeat(3_784)))
        assertEquals(Counter(left = 0, over = false), counterOf("a".repeat(4_096)))
        assertEquals(Counter(left = -24, over = true), counterOf("a".repeat(4_120)))
    }

    @Test
    fun theCounterCountsInTheBytesOfTheLastCharacter() {
        // 3 500 + 4 = 3 504 bytes: 592 left, 148 emoji.
        assertEquals(Counter(left = 148, over = false), counterOf("a".repeat(3_500) + "😀"))
        // Cyrillic is 2 bytes: 3 400 bytes, 696 left, 348 letters.
        assertEquals(Counter(left = 348, over = false), counterOf("ж".repeat(1_700)))
        // 4 100 bytes of emoji: 4 bytes over is one emoji too many.
        assertEquals(Counter(left = -1, over = true), counterOf("😀".repeat(1_025)))
    }

    @Test
    fun theCounterCountsTheTrimmedText() {
        assertNull(counterOf(" ".repeat(4_000) + "hi"))
    }

    @Test
    fun overTheLimitSendIsOff() {
        val model = state(text = "a".repeat(4_097)).toModel(TimeZone.UTC, NOW)

        assertFalse(model.composer.canSend)
        assertEquals(true, model.composer.counter?.over)
    }

    @Test
    fun daysGetSeparators() {
        val model = state(
            messages = listOf(
                message("a", "2026-11-20T10:00:00Z"),
                message("b", "2026-11-26T10:00:00Z"),
                message("c", "2026-11-27T09:00:00Z"),
                message("d", "2026-11-27T10:00:00Z"),
            ),
        ).toModel(TimeZone.UTC, NOW)

        assertEquals(
            listOf("day", "a", "day", "b", "day", "c", "d"),
            model.items.map { if (it is Item.Day) "day" else (it as Item.Message).key.value },
        )
        assertEquals(
            listOf(DayLabel.Date(LocalDate(2026, 11, 20)), DayLabel.Yesterday, DayLabel.Today),
            model.items.filterIsInstance<Item.Day>().map { it.day },
        )
    }

    @Test
    fun theQueuedNoteGoesUnderTheLastQueuedMessage() {
        val model = state(
            messages = listOf(
                message("a", status = DeliveryStatus.Queued),
                message("b", status = DeliveryStatus.Queued),
                message("c", mine = false, status = null),
                message("d", status = DeliveryStatus.Queued),
            ),
        ).toModel(TimeZone.UTC, NOW)

        assertEquals(
            listOf(null, Note.Queued(failsInHours = null), null, Note.Queued(failsInHours = null)),
            model.items.filterIsInstance<Item.Message>().map { it.note },
        )
    }

    @Test
    fun theHeaderShowsThePeerTypingOnlyWhileNearby() {
        val typing = state(header = ChatHeader(ChatId(1), "7C41", nearby = true, typing = true)).toModel(TimeZone.UTC, NOW)
        val gone = state(header = ChatHeader(ChatId(1), "7C41", nearby = false, typing = true)).toModel(TimeZone.UTC, NOW)

        assertTrue(typing.typing)
        assertFalse(gone.typing)
        assertFalse(state().toModel(TimeZone.UTC, NOW).typing)
    }

    @Test
    fun theHeaderShowsReachAndTheIdentityColour() {
        val nearby = state(header = ChatHeader(ChatId(1), "7C41", nearby = true)).toModel(TimeZone.UTC, NOW)
        val away = state(header = ChatHeader(ChatId(1), "7C41", nearby = false)).toModel(TimeZone.UTC, NOW)

        assertEquals(Reach.Nearby, nearby.reach)
        assertEquals(Transport.Bluetooth, nearby.transport)
        assertEquals(0x7C % 8, nearby.peer.colorIndex)
        assertEquals("7", nearby.peer.initial)
        assertFalse(nearby.composer.toOutbox)
        assertEquals(Reach.OutOfRange(lastSeen = null), away.reach)
        assertNull(away.transport)
        assertTrue(away.composer.toOutbox)
        assertEquals(Voice.NotAvailable, away.composer.voice)
        assertFalse(away.composer.canAttach)
    }

    @Test
    fun theHeaderNamesThePeerByItsNicknameOnceItIsKnown() {
        val named = state(header = ChatHeader(ChatId(1), "7C41", nearby = true, nickname = "sam")).toModel(TimeZone.UTC, NOW)
        val unnamed = state(header = ChatHeader(ChatId(1), "7C41", nearby = true)).toModel(TimeZone.UTC, NOW)

        assertEquals(PeerName(nickname = "sam", code = "7C41"), named.peer.name)
        assertEquals("S", named.peer.initial)
        assertEquals(0x7C % 8, named.peer.colorIndex, "the colour stays the key's")
        assertEquals(PeerName(nickname = null, code = "7C41"), unnamed.peer.name)
        assertEquals("7", unnamed.peer.initial)
    }

    @Test
    fun bubblesFromOneSideJoin() {
        val items = joinRuns(
            listOf(
                bubble("a", mine = false),
                bubble("b", mine = false),
                bubble("c", mine = true),
                bubble("d", mine = true, note = Note.Read("14:04")),
                bubble("e", mine = true),
                bubble("f", mine = true, quote = true),
                bubble("g", mine = true, album = true),
                bubble("h", mine = true),
            ),
        )

        assertEquals(
            listOf(false, true, false, true, false, false, false, false),
            items.map { (it as Item.Message).joined },
        )
    }

    @Test
    fun reactionsPutThePeersFirstAndCountTheSameEmojiOnce() {
        val reactions = reactionsOf(peer = listOf("👍", "🔥"), mine = listOf("👍"))

        assertEquals(
            listOf(
                ReactionChip("👍", count = 2, mine = true, pending = false),
                ReactionChip("🔥", count = 1, mine = false, pending = false),
            ),
            reactions?.chips,
        )
        assertEquals(0, reactions?.more)
        assertNull(reactionsOf(peer = emptyList(), mine = emptyList()))
    }

    @Test
    fun moreThanFiveReactionsShowFourAndTheRest() {
        val reactions = reactionsOf(peer = listOf("🙏"), mine = listOf("🙏", "🔥", "😂", "❤️", "🎉", "👀"))

        assertEquals(listOf("🙏", "🔥", "😂", "❤️"), reactions?.chips?.map { it.emoji })
        assertEquals(2, reactions?.more)
    }

    @Test
    fun onlyYourReactionCanBePending() {
        val reactions = reactionsOf(peer = listOf("👍"), mine = listOf("🙏"), pending = setOf("👍", "🙏"))

        assertEquals(listOf(false, true), reactions?.chips?.map { it.pending })
    }

    @Test
    fun aReplyShowsItsQuoteOnlyWhenThisPhoneHasTheOriginal() {
        val original = message("a", mine = false, status = null)
        val reply = message("b").copy(replyTo = QuotedMessage(MessageKey("a"), text = "text a", mine = false))
        val orphan = message("c").copy(replyTo = QuotedMessage(MessageKey("zz"), text = null, mine = null))

        val items = state(messages = listOf(original, reply, orphan)).toModel(TimeZone.UTC, NOW)
            .items.filterIsInstance<Item.Message>().associateBy { it.key.value }

        assertEquals(Quote(MessageKey("a"), mine = false, body = Body.Text("text a")), items.getValue("b").quote)
        assertNull(items.getValue("c").quote)
        assertFalse(items.getValue("b").joined, "a bubble with a quote starts a new run")
    }

    @Test
    fun aTappedQuoteHighlightsItsOriginalUnlessSearchIsOpen() {
        val messages = listOf(message("a"), message("b"))
        val shown = ChatStore.State(messages = messages, original = MessageKey("a")).toModel(TimeZone.UTC, NOW)
        assertEquals(listOf("a"), shown.items.filterIsInstance<Item.Message>().filter { it.highlighted }.map { it.key.value })

        val searching = ChatStore.State(
            messages = messages,
            original = MessageKey("a"),
            search = ChatStore.Search("x", current = MessageKey("b")),
        ).toModel(TimeZone.UTC, NOW)
        assertEquals(listOf("b"), searching.items.filterIsInstance<Item.Message>().filter { it.highlighted }.map { it.key.value })
    }

    @Test
    fun aMessagesReactionsBecomeItsChips() {
        val reacted = message("a").copy(
            reactions = com.yet1other.bit.domain.chat.MessageReactions(
                peer = listOf("🔥"),
                mine = listOf("👍", "🔥"),
                pending = setOf("👍"),
            ),
        )
        val items = ChatStore.State(messages = listOf(reacted, message("b"))).toModel(TimeZone.UTC, NOW)
            .items.filterIsInstance<Item.Message>()

        assertEquals(
            com.yet1other.bit.feature.chat.ChatComponent.Reactions(
                listOf(
                    com.yet1other.bit.feature.chat.ChatComponent.ReactionChip("🔥", count = 2, mine = true, pending = false),
                    com.yet1other.bit.feature.chat.ChatComponent.ReactionChip("👍", count = 1, mine = true, pending = true),
                ),
                more = 0,
            ),
            items.first().reactions,
        )
        assertNull(items.last().reactions, "nobody reacted")
    }

    @Test
    fun oneToThreeEmojiAloneShowLargeUnlessTheMessageQuotes() {
        val messages = listOf(
            message("a").copy(text = "👍🏽"),
            message("b").copy(text = "🔥🔥🔥"),
            message("c").copy(text = "🔥🔥🔥🔥"),
            message("d").copy(text = "ok 🔥"),
            message("e").copy(text = "😂", replyTo = QuotedMessage(MessageKey("a"), text = "👍🏽", mine = true)),
        )
        val bodies = state(messages = messages).toModel(TimeZone.UTC, NOW).items
            .filterIsInstance<Item.Message>().map { it.body as Body.Text }

        assertEquals(listOf(listOf("👍🏽"), listOf("🔥", "🔥", "🔥"), emptyList(), emptyList(), emptyList()), bodies.map { it.bigEmoji })
    }

    private fun state(
        header: ChatHeader? = ChatHeader(ChatId(1), "3F2A", nearby = true),
        messages: List<ChatMessage> = emptyList(),
        text: String = "",
    ) = ChatStore.State(header = header, messages = messages, text = text)

    private fun message(
        key: String,
        at: String = "2026-11-27T14:00:00Z",
        mine: Boolean = true,
        status: DeliveryStatus? = DeliveryStatus.Sent,
    ) = ChatMessage(MessageKey(key), "text $key", mine = mine, status = status, at = Instant.parse(at))

    private fun bubble(key: String, mine: Boolean, note: Note? = null, quote: Boolean = false, album: Boolean = false) =
        Item.Message(
            key = MessageKey(key),
            mine = mine,
            body = if (album) Body.Album(1, 1_000, emptyList(), ratio = 1f, downloaded = 1) else Body.Text(key),
            time = "14:00",
            status = if (mine) MessageStatus.Sent else null,
            note = note,
            quote = if (quote) Quote(MessageKey("a"), mine = false, body = Body.Text("a")) else null,
        )

    private companion object {
        val NOW: Instant = Instant.parse("2026-11-27T15:00:00Z")
    }
}
