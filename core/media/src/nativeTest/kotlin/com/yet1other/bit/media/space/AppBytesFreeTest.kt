package com.yet1other.bit.media.space

import kotlin.test.Test
import kotlin.test.assertTrue

class AppBytesFreeTest {
    @Test
    fun thePhoneTells() = assertTrue(appBytesFree() > 0)
}
