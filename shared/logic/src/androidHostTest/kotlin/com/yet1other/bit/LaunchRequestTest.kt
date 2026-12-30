package com.yet1other.bit

import android.content.Intent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LaunchRequestTest {

    /** A shortcut starts the task anew with these flags. */
    private val shortcut = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK

    @Test fun aNewStartIsARequest() = assertTrue(isNewLaunchRequest(restored = false, intentFlags = shortcut))

    @Test fun anActivityMadeAgainIsNotOne() = assertFalse(isNewLaunchRequest(restored = true, intentFlags = shortcut))

    @Test
    fun aTaskOpenedFromRecentsIsNotOne() =
        assertFalse(
            isNewLaunchRequest(restored = false, intentFlags = shortcut or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY),
        )
}
