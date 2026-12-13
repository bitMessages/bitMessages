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
        assertEquals(isolated("Alex"), incoming.author.nickname)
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

    private fun suffixesOf(vararg names: String): List<String?> {
        val authors = names.mapIndexed { i, name ->
            LiveAuthor(PeerKey("e0e0${i}0"), name, colorIndex = i, fingerprintSuffix = "E0E$i")
        }
        val entries = (listOf(ALEX) + authors).mapIndexed { i, author -> message("m$i", author) }
        return State(*entries.toTypedArray()).messages().filterIsInstance<Message.Incoming>()
            .map { it.author.fingerprintSuffix }
    }

    @Test
    fun invisibleCharactersDoNotMakeANameLookUnique() {
        // Review 2026-12-11 M3 1.4, finding 3: each of these renders as "Alex".
        for (impostor in listOf("Alex\u200E", "Alex\u200B", "Alex\u2060", "A\uFEFFlex", "Alex\uFE0F", "\u00ADAlex")) {
            assertEquals(listOf("#B71C", "#E0E0"), suffixesOf(impostor), impostor)
        }
    }

    @Test
    fun lookAlikeLettersFromOtherScriptsDoNotMakeANameLookUnique() {
        // Ruslan: compared by the UTS #39 confusable skeleton after NFKC.
        for (impostor in listOf("\u0410lex", "\u0391lex", "\uFF21\uFF4C\uFF45\uFF58")) {
            assertEquals(listOf("#B71C", "#E0E0"), suffixesOf(impostor), impostor)
        }
    }

    @Test
    fun spacesAndCaseDoNotMakeANameLookUnique() {
        assertEquals(listOf("#B71C", "#E0E0"), suffixesOf(" ALEX "))
        assertEquals(listOf(null, null), suffixesOf("Alexa"))
        assertEquals("al ex", nameKey("Al \u200B  Ex"))
    }

    @Test
    fun theInitialIsTheFirstVisibleCharacterWhole() {
        assertEquals("\u05D3", initialOf("\u200F\u05D3\u05E0\u05D4"), "a leading RLM is skipped")
        assertEquals("\uD83D\uDC4B", initialOf("\uD83D\uDC4B Al"), "an emoji is not split")
        assertEquals("A", initialOf("\u200B\u2060alex"))
        assertEquals("\uD83D\uDC4D\uD83C\uDFFD", initialOf("\uD83D\uDC4D\uD83C\uDFFDx"), "skin tone")
        assertEquals("\u2764\uFE0F", initialOf("\u2764\uFE0F love"), "variation selector")
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        assertEquals(family, initialOf("$family fam"), "a ZWJ sequence")
        assertEquals("\uD83C\uDDEC\uD83C\uDDEA", initialOf("\uD83C\uDDEC\uD83C\uDDEANino"), "a flag")
        assertEquals("E\u0301", initialOf("e\u0301lla"), "a letter with its combining mark")
        assertEquals("\u0639", initialOf("\u061C\u0639\u0644\u064A"))
        assertEquals("?", initialOf("\u3164\u200B"))
    }

    @Test
    fun onlyTheBaseIsUpperCasedAndOnlyToOneCharacter() {
        // Re-review R2.
        assertEquals("\u00DF", initialOf("\u00DFen"), "a lone \u00DF does not become SS")
        assertEquals("\u00C9", initialOf("\u00E9mile"))
        assertEquals("E\u0301", initialOf("e\u0301mile"), "a decomposed \u00E9 is upper-cased too")
    }

    @Test
    fun supplementaryMarksAreSkippedAtTheStartAndKeptAfterTheBase() {
        // U+1D165 MUSICAL SYMBOL COMBINING STEM (Mc), U+11038 BRAHMI VOWEL SIGN AA (Mn).
        assertEquals("A", initialOf("\uD834\uDD65alex"))
        assertEquals("\uD804\uDC13\uD804\uDC38", initialOf("\uD804\uDC13\uD804\uDC38x"), "a Brahmi letter and its vowel sign")
    }

    @Test
    fun anAuthorsInitialComesFromItsVisibleName() {
        val rlm = LiveAuthor(PeerKey("d0d0"), "\u200F\u05D3\u05E0\u05D4", colorIndex = 0, fingerprintSuffix = "D0D0")

        val incoming = State(message("a", rlm)).messages().single() as Message.Incoming

        assertEquals("\u05D3", incoming.author.initial)
    }

    @Test
    fun aJoinedLineCountsForTheSuffix() {
        val state = State(LiveEntry.Joined(MessageKey("j"), Instant.fromEpochMilliseconds(0), otherAlex), message("a"))

        val messages = state.messages()

        assertEquals(Message.Event(MessageKey("j"), LiveEvent.Joined(isolated("alex "))), messages[0])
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
            listOf(null, Quote(MessageKey("a"), isolated("Alex"), "power bank?"), Quote(MessageKey("b"), null, "tent 4"), null),
            quotes,
        )
    }

    @Test
    fun anArabicNicknameIsIsolatedBeforeItsSuffix() {
        val sara = LiveAuthor(PeerKey("a04e01"), "سارة", colorIndex = 1, fingerprintSuffix = "A04E")
        val otherSara = LiveAuthor(PeerKey("c0de01"), "سارة", colorIndex = 2, fingerprintSuffix = "C0DE")

        val author = (State(message("a", sara), message("b", otherSara)).messages()[0] as Message.Incoming).author

        assertEquals("\u2068سارة\u2069", author.nickname)
        assertEquals("س", author.initial, "the initial comes from the name, not the isolate")
        // live_nickname_with_suffix is "%1$s %2$s" in every language.
        assertEquals("\u2068سارة\u2069 #A04E", "${author.nickname} ${author.fingerprintSuffix}")
    }

    @Test
    fun arabicAndHebrewTextAndWeakMarksComeThroughUnchanged() {
        val arabic = "مرحبا، هل نقطة الماء مفتوحة؟ 20:00\u061C"
        val hebrew = "שלום! נקודת המים פתוחה עד 20:00\u200F"

        val texts = State(message("a", text = arabic), message("b", author = null, text = hebrew)).messages().map {
            when (it) {
                is Message.Incoming -> it.text
                is Message.Outgoing -> it.text
                is Message.Event -> null
            }
        }

        assertEquals(listOf(arabic, hebrew), texts)
    }

    @Test
    fun theComposerQuotesTheReplyAndCountsBytes() {
        val composer = State(message("a", text = "power bank?"), text = "a".repeat(400), replyTo = "a")
            .toModel(TimeZone.UTC).composer

        assertEquals(Quote(MessageKey("a"), isolated("Alex"), "power bank?"), composer.replyTo)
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

    @Test
    fun aSendNobodyTookShowsWithItsText() {
        val composer = State(text = "hello").copy(notSent = true).toModel(TimeZone.UTC).composer

        assertTrue(composer.notSent)
        assertEquals("hello", composer.text)
    }
}
