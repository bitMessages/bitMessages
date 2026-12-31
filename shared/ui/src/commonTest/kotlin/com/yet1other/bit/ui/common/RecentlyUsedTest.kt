package com.yet1other.bit.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class RecentlyUsedTest {
    private val made = mutableListOf<String>()
    private val values = RecentlyUsed<String, String>(limit = 2)

    private fun ask(key: String) =
        values.getOrMake(key) {
            made += key
            "value of $key"
        }

    @Test
    fun aValueIsMadeOnce() {
        assertEquals("value of a", ask("a"))
        assertEquals("value of a", ask("a"))

        assertEquals(listOf("a"), made)
    }

    @Test
    fun theOneNotAskedForTheLongestGoesFirst() {
        ask("a")
        ask("b")
        ask("a")
        ask("c")

        ask("a")
        assertEquals(listOf("a", "b", "c"), made, "a was asked for after b")
        ask("b")
        assertEquals(listOf("a", "b", "c", "b"), made)
    }
}
