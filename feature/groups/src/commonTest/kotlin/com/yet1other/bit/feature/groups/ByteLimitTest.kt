package com.yet1other.bit.feature.groups

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ByteLimitTest {

    @Test
    fun aPasteIsCutAtAWholeCharacter() {
        assertEquals("abcd", ByteLimit.fit("abcdef", 4))
        assertEquals("аб", ByteLimit.fit("абв", 5), "two bytes each")
        assertEquals("a", ByteLimit.fit("a\uD83D\uDE00", 4), "half an emoji is no character")
        assertEquals("\uD83D\uDE00", ByteLimit.fit("\uD83D\uDE00", 4))
    }

    @Test
    fun theCounterStartsAtFourFifths() {
        assertNull(ByteLimit.charsLeft("a".repeat(38), 48))
        assertEquals(9, ByteLimit.charsLeft("a".repeat(39), 48))
        assertEquals(4, ByteLimit.charsLeft("я".repeat(20), 48))
        assertEquals(0, ByteLimit.charsLeft("a".repeat(48), 48))
    }
}
