package com.yet1other.bit.background

import com.yet1other.bit.transport.AppRadioState
import com.yet1other.bit.transport.AppRadioState.BackgroundScreenOff
import com.yet1other.bit.transport.AppRadioState.Foreground
import com.yet1other.bit.transport.DefaultPowerProfiles
import com.yet1other.bit.transport.PowerProfile
import com.yet1other.bit.transport.RadioConditions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class RadioFollowsScreenTest {
    private val inFront = MutableStateFlow(false)

    @Test
    fun aStartByTheSystemIsInTheBackgroundBeforeTheFirstScan() = runTest {
        val profiles = DefaultPowerProfiles()

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { profiles.follow(inFront) }

        // Nothing ran in between: AppRoot makes the radio right after this.
        assertEquals(PowerProfile.BACKGROUND, profiles.current.value)
    }

    @Test
    fun theRadioHearsEveryChangeOnce() = runTest {
        val reports = mutableListOf<AppRadioState>()
        val radio =
            object : RadioConditions {
                override fun update(state: AppRadioState) {
                    reports += state
                }
            }
        inFront.value = true
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { radio.follow(inFront) }

        inFront.value = false
        inFront.value = false
        inFront.value = true

        assertEquals(listOf(Foreground, BackgroundScreenOff, Foreground), reports)
    }
}
