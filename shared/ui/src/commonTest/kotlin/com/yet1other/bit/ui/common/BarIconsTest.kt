package com.yet1other.bit.ui.common

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BarIconsTest {

    @Test
    fun aThemeThatChangesUnderABlackScreenShowsAfterIt() {
        val icons = BarIcons(lightTheme = false)

        icons.hold()
        icons.lightTheme = true
        assertFalse(icons.dark)

        icons.release()
        assertTrue(icons.dark)
    }
}
