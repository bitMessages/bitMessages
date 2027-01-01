package com.yet1other.bit.mesh.live

import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals

class TalkSharesTest {
    private val shares = TalkShares()
    private val anna = PeerId(1)

    private fun talk(fromS: Int, toS: Int) = shares.add(anna, fromS * 1_000L, toS * 1_000L)

    @Test
    fun aPauseFollowsEachTurn() {
        assertEquals(0, shares.freeAt(anna))
        talk(100, 110)
        assertEquals(115_000, shares.freeAt(anna))
        assertEquals(0, shares.freeAt(PeerId(2)))
    }

    @Test
    fun afterThreeMinutesOthersTalkUntilTheFirstTurnIsLongAgo() {
        talk(0, 60)
        talk(65, 125)
        assertEquals(60_000, shares.left(anna, 130_000))
        talk(130, 190)
        assertEquals(0, shares.left(anna, 195_000))
        assertEquals(660_000, shares.freeAt(anna))
        assertEquals(60_000, shares.left(anna, 660_000))
    }

    @Test
    fun itRemembersABoundedNumberOfPhones() {
        talk(0, 10)
        repeat(1_000) { shares.add(PeerId(100L + it), 0, 1_000) }
        assertEquals(0, shares.freeAt(anna))
    }
}
