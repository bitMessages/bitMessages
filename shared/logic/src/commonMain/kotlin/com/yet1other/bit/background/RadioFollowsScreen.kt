package com.yet1other.bit.background

import com.yet1other.bit.transport.AppRadioState
import com.yet1other.bit.transport.RadioConditions
import kotlinx.coroutines.flow.StateFlow

/**
 * Tells the radio where the app is, for a platform that has its own "in front" (iOS, ADR-059 step 4); Android counts
 * its activities (`RadioStateReporter`). It reports what holds now at once: a process that the system started has no
 * screen and is in the background from the start. So is an ordinary launch until its scene comes, which at most costs
 * one fresh scan.
 *
 * iOS does not say whether the screen is lit, and both background states scan the same way.
 */
internal suspend fun RadioConditions.follow(inFront: StateFlow<Boolean>): Nothing = inFront.collect {
    update(if (it) AppRadioState.Foreground else AppRadioState.BackgroundScreenOff)
}
