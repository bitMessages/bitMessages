package com.yet1other.bit.messaging.call.sound

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GapFillerTest {
    @Test
    fun theLastSoundFadesToSilenceIn60Ms() {
        val filler = GapFiller()
        assertTrue(filler.fill().all { it == 0.toShort() }, "nothing was heard yet")
        filler.heard(ShortArray(320) { 900 })
        val filled = List(4) { filler.fill() }
        assertEquals(listOf(900, 600, 300, 0), filled.map { it[0].toInt() })
        assertTrue(filled[2][319] < 2)
        filler.heard(ShortArray(320) { 500 })
        assertEquals(500, filler.fill()[0].toInt())
    }
}
