package com.yet1other.bit.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AudioHoldTest {

    private val events = mutableListOf<String>()
    private var grants = true
    private val hold =
        AudioHold(
            onTake = {
                events += "take"
                grants
            },
            onGiveBack = { events += "give back" },
        )

    @Test
    fun aPlayThatReplacesTheOneBeforeKeepsTheHoldUntilTheNoteStops() {
        assertTrue(hold.take())
        assertTrue(hold.take()) // a seek: the next play from another place
        assertTrue(hold.take())
        hold.giveBack()

        assertEquals(listOf("take", "take", "take", "give back"), events, "given back once, at the end")
    }

    @Test
    fun aHoldIsGivenBackOnceAndNotWhenItWasNeverTaken() {
        hold.giveBack()
        assertTrue(hold.take())
        hold.giveBack()
        hold.giveBack()

        assertEquals(listOf("take", "give back"), events)
    }

    @Test
    fun aRefusedTakeGivesBackWhatWasHeld() {
        assertTrue(hold.take())
        grants = false

        assertFalse(hold.take())
        assertFalse(hold.take())

        assertEquals(listOf("take", "take", "give back", "take"), events)
    }
}
