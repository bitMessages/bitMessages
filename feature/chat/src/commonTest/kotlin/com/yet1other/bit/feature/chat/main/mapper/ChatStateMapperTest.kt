package com.yet1other.bit.feature.chat.main.mapper

import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.PastCall
import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatNote
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.FileState
import com.yet1other.bit.domain.chat.model.GroupEvent
import com.yet1other.bit.domain.chat.model.MessageFile
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.MessagePhoto
import com.yet1other.bit.domain.chat.model.MessageVoice
import com.yet1other.bit.domain.chat.model.PhotoAlbum
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.chat.model.QuotedMessage
import com.yet1other.bit.domain.chat.model.VoiceState
import com.yet1other.bit.domain.group.model.GroupDelivery
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.Counter
import com.yet1other.bit.feature.chat.main.ChatComponent.FileTap
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.ChatComponent.Note
import com.yet1other.bit.feature.chat.main.ChatComponent.Quote
import com.yet1other.bit.feature.chat.main.ChatComponent.Reach
import com.yet1other.bit.feature.chat.main.ChatComponent.ReactionChip
import com.yet1other.bit.feature.chat.main.ChatComponent.SystemEvent
import com.yet1other.bit.feature.chat.main.ChatComponent.Transport
import com.yet1other.bit.feature.chat.main.ChatComponent.Voice
import com.yet1other.bit.feature.chat.main.store.ChatStore
import com.yet1other.bit.feature.chat.main.store.missing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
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
        val model =
            state(
                    messages =
                        listOf(
                            message("a", "2026-11-20T10:00:00Z"),
                            message("b", "2026-11-26T10:00:00Z"),
                            message("c", "2026-11-27T09:00:00Z"),
                            message("d", "2026-11-27T10:00:00Z"),
                        ),
                )
                .toModel(TimeZone.UTC, NOW)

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
        val model =
            state(
                    messages =
                        listOf(
                            message("a", status = DeliveryStatus.Queued),
                            message("b", status = DeliveryStatus.Queued),
                            message("c", mine = false, status = null),
                            message("d", status = DeliveryStatus.Queued),
                        ),
                )
                .toModel(TimeZone.UTC, NOW)

        assertEquals(
            listOf(null, Note.Queued(failsInHours = null), null, Note.Queued(failsInHours = null)),
            model.items.filterIsInstance<Item.Message>().map { it.note },
        )
    }

    @Test
    fun theHeaderShowsThePeerTypingOnlyWhileNearby() {
        val typing =
            state(header = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = true, typing = true))
                .toModel(TimeZone.UTC, NOW)
        val gone =
            state(header = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = false, typing = true))
                .toModel(TimeZone.UTC, NOW)

        assertTrue(typing.typing)
        assertFalse(gone.typing)
        assertFalse(state().toModel(TimeZone.UTC, NOW).typing)
    }

    @Test
    fun theHeaderShowsReachAndTheIdentityColour() {
        val nearby =
            state(header = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = true)).toModel(TimeZone.UTC, NOW)
        val away =
            state(header = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = false)).toModel(TimeZone.UTC, NOW)

        assertEquals(Reach.Nearby, nearby.reach)
        assertEquals(Transport.Bluetooth, nearby.transport)
        assertEquals(0x7C % 8, nearby.peer.colorIndex)
        assertEquals("7", nearby.peer.initial)
        assertFalse(nearby.composer.toOutbox)
        assertEquals(Reach.OutOfRange(lastSeen = null), away.reach)
        assertNull(away.transport)
        assertTrue(away.composer.toOutbox)
        assertEquals(Voice.Available, away.composer.voice, "a private chat records; the note waits in the Outbox")
        assertTrue(away.composer.canAttach)
    }

    @Test
    fun bubblesFromOneSideJoin() {
        val items =
            joinRuns(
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

        val items =
            state(messages = listOf(original, reply, orphan))
                .toModel(TimeZone.UTC, NOW)
                .items
                .filterIsInstance<Item.Message>()
                .associateBy { it.key.value }

        assertEquals(Quote(MessageKey("a"), mine = false, body = Body.Text("text a")), items.getValue("b").quote)
        assertNull(items.getValue("c").quote)
        assertFalse(items.getValue("b").joined, "a bubble with a quote starts a new run")
    }

    /** The quote's own text is empty for both, in a private chat and in Saved messages. */
    @Test
    fun aQuoteOfAMessageWithoutATextSaysWhatItIs() {
        val voice = MessageVoice(12_300.milliseconds, listOf(0, 255), VoiceState.Complete, partsHere = 1, parts = 1)
        val messages =
            listOf(
                message("v").copy(text = "", voice = voice),
                message("n").copy(text = "", needsUpdate = true),
                message("b").copy(replyTo = QuotedMessage(MessageKey("v"), text = "", mine = true)),
                message("c").copy(replyTo = QuotedMessage(MessageKey("n"), text = "", mine = true)),
            )
        for (kind in listOf(ChatKind.Private("3F2A"), ChatKind.Saved)) {
            val state = state(header = ChatHeader(ChatId(1), kind, nearby = false), messages = messages)
            val quotes =
                state.toModel(TimeZone.UTC, NOW).items.filterIsInstance<Item.Message>().associate {
                    it.key.value to it.quote?.body
                }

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
        val orphan =
            message("c").copy(replyTo = QuotedMessage(MessageKey("zz"), text = null, mine = null), notSent = true)
        val item =
            ChatStore.State(header = header, entries = listOf(orphan))
                .toModel(TimeZone.UTC, NOW)
                .items
                .filterIsInstance<Item.Message>()
                .single()
        assertEquals(false, item.quote?.isHere)
    }

    @Test
    fun aTappedQuoteHighlightsItsOriginalUnlessSearchIsOpen() {
        val messages = listOf(message("a"), message("b"))
        val shown = ChatStore.State(entries = messages, original = MessageKey("a")).toModel(TimeZone.UTC, NOW)
        assertEquals(
            listOf("a"),
            shown.items.filterIsInstance<Item.Message>().filter { it.highlighted }.map { it.key.value },
        )

        val searching =
            ChatStore.State(
                    entries = messages,
                    original = MessageKey("a"),
                    search = ChatStore.Search("x", current = MessageKey("b")),
                )
                .toModel(TimeZone.UTC, NOW)
        assertEquals(
            listOf("b"),
            searching.items.filterIsInstance<Item.Message>().filter { it.highlighted }.map { it.key.value },
        )
    }

    @Test
    fun aMessagesReactionsBecomeItsChips() {
        val reacted =
            message("a")
                .copy(
                    reactions =
                        com.yet1other.bit.domain.chat.model.MessageReactions(
                            peer = listOf("🔥"),
                            mine = listOf("👍", "🔥"),
                            pending = setOf("👍"),
                        ),
                )
        val items =
            ChatStore.State(entries = listOf(reacted, message("b")))
                .toModel(TimeZone.UTC, NOW)
                .items
                .filterIsInstance<Item.Message>()

        assertEquals(
            com.yet1other.bit.feature.chat.main.ChatComponent.Reactions(
                listOf(
                    com.yet1other.bit.feature.chat.main.ChatComponent.ReactionChip(
                        "🔥",
                        count = 2,
                        mine = true,
                        pending = false,
                    ),
                    com.yet1other.bit.feature.chat.main.ChatComponent.ReactionChip(
                        "👍",
                        count = 1,
                        mine = true,
                        pending = true,
                    ),
                ),
                more = 0,
            ),
            items.first().reactions,
        )
        assertNull(items.last().reactions, "nobody reacted")
    }

    @Test
    fun oneToThreeEmojiAloneShowLargeUnlessTheMessageQuotes() {
        val messages =
            listOf(
                message("a").copy(text = "👍🏽"),
                message("b").copy(text = "🔥🔥🔥"),
                message("c").copy(text = "🔥🔥🔥🔥"),
                message("d").copy(text = "ok 🔥"),
                message("e").copy(text = "😂", replyTo = QuotedMessage(MessageKey("a"), text = "👍🏽", mine = true)),
            )
        val bodies =
            state(messages = messages).toModel(TimeZone.UTC, NOW).items.filterIsInstance<Item.Message>().map {
                it.body as Body.Text
            }

        assertEquals(
            listOf(listOf("👍🏽"), listOf("🔥", "🔥", "🔥"), emptyList(), emptyList(), emptyList()),
            bodies.map { it.bigEmoji },
        )
    }

    @Test
    fun aCallIsALineOfItsOwn() {
        val call = PastCall(Instant.parse("2026-11-27T14:32:00Z"), outgoing = true, CallOutcome.Ended, 134.seconds)
        val items = state(messages = listOf(ChatNote.Call(MessageKey("call:1"), call))).toModel(TimeZone.UTC, NOW).items
        assertEquals(Item.Call("call:1", call, "14:32"), items.last())
    }

    @Test
    fun theLiveAreaCountsAndCutsAt500Bytes() {
        val live = ChatHeader(ChatId(1), ChatKind.Live, nearby = false, inArea = 12)
        assertNull(state(live, text = "a".repeat(399)).toModel(TimeZone.UTC, NOW).composer.counter)
        assertEquals(
            Counter(100, over = false),
            state(live, text = "a".repeat(400)).toModel(TimeZone.UTC, NOW).composer.counter,
        )

        val full = state(live, text = "a".repeat(500)).toModel(TimeZone.UTC, NOW).composer
        assertTrue(full.canSend)
        val over = state(live, text = "a".repeat(501)).toModel(TimeZone.UTC, NOW).composer
        assertFalse(over.canSend)
        assertEquals(Counter(-1, over = true), over.counter)
        assertTrue(
            state(live.copy(inArea = 0), text = "hi").toModel(TimeZone.UTC, NOW).composer.canSend,
            "it is kept as not sent",
        )
    }

    @Test
    fun theLiveAreaNamesTheAuthorsAndOpensWithWhoCanRead() {
        val alex = peer(0x371C_0000_0000_0001, "Alex")
        val otherAlex = peer(0x50E0_0000_0000_0002, "Alex").copy(avatar = Avatar.Emoji(index = 5, color = 1))
        val nameless = peer(0x19D3_0000_0000_0004, null)
        val items =
            state(
                    ChatHeader(ChatId(1), ChatKind.Live, nearby = false, inArea = 12),
                    listOf(
                        live("a", alex),
                        live("b", alex),
                        ChatNote.Joined(MessageKey("j"), NOW, otherAlex),
                        live(
                            "c",
                            otherAlex,
                            QuotedMessage(MessageKey("a"), text = "text a", mine = false, author = alex),
                        ),
                        live("d", nameless),
                        live("e", alex),
                        ChatNote.YouLeft(MessageKey("l"), Instant.parse("2026-11-27T14:40:00Z")),
                    ),
                )
                .toModel(TimeZone.UTC, NOW)
                .items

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
            listOf(
                PeerName("Alex", "371C"),
                PeerName("Alex", "371C"),
                PeerName("Alex", "50E0"),
                PeerName(null, "19D3"),
                PeerName("Alex", "371C"),
            ),
            messages.map { it.author?.name },
        )
        assertEquals(listOf("A", "A", "A", "1", "A"), messages.map { it.author?.initial })
        assertEquals(PeerName("Alex", "371C"), messages[2].quote?.author)
        assertEquals(
            listOf(alex, alex, otherAlex, nameless, alex).map { it.avatar },
            messages.map { it.author?.avatar },
        )
        assertEquals(alex.avatar, messages[2].quote?.avatar)
        assertTrue(messages.all { it.status == null }, "no ticks")
    }

    @Test
    fun theHeaderHasTheNicknameTheAvatarAndTheTrustOfThePeer() {
        val nino =
            peer(0x3F2A_0000_0000_0001, "nino").copy(avatar = Avatar.Emoji(index = 5, color = 1), verified = true)
        val header = ChatHeader(ChatId(1), ChatKind.Private("3F2A"), nearby = true, muted = true, peer = nino)

        assertEquals(
            ChatComponent.Peer(
                PeerName("nino", "3F2A"),
                initial = "N",
                colorIndex = 0x3F % 8,
                verified = true,
                favorite = false,
                muted = true,
                avatar = Avatar.Emoji(index = 5, color = 1),
            ),
            state(header).toModel(TimeZone.UTC, NOW).peer,
        )
        val renamed = header.copy(peer = nino.copy(nickname = "Nina"))
        assertEquals(PeerName("Nina", "3F2A"), state(renamed).toModel(TimeZone.UTC, NOW).peer.name)
    }

    @Test
    fun aQuoteNamesThePeerWithTheirCodeAndYouAsBefore() {
        val nino = peer(0x3F2A_0000_0000_0001, "Nino")
        val header = ChatHeader(ChatId(1), ChatKind.Private("3F2A"), nearby = true, peer = nino)
        val lines =
            listOf(
                message("a").copy(replyTo = QuotedMessage(MessageKey("x"), text = "theirs", mine = false)),
                message("b").copy(replyTo = QuotedMessage(MessageKey("y"), text = "yours", mine = true)),
            )
        fun quoted(header: ChatHeader) =
            state(header, lines).toModel(TimeZone.UTC, NOW).items.filterIsInstance<Item.Message>().map {
                it.quote?.author
            }

        assertEquals(listOf(PeerName("Nino", "3F2A"), null), quoted(header))
        assertEquals(listOf<PeerName?>(null, null), quoted(header.copy(peer = null)))
        val reply =
            ChatStore.State(
                header = header,
                entries = listOf(message("c", mine = false, status = null)),
                replyTo = MessageKey("c"),
            )
        assertEquals(PeerName("Nino", "3F2A"), reply.toModel(TimeZone.UTC, NOW).composer.reply?.author)
    }

    @Test
    fun aHeaderWithoutAPeerHasTheCodeAndNoAvatar() {
        assertEquals(
            ChatComponent.Peer(
                PeerName(null, "3F2A"),
                initial = "3",
                colorIndex = 0x3F % 8,
                verified = false,
                favorite = false,
                muted = false,
            ),
            state().toModel(TimeZone.UTC, NOW).peer,
        )
    }

    @Test
    fun aGroupHasAuthorsItsLinesAndWhoHasYourTexts() {
        val alex = peer(0x371C_0000_0000_0001, "Alex")
        val sam = peer(0x7C41_0000_0000_0002, "Sam")
        val header =
            ChatHeader(
                ChatId(1),
                ChatKind.Group,
                nearby = false,
                group = GroupSummary("Camp B", 8, 0, 4, GroupMembership.Member, avatar = Avatar.Letter(3)),
            )
        fun mine(key: String, delivered: Int, of: Int, status: DeliveryStatus = DeliveryStatus.Sent) =
            message(key, status = status).copy(groupDelivery = GroupDelivery(delivered, of))
        val model =
            state(
                    header,
                    listOf(
                        ChatNote.InGroup(MessageKey("c"), NOW, sam, GroupEvent.Created("Camp B")),
                        live("1", alex),
                        live("2", alex),
                        live("3", sam),
                        mine("4", 3, 7),
                        mine("5", 3, 7),
                        mine("6", 0, 7, DeliveryStatus.Queued),
                        mine("7", 7, 7, DeliveryStatus.Delivered),
                        mine("8", 0, 0),
                        ChatNote.InGroup(MessageKey("r"), NOW, null, GroupEvent.Renamed("Camp C")),
                    ),
                    text = "a",
                )
                .toModel(TimeZone.UTC, NOW)

        assertEquals(ChatComponent.GroupHeader("Camp B", Avatar.Letter(3), 8, 4, GroupMembership.Member), model.group)
        assertEquals(
            listOf(PeerName("Sam", "7C41") to GroupEvent.Created("Camp B"), null to GroupEvent.Renamed("Camp C")),
            model.items.filterIsInstance<Item.InGroup>().map { it.by to it.what },
        )
        val messages = model.items.filterIsInstance<Item.Message>()
        assertEquals(listOf("Alex", "Alex", "Sam"), messages.mapNotNull { it.author?.name?.nickname })
        assertEquals(listOf(false, true, false), messages.take(3).map { it.joined })
        assertEquals(
            listOf(null, Note.DeliveredTo(3, 7), Note.DeliveredTo(0, 7), null, null),
            messages.drop(3).map { it.note },
            "once under equal ones, and nothing when all have it or there is nobody",
        )
        assertTrue(model.composer.canSend)
        assertFalse(model.composer.toOutbox)
        assertFalse(model.composer.removed)
    }

    @Test
    fun outOfAGroupNothingCanBeSent() {
        val header =
            ChatHeader(
                ChatId(1),
                ChatKind.Group,
                nearby = false,
                group = GroupSummary("Camp B", 8, 0, 4, GroupMembership.Removed, avatar = Avatar.Letter(3)),
            )
        val removed = state(header, text = "a").toModel(TimeZone.UTC, NOW)
        assertTrue(removed.composer.removed)
        assertFalse(removed.composer.canSend)
        assertFalse(removed.canReply)
        val invited =
            state(header.copy(group = header.group?.copy(membership = GroupMembership.Invited)), text = "a")
                .toModel(TimeZone.UTC, NOW)
        assertFalse(invited.composer.canSend || invited.composer.removed || invited.hasMenu)
    }

    @Test
    fun aGroupThatEndedOffersNothingToSendAgain() {
        fun sendAgain(membership: GroupMembership): Boolean {
            val header =
                ChatHeader(
                    ChatId(1),
                    ChatKind.Group,
                    nearby = false,
                    group = GroupSummary("Camp B", 8, 0, 4, membership, avatar = Avatar.Letter(3)),
                )
            val failed = message("1", status = DeliveryStatus.Failed)
            return state(header, listOf(failed))
                .toModel(TimeZone.UTC, NOW)
                .items
                .filterIsInstance<Item.Message>()
                .single()
                .sendAgain
        }
        assertTrue(sendAgain(GroupMembership.Member))
        assertFalse(sendAgain(GroupMembership.Removed))
    }

    private fun peer(id: Long, nickname: String?) =
        Peer(
            PeerId(id),
            nickname,
            Avatar.Shape(0, 0),
            verified = false,
            favorite = false,
            blocked = false,
            lastSeen = null,
            known = false,
        )

    private fun live(key: String, author: Peer, replyTo: QuotedMessage? = null) =
        message(key, mine = false, status = null).copy(author = author, replyTo = replyTo)

    private fun state(
        header: ChatHeader? = ChatHeader(ChatId(1), ChatKind.Private("3F2A"), nearby = true),
        messages: List<ChatEntry> = emptyList(),
        text: String = "",
    ) = ChatStore.State(header = header, entries = messages, text = text)

    private fun photo(
        key: String,
        album: String? = null,
        index: Int = 0,
        caption: String = "",
        mine: Boolean = false,
        status: DeliveryStatus? = null,
        state: PhotoState = PhotoState.Complete,
        covered: Boolean = false,
    ) =
        ChatMessage(
            MessageKey(key),
            caption,
            mine = mine,
            status = status,
            at = Instant.parse("2026-11-27T14:00:00Z"),
            photo =
                MessagePhoto(
                    1280,
                    960,
                    "blur",
                    state,
                    partsHere = 3,
                    parts = 9,
                    album?.let { PhotoAlbum(it, index, count = 3) },
                    covered,
                ),
        )

    private fun rows(vararg messages: ChatMessage, uncovered: Set<MessageKey> = emptySet()) =
        state(messages = messages.toList())
            .copy(uncovered = uncovered)
            .toModel(TimeZone.UTC, NOW)
            .items
            .filterIsInstance<Item.Message>()

    private fun Item.Message.keys() = (body as Body.Photos).photos.map { it.key.value }

    @Test
    fun neighboursOfOneAlbumAreOneRowInTheOrderOfTheAlbum() {
        val row =
            rows(photo("b", "x", index = 1), photo("a", "x", index = 0, caption = "Camp"), photo("c", "x", index = 2))
                .single()

        assertEquals("b", row.key.value, "the row goes by the photo that came first")
        assertEquals(listOf("a", "b", "c"), row.keys())
        assertEquals("Camp", (row.body as Body.Photos).caption)
    }

    @Test
    fun anotherAlbumAnotherSideOrAMessageBetweenStartsAnotherRow() {
        val rows =
            rows(
                photo("a", "x"),
                photo("b", "y"),
                photo("c", "y", mine = true, status = DeliveryStatus.Sent),
                message("t"),
                photo("d", "y", mine = true, status = DeliveryStatus.Sent),
                photo("e"),
                photo("f"),
            )

        assertEquals(listOf("a", "b", "c", "t", "d", "e", "f"), rows.map { it.key.value })
        assertFalse(rows.any { it.joined })
    }

    @Test
    fun anAlbumOfMoreThanItCanHoldGetsAnotherRow() {
        assertEquals(listOf(10, 2), rows(*Array(12) { photo("p$it", "x", index = it) }).map { it.keys().size })
    }

    @Test
    fun anAlbumIsAsFarAsItsLastPhoto() {
        fun status(vararg all: DeliveryStatus) =
            rows(*Array(all.size) { photo("p$it", "x", it, mine = true, status = all[it]) }).single()

        assertEquals(
            MessageStatus.Sent,
            status(DeliveryStatus.Read, DeliveryStatus.Sent, DeliveryStatus.Delivered).status,
        )
        assertEquals(Note.Queued(failsInHours = null), status(DeliveryStatus.Sent, DeliveryStatus.Queued).note)
        val failed = status(DeliveryStatus.Delivered, DeliveryStatus.Failed)
        assertEquals(MessageStatus.Failed to Note.Failed, failed.status to failed.note)
        assertTrue(failed.sendAgain)
    }

    @Test
    fun aPhotoSaysHowMuchOfItIsHere() {
        val row =
            rows(
                    photo("a", "x", 0, state = PhotoState.Receiving),
                    photo("b", "x", 1),
                    photo("c", "x", 2, state = PhotoState.Broken),
                    photo("d", "x", 3, state = PhotoState.NoSpace),
                )
                .single()

        assertEquals(
            listOf(
                ChatComponent.Arrival.Partly(3, 9),
                null,
                ChatComponent.Arrival.NotReceived,
                ChatComponent.Arrival.NoSpace,
            ),
            (row.body as Body.Photos).photos.map { it.arrival },
        )
    }

    @Test
    fun aRemovedPhotoSaysSoOnBothSidesAndIsNotCovered() {
        for (mine in listOf(true, false)) {
            val row =
                rows(
                        photo("a", "x", 0, mine = mine, state = PhotoState.Removed, covered = !mine),
                        photo("b", "x", 1, mine = mine),
                    )
                    .single()
            val body = row.body as Body.Photos
            assertEquals(listOf(ChatComponent.Arrival.Removed, null), body.photos.map { it.arrival })
            assertFalse(body.covered, "nothing is left to show with a tap")
        }
    }

    @Test
    fun aRemovedVoiceNoteOrFileSaysSoOnBothSidesAndOffersNothing() {
        for (mine in listOf(true, false)) {
            val voice = MessageVoice(4.seconds, listOf(0, 255), VoiceState.Removed, partsHere = 0, parts = 1)
            assertEquals(
                ChatComponent.Arrival.Removed,
                assertIs<Body.Voice>(rows(message("v", mine = mine).copy(voice = voice)).single().body).arrival,
            )

            // A withdrawn offer has the status Failed.
            val row =
                rows(
                        message("f", mine = mine, status = DeliveryStatus.Failed.takeIf { mine })
                            .copy(file = map.copy(state = FileState.Removed)),
                    )
                    .single()
            val file = assertIs<Body.File>(row.body)
            assertEquals(FileState.Removed, file.state)
            assertNull(file.tap)
            assertNull(file.transfer)
            assertNull(row.note)
            assertFalse(row.sendAgain)
        }
    }

    @Test
    fun oneTapUncoversTheWholeAlbumAlsoWhatComesLater() {
        val album = arrayOf(photo("a", "x", 0, covered = true), photo("b", "x", 1, covered = true))

        assertTrue((rows(*album).single().body as Body.Photos).covered)
        assertFalse((rows(*album, uncovered = setOf(MessageKey("a"))).single().body as Body.Photos).covered)
        assertTrue(
            (rows(photo("c", covered = true), uncovered = setOf(MessageKey("a"))).single().body as Body.Photos).covered,
        )
    }

    @Test
    fun aQuotedPhotoIsAPhotoWithOrWithoutACaption() {
        fun quoted(caption: String) =
            rows(message("r").copy(replyTo = QuotedMessage(MessageKey("gone"), caption, mine = false, photo = true)))
                .single()
                .quote
                ?.body

        assertEquals(Body.Photos(emptyList(), ""), quoted(""))
        assertEquals(Body.Photos(emptyList(), "Camp"), quoted("Camp"))
    }

    private val map = MessageFile("trail-map.pdf", size = 840_000, FileState.Offered)

    @Test
    fun aFileIsItsNameSizeAndCaptionAndCopyTakesOnlyTheCaption() {
        val state =
            state(
                messages =
                    listOf(
                        message("a", status = DeliveryStatus.Delivered).copy(text = "", file = map),
                        message("b").copy(text = "Water point", file = map),
                    ),
            )
        val (bare, captioned) = state.toModel(TimeZone.UTC, NOW).items.filterIsInstance<Item.Message>().map { it.body }

        assertEquals(
            Body.File(
                "trail-map.pdf",
                840_000,
                photo = false,
                transport = null,
                transfer = null,
                state = FileState.Offered,
            ),
            bare,
        )
        assertNull(bare.words)
        assertEquals("Water point", captioned.words)

        fun selection(vararg keys: String) =
            state.copy(selection = keys.mapTo(LinkedHashSet(), ::MessageKey)).toModel(TimeZone.UTC, NOW).selection!!
        assertEquals(listOf(ChatComponent.SelectionAction.Delete), selection("a").actions)
        assertEquals(
            listOf(ChatComponent.SelectionAction.Copy, ChatComponent.SelectionAction.Delete),
            selection("a", "b").actions,
        )
        assertEquals("Water point", selection("a", "b").copyText)
    }

    private fun body(file: MessageFile, mine: Boolean) =
        assertIs<Body.File>(rows(message("a", mine = mine).copy(file = file)).single().body)

    @Test
    fun aTapDownloadsOrOpensAFileOnlyWhenThatCanBeDone() {
        fun peers(state: FileState, again: Boolean = false) =
            body(map.copy(state = state, canAskAgain = again), mine = false).tap
        assertEquals(FileTap.Download, peers(FileState.Offered))
        assertEquals(FileTap.Open, peers(FileState.Complete))
        assertEquals(
            listOf(FileTap.Download, FileTap.Download),
            listOf(peers(FileState.Cancelled, again = true), peers(FileState.Broken, again = true)),
        )
        for (state in FileState.entries - setOf(FileState.Offered, FileState.Complete)) assertNull(
            peers(state),
            "$state",
        )

        for (state in FileState.entries) assertEquals(
            FileTap.Open.takeIf { state == FileState.Complete },
            body(map.copy(state = state), mine = true).tap,
            "$state",
        )
        assertNull(
            body(map.copy(name = "Game.APK", state = FileState.Complete), mine = false).tap,
            "it is only saved or shared",
        )
    }

    @Test
    fun aFileOnItsWayHasCancelAndAnOwnOneNeverSaysThatThisPhoneIsFull() {
        val moving = body(map.copy(state = FileState.Transferring, bytesHere = 210_000), mine = false)
        assertEquals(
            ChatComponent.Transfer(0.25f, 210_000, 840_000, transport = null, waiting = false, cancellable = true),
            moving.transfer,
        )

        val underWay = setOf(FileState.Transferring, FileState.WaitingNearby, FileState.NoSpace)
        for (state in FileState.entries) for (mine in listOf(true, false)) {
            assertEquals(state in underWay, body(map.copy(state = state), mine).transfer?.cancellable == true, "$state")
        }
        assertEquals(FileState.WaitingNearby, body(map.copy(state = FileState.NoSpace), mine = true).state)
        assertEquals(FileState.NoSpace, body(map.copy(state = FileState.NoSpace), mine = false).state)
    }

    @Test
    fun anOwnOfferWaitsForThePeerOnlyWhenItIsThere() {
        fun offered(status: DeliveryStatus, mine: Boolean = true) =
            assertIs<Body.File>(rows(message("a", mine = mine, status = status).copy(file = map)).single().body)
        val there = setOf(DeliveryStatus.Delivered, DeliveryStatus.Read)
        for (status in DeliveryStatus.entries) {
            assertEquals(
                if (status in there) FileState.Offered else FileState.WaitingNearby,
                offered(status).state,
                "$status",
            )
            assertNull(offered(status).transfer, "nothing moves that Cancel could stop")
            assertEquals(FileState.Offered, offered(status, mine = false).state)
        }
    }

    @Test
    fun anOwnFileThatWasStoppedOrRanOutCanBeSentAgain() {
        fun row(state: FileState, mine: Boolean = true, status: DeliveryStatus = DeliveryStatus.Delivered) =
            rows(message("a", mine = mine, status = status).copy(file = map.copy(state = state))).single()
        assertTrue(row(FileState.Cancelled).sendAgain)
        assertTrue(row(FileState.Expired).sendAgain)
        assertFalse(row(FileState.Offered).sendAgain)
        assertFalse(row(FileState.Cancelled, mine = false).sendAgain)
        assertNull(row(FileState.Cancelled, status = DeliveryStatus.Failed).note, "no time limit ended")
        assertEquals(Note.Failed, row(FileState.Expired, status = DeliveryStatus.Failed).note)
    }

    @Test
    fun aQuotedFileIsItsNameAlsoWithoutTheOriginal() {
        val quote = QuotedMessage(MessageKey("gone"), "", mine = false, file = "trail-map.pdf")
        val state = state(messages = listOf(message("r").copy(replyTo = quote)))

        val body = state.toModel(TimeZone.UTC, NOW).items.filterIsInstance<Item.Message>().single().quote?.body
        assertEquals(Body.File("trail-map.pdf", bytes = null, photo = false, transport = null, transfer = null), body)
        assertEquals(emptySet(), state.missing, "its original is not read for it")
    }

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
            body = if (album) Body.Photos(emptyList(), caption = "") else Body.Text(key),
            time = "14:00",
            status = if (mine) MessageStatus.Sent else null,
            note = note,
            quote = if (quote) Quote(MessageKey("a"), mine = false, body = Body.Text("a")) else null,
        )

    private companion object {
        val NOW: Instant = Instant.parse("2026-11-27T15:00:00Z")
    }
}
