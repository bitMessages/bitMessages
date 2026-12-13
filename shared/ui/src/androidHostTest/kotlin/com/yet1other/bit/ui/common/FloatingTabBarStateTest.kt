package com.yet1other.bit.ui.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FloatingTabBarStateTest {

    private val state = FloatingTabBarState(hideAfterPx = 24f)

    private fun scrollDown(px: Float) {
        state.nestedScroll.onPostScroll(Offset(0f, -px), Offset.Zero, NestedScrollSource.UserInput)
    }

    @Test
    fun downward_scroll_hides_the_bar() {
        scrollDown(30f)

        assertFalse(state.visible)
    }

    @Test
    fun scrolling_search_results_keeps_the_bar_with_the_field() {
        state.pinned = true

        scrollDown(300f)

        assertTrue(state.visible)
    }

    @Test
    fun closing_search_shows_the_bar_even_after_it_was_scrolled_away() {
        scrollDown(30f)
        state.pinned = true
        state.pinned = false

        assertTrue(state.visible)
    }

    @Test
    fun scrolling_after_search_closes_hides_the_bar_again() {
        state.pinned = true
        scrollDown(300f)
        state.pinned = false

        scrollDown(30f)

        assertFalse(state.visible)
    }
}
