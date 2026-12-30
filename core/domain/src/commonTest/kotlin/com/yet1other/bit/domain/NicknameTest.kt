package com.yet1other.bit.domain

import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.domain.identity.NicknameCheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class NicknameTest {
    @Test
    fun nicknamesAreTrimmedNotEmptyAndAtMost32Bytes() {
        assertEquals("Ruslan", Nickname.normalize("  Ruslan "))
        assertNull(Nickname.normalize("   "))
        assertEquals("a".repeat(32), Nickname.normalize("a".repeat(32)))
        assertNull(Nickname.normalize("a".repeat(33)))
        assertNull(Nickname.normalize("ж".repeat(17)), "17 Cyrillic letters are 34 bytes")
        assertEquals("ж".repeat(16), Nickname.normalize("ж".repeat(16)))
    }

    @Test
    fun everyFormOfATextBecomesOne() {
        assertEquals("Alex 12", Nickname.normalize("\uFF21\uFF4C\uFF45\uFF58\u3000\uFF11\uFF12"))
        assertEquals("Zo\u00E9", Nickname.normalize("Zoe\u0301"))
        assertEquals(
            "Zo\u00E9",
            Nickname.normalize("Zoe\u200B\u0301"),
            "the invisible one goes before the letters are joined",
        )
    }

    @Test
    fun formatAndControlCharactersGo() {
        assertEquals("Alex", Nickname.normalize("A\u200Bl\u2060e\u00ADx\uFEFF"))
        assertEquals("Alex", Nickname.normalize("Alex\uDB40\uDC41"), "a tag character, above U+FFFF")
        assertEquals("Al ex", Nickname.normalize("Al\nex\u0007"))
        assertNull(Nickname.normalize("\u200B\u2060"))
        assertNull(Nickname.normalize("\u3164"), "a Hangul filler is a letter that shows nothing")
    }

    /** They reorder what a reader sees: embeddings, overrides, isolates and the marks. */
    @Test
    fun bidiControlsGo() {
        for (c in ('\u202A'..'\u202E') + ('\u2066'..'\u2069') + listOf('\u200E', '\u200F', '\u061C')) {
            assertEquals("Alex", Nickname.normalize("Al${c}ex"), c.code.toString(16))
            assertEquals("Alex", Nickname.shown("Al${c}ex"), c.code.toString(16))
        }
    }

    @Test
    fun theJoinersOfEmojiAndOfPersianStay() {
        val technologist = "\uD83D\uDC69\u200D\uD83D\uDCBB"
        val persian = "\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645"
        for (name in listOf(technologist, "Ann $technologist", persian)) {
            assertEquals(name, Nickname.normalize(name))
            assertEquals(name, Nickname.shown(name))
            assertEquals(name, Nickname.announced(name))
        }
        assertNull(Nickname.normalize("\u200D\u200C"), "joiners alone show nothing")
    }

    @Test
    fun aJoinerDoesNotHideACode() {
        for (name in listOf("Alex#3F2A", "Alex #3F\u200D2A", "Alex #\u200C3F2A\u200D", "Alex \uFF03\u200D3F2A")) {
            assertEquals("Alex", Nickname.shown(name), name)
            assertEquals(NicknameCheck.HasNumberSign, Nickname.check(name), name)
        }
    }

    @Test
    fun theNumberSignIsNotForNicknames() {
        for (typed in
            listOf("Alex #3F2A", "C#", "#1", "C\u266F", "Alex \u23173F2A", "Alex\uFF033F2A", "Alex \uFE5F1")) {
            assertEquals(NicknameCheck.HasNumberSign, Nickname.check(typed), typed)
        }
        assertEquals(NicknameCheck.Empty, Nickname.check(" "))
        assertEquals(NicknameCheck.TooLong, Nickname.check("a".repeat(33)))
        assertEquals(NicknameCheck.Valid("Alex"), Nickname.check("Alex"))
    }

    @Test
    fun aReceivedNicknameNeverLooksLikeACode() {
        val hostile =
            listOf(
                "Alex #3F2A",
                "Alex \uFF033F2A",
                "Alex \uFE5F\uFF13\uFF26\uFF12\uFF21",
                "Alex #\uD835\uDFD1F2A",
                "Alex #\u0663F2A",
                "Alex #\u0967\u0968\u0969\u096A",
                "Alex #3\u200BF2A",
                "Alex #3F2A\u00A0#1111",
                "Alex \u266F3F2A.",
                "Alex #",
                "#Alex",
                "Alex \u23173F2A",
                "Alex \u266F",
            )
        for (name in hostile) {
            val shown = Nickname.shown(name)
            assertEquals("Alex", shown, name)
            assertEquals(shown, shown?.let(Nickname::shown), "a second time changes nothing")
        }
        assertEquals("C", Nickname.shown("C#"))
        assertEquals("3F2A Alex", Nickname.shown("#3F2A Alex"))
        assertNull(Nickname.shown("#3F2A"))
        assertNull(Nickname.shown("##"))
    }

    @Test
    fun ordinaryNicknamesAreShownAsTheyAre() {
        for (name in listOf("Ruslan", "\u0410\u043D\u043D\u0430", "Ann \uD83E\uDD8A", "3F2A", "O'Neil-2")) {
            assertEquals(name, Nickname.shown(name))
            assertEquals(name, Nickname.normalize(name))
        }
    }

    @Test
    fun aNumberSignSetApartDoesNotStay() {
        assertEquals("Alex 3F2A", Nickname.shown("Alex \u266F 3F2A")?.replace("  ", " "))
        assertEquals("Alex 3F2O", Nickname.shown("Alex \u266F3F2O"))
    }

    @Test
    fun aNicknameIsOneLineAndShowsSomething() {
        assertEquals("Al ex", Nickname.normalize("Al\u2028ex"))
        assertEquals("Al ex", Nickname.shown("Al\u2029ex"))
        assertEquals("Alex", Nickname.shown("Al\u0890\u0891ex"))
        for (blank in listOf("\u0301", "\u20E3", "#\uFE0F\u20E3", "\uD834\uDD59", "\uD80D\uDC41")) {
            assertNull(Nickname.shown(blank), blank)
            assertNull(Nickname.normalize(blank), blank)
        }
    }

    @Test
    fun lettersThatMeetWhereANumberSignStoodAreJoined() {
        val shown = Nickname.shown("a#\u0301")
        assertEquals("\u00E1", shown)
        assertEquals(shown, shown?.let(Nickname::shown))
    }

    /** An older build allowed "#": its owner must not vanish from the area after the update. */
    @Test
    fun aStoredNicknameOfAnOlderBuildIsStillAnnounced() {
        assertEquals("C", Nickname.announced("C#"))
        assertEquals("Alex", Nickname.announced("Alex"))
        for (onlyACode in listOf("#cafe", "#1234", "#3F2A", "#", "\uFF03\uFF13F2A")) {
            val announced = Nickname.announced(onlyACode)
            assertEquals("#", announced, onlyACode)
            assertNull(Nickname.shown(announced), "others see the code alone")
        }
        val fox = "\uD83E\uDD8A"
        assertEquals("a" + fox.repeat(7), Nickname.announced("a" + fox.repeat(8)), "no half of a character")
        val grown = Nickname.announced("\uFB03".repeat(10) + "\u33A2".repeat(1))
        assertFalse(grown.encodeToByteArray().size > Nickname.MAX_BYTES, "NFKC makes some texts longer")
    }
}
