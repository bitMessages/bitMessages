package com.yet1other.bit.feature.tab.settings.page.network

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.feature.tab.settings.FakeBluetooth
import com.yet1other.bit.feature.tab.settings.FakeLiveArea
import com.yet1other.bit.feature.tab.settings.page.appearance.FakeAppearanceSettings
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent.Now
import com.yet1other.bit.feature.tab.settings.page.network.store.NetworkStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkComponentTest {
    private val settings = FakeAppearanceSettings()
    private val bluetooth = FakeBluetooth()
    private val area = FakeLiveArea(inArea = 2)
    private val outputs = mutableListOf<NetworkComponent.Output>()

    private fun network(chosenByUser: Boolean = true): NetworkComponent =
        DefaultNetworkComponentFactory(
            NetworkStoreFactory(DefaultStoreFactory(), settings, bluetooth, area),
            BackgroundWork(chosenByUser),
        )(
            DefaultComponentContext(LifecycleRegistry().apply { resume() }),
        ) {
            outputs += it
        }

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun peopleOverOtherPhonesStandBesideThoseWithALinkAndAreNotAdded() {
        val network = network()
        assertEquals(Now.People(direct = 2, overOthers = 0), network.model.value.now)

        area.area.value = LiveArea(inArea = 1, overOthers = 3, bluetoothOn = true)

        assertEquals(Now.People(direct = 1, overOthers = 3), network.model.value.now)
    }

    @Test
    fun onlyARadioThatRunsSaysThatNobodyIsThere() {
        val network = network()
        for ((now, shown) in
            listOf(
                LiveArea(inArea = 0, bluetoothOn = true) to Now.People(direct = 0, overOthers = 0),
                LiveArea(inArea = 0, bluetoothOn = false) to Now.BluetoothOff,
                LiveArea(inArea = 0, bluetoothOn = null) to null,
                LiveArea(inArea = 0, overOthers = 3, bluetoothOn = null) to Now.People(direct = null, overOthers = 3),
                LiveArea(inArea = 2, bluetoothOn = null) to Now.People(direct = 2, overOthers = 0),
            )) {
            area.area.value = now
            assertEquals(shown, network.model.value.now)
        }
        area.area.value = LiveArea(inArea = 0, bluetoothOn = true, clockDiffers = true)
        assertEquals(Now.ClockDiffers, network.model.value.now)
        // Why it cannot run comes first.
        area.area.value = LiveArea(inArea = 0, bluetoothOn = false, clockDiffers = true)
        assertEquals(Now.BluetoothOff, network.model.value.now)
        area.area.value = LiveArea(inArea = 0, bluetoothOn = false)
        bluetooth.permission.value = BluetoothPermission.Denied
        assertEquals(Now.NoBluetooth, network.model.value.now)
    }

    @Test
    fun withoutAccessToBluetoothNobodyIsFoundAndASecondRefusalOpensTheSettings() {
        val network = network()
        bluetooth.permission.value = BluetoothPermission.NotAsked
        assertEquals(Now.NoBluetooth, network.model.value.now)

        network.onFixClicked()
        assertEquals(0, bluetooth.settingsOpened)

        bluetooth.permission.value = BluetoothPermission.Denied
        network.onFixClicked()
        assertEquals(1, bluetooth.settingsOpened)
    }

    @Test
    fun locationThatIsOffOpensItsOwnSettings() {
        val network = network()
        bluetooth.permission.value = BluetoothPermission.LocationOff
        assertEquals(Now.LocationOff, network.model.value.now)

        network.onFixClicked()

        assertEquals(1, bluetooth.locationOpened)
        assertEquals(0, bluetooth.settingsOpened)
    }

    @Test
    fun theSwitchWritesTheSettingAndFollowsTheNotification() {
        val network = network()

        network.onBackgroundToggled()
        assertFalse(settings.backgroundMesh.value)
        assertEquals(false, network.model.value.background)
        network.onBackgroundToggled()
        assertTrue(settings.backgroundMesh.value)

        // "Turn off in background" of the mesh notification.
        settings.backgroundMesh.value = false
        assertEquals(false, network.model.value.background)
    }

    @Test
    fun whereTheSystemDecidesAboutTheBackgroundThereIsNoRow() {
        assertNull(network(chosenByUser = false).model.value.background)
    }

    @Test
    fun aChoiceThePhoneCannotStoreGoesBackAndSaysNotSaved() {
        settings.full = true
        val network = network()
        var told = 0
        network.notSaved.onEach { told++ }.launchIn(TestScope(UnconfinedTestDispatcher()))

        network.onBackgroundToggled()

        assertEquals(1, told)
        assertEquals(true, network.model.value.background)
    }

    @Test
    fun backLeaves() {
        network().onBackClicked()

        assertEquals(listOf<NetworkComponent.Output>(NetworkComponent.Output.Back), outputs)
    }
}
