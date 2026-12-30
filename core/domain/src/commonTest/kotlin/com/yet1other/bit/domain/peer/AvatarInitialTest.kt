package com.yet1other.bit.domain.peer

import com.yet1other.bit.domain.peer.model.PeerName
import kotlin.test.Test
import kotlin.test.assertEquals

class AvatarInitialTest {

    @Test
    fun theInitialIsTheFirstCharacterAPersonSeesWhole() {
        val thumb = "\uD83D\uDC4D\uD83C\uDFFD"
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        val georgia = "\uD83C\uDDEC\uD83C\uDDEA"
        listOf(
                "" to "?",
                "alex" to "A",
                "7C41" to "7",
                "\u200B\u2060alex" to "A",
                "\u200F\u05D3\u05E0" to "\u05D3",
                "\u3164\u200B" to "?",
                "\u00DFen" to "\u00DF",
                "e\u0301lla" to "E\u0301",
                "${thumb}x" to thumb,
                "${family}x" to family,
                "${georgia}Nino" to georgia,
            )
            .forEach { (nickname, initial) -> assertEquals(initial, avatarInitial(nickname), "of $nickname") }
    }

    @Test
    fun aPersonWithoutANicknameHasTheFirstCharacterOfTheCode() {
        assertEquals("N", PeerName("nino", "3F2A").initial)
        assertEquals("3", PeerName(null, "3F2A").initial)
    }
}
