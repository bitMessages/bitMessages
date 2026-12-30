package com.yet1other.bit.service

import com.yet1other.bit.transport.AppRadioState
import com.yet1other.bit.transport.AppRadioState.BackgroundScreenOff
import com.yet1other.bit.transport.AppRadioState.BackgroundScreenOn
import com.yet1other.bit.transport.AppRadioState.Foreground
import com.yet1other.bit.transport.DefaultPowerProfiles
import com.yet1other.bit.transport.PowerProfile
import com.yet1other.bit.transport.PowerProfiles
import com.yet1other.bit.transport.RadioConditions
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import com.yet1other.bit.wipe.RadioSwitch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest

class RadioStateReporterTest {
    private val reports = mutableListOf<AppRadioState>()
    private val radio =
        object : RadioConditions {
            override fun update(state: AppRadioState) {
                reports += state
            }
        }
    private var screenOn = true
    private val reporter = RadioStateReporter(screenOn = { screenOn })

    /** An ordinary launch: the graph is built in onCreate, before the activity starts. */
    private fun openApp() {
        reporter.attach(radio)
        reporter.activityStarted()
    }

    @Test
    fun anOrdinaryLaunchNeverPassesThroughTheBackground() {
        openApp()

        assertEquals(listOf(Foreground), reports)
    }

    @Test
    fun theLastActivityThatStopsReportsTheBackgroundWithTheScreenAsItIs() {
        openApp()
        reporter.activityStopped(recreating = false)
        reporter.activityStarted()
        screenOn = false
        reporter.activityStopped(recreating = false)

        assertEquals(listOf(Foreground, BackgroundScreenOn, Foreground, BackgroundScreenOff), reports)
    }

    @Test
    fun aRotationReportsNothingAndKeepsTheCount() {
        openApp()
        repeat(3) {
            reporter.activityStopped(recreating = true)
            reporter.activityStarted()
        }
        assertEquals(listOf(Foreground), reports)
        assertEquals(1, reporter.startedActivities.value)

        reporter.activityStopped(recreating = false)
        assertEquals(listOf(Foreground, BackgroundScreenOn), reports)
        assertEquals(0, reporter.startedActivities.value)
    }

    @Test
    fun theAppIsInFrontFromTheFirstStartToTheLastStopThroughEveryRotation() {
        val seen = mutableListOf(reporter.inFront.value)
        fun look() = seen.add(reporter.inFront.value)

        reporter.activityStarted().also { look() }
        reporter.activityStopped(recreating = true).also { look() }
        reporter.activityStarted().also { look() }
        reporter.activityStopped(recreating = false).also { look() }
        reporter.activityStarted().also { look() }

        assertEquals(listOf(false, true, true, true, false, true), seen)
    }

    @Test
    fun withTwoActivitiesTheAppIsInFrontUntilBothStopped() {
        reporter.activityStarted()
        reporter.activityStarted()
        reporter.activityStopped(recreating = false)
        assertEquals(true, reporter.inFront.value)

        reporter.activityStopped(recreating = false)
        assertEquals(false, reporter.inFront.value)
    }

    /** Boot or a sticky restart: messages are announced. */
    @Test
    fun aStartWithoutAnActivityIsNotInFront() {
        reporter.startedBySystem()

        assertEquals(false, reporter.inFront.value)
    }

    @Test
    fun withTwoActivitiesOnlyTheLastStopCounts() {
        openApp()
        reporter.activityStarted()
        reporter.activityStopped(recreating = false)
        assertEquals(listOf(Foreground), reports)

        // The one that is left rotates, then goes.
        reporter.activityStopped(recreating = true)
        reporter.activityStarted()
        assertEquals(listOf(Foreground), reports)
        reporter.activityStopped(recreating = false)
        assertEquals(listOf(Foreground, BackgroundScreenOn), reports)
    }

    @Test
    fun aStartWithoutAnActivityIsInTheBackgroundAsSoonAsTheRadioIsThereUntilAnActivityStarts() {
        screenOn = false
        reporter.startedBySystem()
        assertEquals(emptyList(), reports)

        reporter.attach(radio)
        assertEquals(listOf(BackgroundScreenOff), reports)

        reporter.activityStarted()
        assertEquals(listOf(BackgroundScreenOff, Foreground), reports)
    }

    @Test
    fun aSystemStartInARunningAppChangesNothing() {
        openApp()
        reporter.startedBySystem()
        reporter.activityStopped(recreating = true)
        reporter.startedBySystem() // the update broadcast in the middle of a rotation
        reporter.activityStarted()

        assertEquals(listOf(Foreground), reports)
    }

    @Test
    fun quickSwitchesEndInTheLastState() {
        val profiles = DefaultPowerProfiles()
        reporter.attach(profiles)
        repeat(10) {
            reporter.activityStarted()
            assertEquals(PowerProfile.ALWAYS_ON, profiles.current.value)
            reporter.activityStopped(recreating = false)
            assertEquals(PowerProfile.BACKGROUND, profiles.current.value)
        }
        assertEquals(0, reporter.startedActivities.value)
    }

    @Test
    fun withoutAGraphNothingIsReported() {
        reporter.startedBySystem()
        reporter.activityStarted()
        reporter.activityStopped(recreating = false)

        assertEquals(emptyList(), reports)
    }

    /** As in AndroidWipe: the profiles live outside the radio's generations. */
    @Test
    fun theStateOutlivesTheRadioGenerationThatAWipeEnds() = runTest {
        val profiles = DefaultPowerProfiles()
        val scans = mutableListOf<PowerProfile>()
        val radios = RadioSwitch({ ProfileRadio(profiles, scans) }, backgroundScope)
        reporter.startedBySystem()
        reporter.attach(profiles)
        radios.current().startScan()

        val wiped = radios.current()
        radios.next()
        wiped.startScan()
        radios.current().startScan()
        reporter.activityStarted()
        radios.current().startScan()

        assertEquals(listOf(PowerProfile.BACKGROUND, PowerProfile.BACKGROUND, PowerProfile.ALWAYS_ON), scans)
    }

    private class ProfileRadio(private val profiles: PowerProfiles, private val scans: MutableList<PowerProfile>) :
        BleRadio {
        override val events: Flow<RadioEvent> = emptyFlow()

        override fun startScan() {
            scans += profiles.current.value
        }

        override fun stopScan() = Unit

        override fun startAdvertising() = Unit

        override fun stopAdvertising() = Unit

        override fun connect(ref: RadioDeviceRef.Remote) = Unit

        override fun disconnect(ref: RadioDeviceRef) = Unit

        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray) = WriteResult.Disconnected
    }
}
