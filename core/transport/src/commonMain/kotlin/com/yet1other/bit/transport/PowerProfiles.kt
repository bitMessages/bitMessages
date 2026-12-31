package com.yet1other.bit.transport

import kotlinx.coroutines.flow.StateFlow

/** The profile in force now; it follows the battery mode, the app state and the battery level (architecture §8.6). */
interface PowerProfiles {
    val current: StateFlow<PowerProfile>
}
