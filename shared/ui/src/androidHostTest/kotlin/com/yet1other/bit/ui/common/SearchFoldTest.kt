package com.yet1other.bit.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PR #7 review, minor 7: across the end of a back gesture the search field only folds, it never widens again. */
class SearchFoldTest {

    @Test
    fun the_fold_never_grows_while_the_bar_closes_after_a_finished_gesture() {
        val backProgress = 0.6f
        // The open animation falling from 1 to 0 after the commit, the progress kept where the finger let go.
        val targets = generateSequence(1f) { (it - 0.05f).takeIf { next -> next >= 0f } }.toList() + 0f
        val folds =
            listOf(searchFold(1f, backProgress, reduceMotion = false)) +
                targets.map { searchFold(it, backProgress, reduceMotion = false) }

        folds.zipWithNext().forEach { (before, after) ->
            assertTrue(after <= before, "fold grew from $before to $after")
        }
        assertEquals(0f, folds.last())
    }

    @Test
    fun under_reduce_motion_the_gesture_does_not_move_the_field() {
        assertEquals(1f, searchFold(1f, backProgress = 0.6f, reduceMotion = true))
    }
}
