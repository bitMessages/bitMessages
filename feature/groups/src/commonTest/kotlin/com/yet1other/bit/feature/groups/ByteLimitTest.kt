package com.yet1other.bit.feature.groups

import kotlin.test.Test
import kotlin.test.assertEquals

class ByteLimitTest {

    @Test
    fun aPasteIsCutAtAWholeCharacter() {
        assertEquals("abcd", ByteLimit.fit("abcdef", 4))
        assertEquals("аб", ByteLimit.fit("абв", 5), "two bytes each")
        assertEquals("a", ByteLimit.fit("a\uD83D\uDE00", 4), "half an emoji is no character")
        assertEquals("\uD83D\uDE00", ByteLimit.fit("\uD83D\uDE00", 4))
    }
}
