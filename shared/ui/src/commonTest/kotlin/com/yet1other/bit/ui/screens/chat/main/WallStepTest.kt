package com.yet1other.bit.ui.screens.chat.main

import kotlin.test.Test
import kotlin.test.assertEquals

class WallStepTest {
    @Test
    fun eachMessageYouSendIsAStep() {
        assertEquals(listOf(0, 1, 2), (0..2).map { wallStepOf(it, moves = true, reduceMotion = false) })
    }

    @Test
    fun underReduceMotionThePointsStay() {
        assertEquals(listOf(0, 0, 0), (0..2).map { wallStepOf(it, moves = true, reduceMotion = true) })
    }

    @Test
    fun aBackgroundWithoutPointsHasNoStep() {
        assertEquals(listOf(0, 0, 0), (0..2).map { wallStepOf(it, moves = false, reduceMotion = false) })
    }
}
