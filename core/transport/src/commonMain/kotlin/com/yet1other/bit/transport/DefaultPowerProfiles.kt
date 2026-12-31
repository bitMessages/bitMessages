package com.yet1other.bit.transport

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One per process, made before the radio and given to it. Until the first [update] the profile is
 * [PowerProfile.ALWAYS_ON].
 */
class DefaultPowerProfiles : PowerProfiles, RadioConditions {
    private val profile = MutableStateFlow(PowerProfile.ALWAYS_ON)
    override val current: StateFlow<PowerProfile> = profile.asStateFlow()

    override fun update(state: AppRadioState) {
        profile.value =
            when (state) {
                AppRadioState.Foreground -> PowerProfile.ALWAYS_ON
                // The same for both, so the screen alone never restarts the scan: Android itself slows this scan down
                // when the screen goes off.
                AppRadioState.BackgroundScreenOn,
                AppRadioState.BackgroundScreenOff -> PowerProfile.BACKGROUND
            }
    }
}
