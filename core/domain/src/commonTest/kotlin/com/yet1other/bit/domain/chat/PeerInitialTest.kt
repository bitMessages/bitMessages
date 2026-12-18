package com.yet1other.bit.domain.chat

import kotlin.test.Test
import kotlin.test.assertEquals

class PeerInitialTest {
    @Test
    fun theFirstLetterUpperCased() {
        assertEquals("A", PeerInitial.of("alex"))
        assertEquals("Р", PeerInitial.of("руслан"))
        assertEquals("3", PeerInitial.of("3F2A"))
    }

    @Test
    fun leadingSpacesAndFormatCharactersAreSkipped() {
        assertEquals("S", PeerInitial.of(" \u200F\u200Bsam"))
    }

    @Test
    fun anEmojiStaysWhole() {
        assertEquals("\uD83E\uDD8A", PeerInitial.of("\uD83E\uDD8Afox"))
    }

    @Test
    fun aLetterWithoutAOneCharUpperCaseStays() {
        assertEquals("ß", PeerInitial.of("ßtrasse"))
    }

    @Test
    fun nothingVisibleIsAQuestionMark() {
        assertEquals("?", PeerInitial.of(""))
        assertEquals("?", PeerInitial.of(" \u200B"))
    }
}
