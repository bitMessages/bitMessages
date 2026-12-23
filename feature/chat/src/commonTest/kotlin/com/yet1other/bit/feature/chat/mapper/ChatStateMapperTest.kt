package com.yet1other.bit.feature.chat.mapper

import com.yet1other.bit.domain.chat.ChatEntry
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatNote
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.MessageVoice
import com.yet1other.bit.domain.chat.QuotedMessage
import com.yet1other.bit.domain.chat.VoiceState
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.Peer
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.chat.ChatComponent.Body
import com.yet1other.bit.feature.chat.ChatComponent.Counter
import com.yet1other.bit.feature.chat.ChatComponent.Item
import com.yet1other.bit.feature.chat.ChatComponent.Note
import com.yet1other.bit.feature.chat.ChatComponent.Quote
import com.yet1other.bit.feature.chat.ChatComponent.Reach
import com.yet1other.bit.feature.chat.ChatComponent.ReactionChip
import com.yet1other.bit.feature.chat.ChatComponent.SystemEvent
import com.yet1other.bit.feature.chat.ChatComponent.Transport
import com.yet1other.bit.feature.chat.ChatComponent.Voice
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.store.ChatStore
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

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
        val typing = state(header = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = true, typing = true)).toModel(TimeZone.UTC, NOW)
        val gone = state(header = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = false, typing = true)).toModel(TimeZone.UTC, NOW)

        assertTrue(typing.typing)
        assertFalse(gone.typing)
        assertFalse(state().toModel(TimeZone.UTC, NOW).typing)
    }

    @Test
    fun theHeaderShowsReachAndTheIdentityColour() {
        val nearby = state(header = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = true)).toModel(TimeZone.UTC, NOW)
        val away = state(header = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = false)).toModel(TimeZone.UTC, NOW)

        assertEquals(Reach.Nearby, nearby.reach)
        assertEquals(Transport.Bluetooth, nearby.transport)
        assertEquals(0x7C % 8, nearby.peer.colorIndex)
        assertEquals("7", nearby.peer.initial)
        assertFalse(nearby.composer.toOutbox)
        assertEquals(Reach.OutOfRange(lastSeen = null), away.reach)
        assertNull(away.transport)
        assertTrue(away.composer.toOutbox)
        assertEquals(Voice.Available, away.composer.voice, "a private chat records; the note waits in the Outbox")
        assertFalse(away.composer.canAttach)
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

    /** The quote's own text is empty for both, in a private chat and in Saved messages. */
    @Test
    fun aQuoteOfAMessageWithoutATextSaysWhatItIs() {
        val voice = MessageVoice(12_300.milliseconds, listOf(0, 255), VoiceState.Complete, partsHere = 1, parts = 1)
        val messages = listOf(
            message("v").copy(text = "", voice = voice),
            message("n").copy(text = "", needsUpdate = true),
            message("b").copy(replyTo = QuotedMessage(MessageKey("v"), text = "", mine = true)),
            message("c").copy(replyTo = QuotedMessage(MessageKey("n"), text = "", mine = true)),
        )
        for (kind in listOf(ChatKind.Private("3F2A"), ChatKind.Saved)) {
            val state = state(header = ChatHeader(ChatId(1), kind, nearby = false), messages = messages)
            val quotes = state.toModel(TimeZone.UTC, NOW).items.filterIsInstance<Item.Message>().associate { it.key.value to it.quote?.body }

            assertEquals("0:13", assertIs<Body.Voice>(quotes["b"], "$kind").duration)
            assertEquals(Body.NeedsUpdate, quotes["c"], "$kind")
            val draft = state.copy(replyTo = MessageKey("v")).toModel(TimeZone.UTC, NOW).composer.reply
            assertIs<Body.Voice>(draft?.body, "the reply above the composer, $kind")
        }
    }

    /** The history was cleared, and only your message that was not sent stayed. */
    @Test
    fun theLiveAreaSaysThatAQuotedMessageIsNotHere() {
        val header = ChatHeader(ChatId(1), ChatKind.Live, nearby = false, inArea = 3)
        val orphan = message("c").copy(replyTo = QuotedMessage(MessageKey("zz"), text = null, mine = null), notSent = true)
        val item = ChatStore.State(header = header, entries = listOf(orphan)).toModel(TimeZone.UTC, NOW).items
            .filterIsInstance<Item.Message>().single()
        assertEquals(false, item.quote?.isHere)
    }

    @Test
    fun aTappedQuoteHighlightsItsOriginalUnlessSearchIsOpen() {
        val messages = listOf(message("a"), message("b"))
        val shown = ChatStore.State(entries = messages, original = MessageKey("a")).toModel(TimeZone.UTC, NOW)
        assertEquals(listOf("a"), shown.items.filterIsInstance<Item.Message>().filter { it.highlighted }.map { it.key.value })

        val searching = ChatStore.State(
            entries = messages,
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
        val items = ChatStore.State(entries = listOf(reacted, message("b"))).toModel(TimeZone.UTC, NOW)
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

    @Test
    fun theLiveAreaCountsAndCutsAt500Bytes() {
        val live = ChatHeader(ChatId(1), ChatKind.Live, nearby = false, inArea = 12)
        assertNull(state(live, text = "a".repeat(399)).toModel(TimeZone.UTC, NOW).composer.counter)
        assertEquals(Counter(100, over = false), state(live, text = "a".repeat(400)).toModel(TimeZone.UTC, NOW).composer.counter)

        val full = state(live, text = "a".repeat(500)).toModel(TimeZone.UTC, NOW).composer
        assertTrue(full.canSend)
        val over = state(live, text = "a".repeat(501)).toModel(TimeZone.UTC, NOW).composer
        assertFalse(over.canSend)
        assertEquals(Counter(-1, over = true), over.counter)
        assertTrue(state(live.copy(inArea = 0), text = "hi").toModel(TimeZone.UTC, NOW).composer.canSend, "it is kept as not sent")
    }

    @Test
    fun theLiveAreaNamesTheAuthorsAndOpensWithWhoCanRead() {
        val alex = peer(0x371C_0000_0000_0001, "Alex")
        val otherAlex = peer(0x50E0_0000_0000_0002, "Alex")
        val nameless = peer(0x19D3_0000_0000_0004, null)
        val items = state(
            ChatHeader(ChatId(1), ChatKind.Live, nearby = false, inArea = 12),
            listOf(
                live("a", alex),
                live("b", alex),
                ChatNote.Joined(MessageKey("j"), NOW, otherAlex),
                live("c", otherAlex, QuotedMessage(MessageKey("a"), text = "text a", mine = false, author = alex)),
                live("d", nameless),
                live("e", alex),
                ChatNote.YouLeft(MessageKey("l"), Instant.parse("2026-11-27T14:40:00Z")),
            ),
        ).toModel(TimeZone.UTC, NOW).items

        assertEquals(
            listOf(
                Item.System("line:public", SystemEvent.PublicArea, null),
                Item.System("j", SystemEvent.JoinedArea, null, PeerName("Alex", "50E0")),
                Item.System("l", SystemEvent.LeftArea, "14:40"),
            ),
            items.filterIsInstance<Item.System>(),
        )
        val messages = items.filterIsInstance<Item.Message>()
        assertEquals(listOf(false, true, false, false, false), messages.map { it.joined }, "a run is one person's")
        assertEquals(
            listOf(PeerName("Alex", "371C"), PeerName("Alex", "371C"), PeerName("Alex", "50E0"), PeerName(null, "19D3"), PeerName("Alex", "371C")),
            messages.map { it.author?.name },
        )
        assertEquals(listOf("A", "A", "A", "1", "A"), messages.map { it.author?.initial })
        assertEquals(PeerName("Alex", "371C"), messages[2].quote?.author)
        assertTrue(messages.all { it.status == null }, "no ticks")
    }

    @Test
    fun theInitialIsTheFirstCharacterAPersonSeesWhole() {
        val cases = mapOf(
            "" to "?", "alex" to "A", "7C41" to "7", "\u200B\u2060alex" to "A", "\u200F\u05D3\u05E0" to "\u05D3",
            "\u3164\u200B" to "?", "\u00DFen" to "\u00DF", "e\u0301lla" to "E\u0301",
            "\uD83D\uDC4D\uD83C\uDFFDx" to "\uD83D\uDC4D\uD83C\uDFFD",
            "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 fam" to "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67",
            "\uD83C\uDDEC\uD83C\uDDEANino" to "\uD83C\uDDEC\uD83C\uDDEA",
        )
        assertEquals(cases, cases.keys.associateWith(::initialOf))
    }

    private fun peer(id: Long, nickname: String?) = Peer(
        PeerId(id), nickname, Avatar.Shape(0, 0), verified = false, favorite = false, blocked = false, lastSeen = null, known = false,
    )

    private fun live(key: String, author: Peer, replyTo: QuotedMessage? = null) =
        message(key, mine = false, status = null).copy(author = author, replyTo = replyTo)

    private fun state(
        header: ChatHeader? = ChatHeader(ChatId(1), ChatKind.Private("3F2A"), nearby = true),
        messages: List<ChatEntry> = emptyList(),
        text: String = "",
    ) = ChatStore.State(header = header, entries = messages, text = text)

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
