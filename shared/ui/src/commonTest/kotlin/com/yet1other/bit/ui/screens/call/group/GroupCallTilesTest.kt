package com.yet1other.bit.ui.screens.call.group

import kotlin.test.Test
import kotlin.test.assertEquals

class GroupCallTilesTest {
    @Test
    fun anUprightScreenHasTwoColumnsFromTheThirdPerson() {
        assertEquals(listOf(1, 1, 1, 2, 2, 2, 2), (0..6).map { tileColumns(it, isWide = false) })
    }

    @Test
    fun aWideScreenHasTwoRowsAtMost() {
        assertEquals(listOf(1, 1, 2, 3, 2, 3, 3), (0..6).map { tileColumns(it, isWide = true) })
    }
}
