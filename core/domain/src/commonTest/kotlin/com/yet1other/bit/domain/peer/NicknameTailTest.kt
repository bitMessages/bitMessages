package com.yet1other.bit.domain.peer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NicknameTailTest {

    @Test
    fun aCodeAtTheEndOfANicknameIsCut() {
        assertEquals("Alex", NicknameTail.cut("Alex #3F2A"))
        assertEquals("Alex", NicknameTail.cut("Alex#3f2a "))
        assertEquals("Alex", NicknameTail.cut("Alex #1111 #2222"))
        assertEquals("Alex", NicknameTail.cut("Alex \uFF033F2A"))
        assertNull(NicknameTail.cut("#3F2A"))
    }

    @Test
    fun anInvisibleCharacterDoesNotHideACode() {
        assertEquals("Alex", NicknameTail.cut("Alex #3F2A\u200B"))
        assertEquals("Alex", NicknameTail.cut("Alex #3F\u200B2A"))
        assertEquals("Alex", NicknameTail.cut("Alex \u2060#\uFE0F3F2A \u200E"))
        assertEquals("Alex", NicknameTail.cut("Alex #3F2A\uDB40\uDC01"))
        assertNull(NicknameTail.cut("#3F2A\u200B"))
        // Without a code the name stays as typed: the joiner holds this emoji together.
        assertEquals("Ann \uD83D\uDC69\u200D\uD83D\uDCBB", NicknameTail.cut("Ann \uD83D\uDC69\u200D\uD83D\uDCBB"))
        assertEquals("\uD83D\uDC69\u200D\uD83D\uDCBB", NicknameTail.cut("\uD83D\uDC69\u200D\uD83D\uDCBB #3F2A"))
    }

    @Test
    fun otherNicknamesStay() {
        for (name in
            listOf(
                "Alex",
                "C#",
                "C#!",
                "\u0410\u043D\u043D\u0430",
                "Zoe\u0301",
                "Alex 3F2A",
                "Alex # 3F2A",
                "#1",
                "Alex #3F2",
                "Alex #3F2AB",
                "#3F2A Alex",
                "Room #zzzz",
            )) {
            assertEquals(name, NicknameTail.cut(name))
        }
    }

    /** Review 2026-12-22: each of these was shown with a readable code. */
    @Test
    fun spacesMarksAndLookAlikesDoNotHideACode() {
        val hostile =
            listOf(
                "Alex #3F2A\u00A0#1111",
                "Alex #3F2A\u00A0\u200B",
                "Alex\u3000#3F2A\u2003",
                "Alex #\uFF13\uFF26\uFF12\uFF21",
                "Alex \uFE5F3F2A",
                "Alex \u266F3F2A",
                "Alex #3F2\u0410",
                "Alex #3\u0307F2A",
                "Alex #3F2A.",
                "Alex #3F2A#",
                "Alex #1111. #2222!",
                "Alex #\u0663\u0664\u0665\u0666",
            )
        for (name in hostile) assertEquals("Alex", NicknameTail.cut(name), name)
    }

    @Test
    fun aSecondCutFindsNothingMore() {
        for (name in listOf("Alex #3F2A\u00A0#1111", "Alex (#3F2A)", "A #1111 B #2222", "#3F2A x", "Alex.#3F2A.")) {
            val once = NicknameTail.cut(name)
            assertEquals(once, once?.let(NicknameTail::cut), name)
        }
    }
}
