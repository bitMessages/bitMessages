package com.yet1other.bit

import android.content.Intent

/**
 * Whether what an activity's intent asks for ("Emergency wipe" of the app shortcut, a debug link) is asked now.
 *
 * The system hands the same intent to the activity again when it is made anew ([restored]: a rotation, or a return after
 * the process ended), and when a finished task is opened from Recents ([intentFlags]). The user asked once and may have
 * closed that screen since. A C11 that was still open comes back with the saved state, not through here.
 */
fun isNewLaunchRequest(restored: Boolean, intentFlags: Int): Boolean =
    !restored && intentFlags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
