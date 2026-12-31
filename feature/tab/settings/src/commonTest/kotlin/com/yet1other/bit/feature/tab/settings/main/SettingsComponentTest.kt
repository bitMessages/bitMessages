package com.yet1other.bit.feature.tab.settings.main

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.tab.settings.AppLanguage
import com.yet1other.bit.feature.tab.settings.FakeBlocks
import com.yet1other.bit.feature.tab.settings.FakeBluetooth
import com.yet1other.bit.feature.tab.settings.FakeChats
import com.yet1other.bit.feature.tab.settings.FakeIdentity
import com.yet1other.bit.feature.tab.settings.FakeLiveArea
import com.yet1other.bit.feature.tab.settings.FakeNotificationAccess
import com.yet1other.bit.feature.tab.settings.FakeNotificationSettings
import com.yet1other.bit.feature.tab.settings.FakeSaved
import com.yet1other.bit.feature.tab.settings.chatWith
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.FullPage
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Near
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Notifying
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Output
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Page
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Row
import com.yet1other.bit.feature.tab.settings.main.store.SettingsSources
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStoreFactory
import com.yet1other.bit.feature.tab.settings.page.appearance.FakeAppearanceSettings
import com.yet1other.bit.feature.tab.settings.page.profile.PreviewEditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.qr.PreviewQrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsComponentTest {

    private val identity = FakeIdentity("Alex")
    private val settings = FakeAppearanceSettings()
    private val notifications = FakeNotificationSettings()
    private val access = FakeNotificationAccess()
    private val bluetooth = FakeBluetooth()
    private val live = FakeLiveArea(inArea = 2, overOthers = 3)
    private val chats =
        FakeChats(chatWith(2, "Sam"), chatWith(3, "Mia", archived = true), chatWith(4, "Leo", archived = true))
    private val saved = FakeSaved()
    private val blocks = FakeBlocks(5L to "Eve")
    private val outputs = mutableListOf<Output>()
    private var languageOpened = 0
    private var choosesLanguage = true
    private val lifecycle = LifecycleRegistry()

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
    fun theRowsAndTheirValues() {
        val component = component()

        assertEquals(
            listOf(
                listOf(Row.Saved, Row.Archived(2)),
                listOf(
                    Row.Notifications(Notifying.On),
                    Row.Privacy(blocked = 1),
                    Row.DataStorage,
                    Row.Appearance(ThemeMode.System),
                ),
                listOf(Row.Network(problem = null), Row.Language),
                listOf(Row.About(settings.about.version)),
                listOf(Row.EmergencyWipe),
            ),
            component.model.value.groups,
        )
    }

    @Test
    fun youAreAtTheTopAndARenameShows() = runTest {
        val component = component()
        assertEquals(SettingsComponent.Me(PeerName("Alex", "3F2A"), Avatar.Letter(2)), component.model.value.me)

        identity.rename("Sam")

        assertEquals("Sam", component.model.value.me?.name?.nickname)
    }

    @Test
    fun thePeopleNearAreThoseWithADirectLink() {
        val component = component()
        assertEquals<Near?>(Near.People(2), component.model.value.near)

        live.area.value = LiveArea(inArea = 0, overOthers = 3, bluetoothOn = true)

        assertEquals<Near?>(Near.People(0), component.model.value.near)
    }

    @Test
    fun withBluetoothOffOrUnknownTheTopDoesNotSayThatNobodyIsNear() {
        val component = component()

        live.area.value = LiveArea(inArea = 0, bluetoothOn = false)
        assertEquals<Near?>(Near.BluetoothOff, component.model.value.near)
        assertTrue(Row.Network(Near.BluetoothOff) in component.rows())

        live.area.value = LiveArea(inArea = 0, bluetoothOn = null)
        assertNull(component.model.value.near)
        assertTrue(Row.Network(problem = null) in component.rows())
    }

    @Test
    fun theClockComesAfterBluetoothAndIsSaidOnTheTopAndTheNetworkRow() {
        val component = component()

        live.area.value = LiveArea(inArea = 0, bluetoothOn = true, clockDiffers = true)
        assertEquals<Near?>(Near.ClockDiffers, component.model.value.near)
        assertTrue(Row.Network(Near.ClockDiffers) in component.rows())

        live.area.value = LiveArea(inArea = 0, bluetoothOn = false, clockDiffers = true)
        assertEquals<Near?>(Near.BluetoothOff, component.model.value.near)

        bluetooth.permission.value = BluetoothPermission.Denied
        assertEquals<Near?>(Near.NoBluetooth, component.model.value.near)
    }

    @Test
    fun withoutBluetoothTheTopAndTheNetworkRowSayWhy() {
        val component = component()

        for ((permission, near) in
            listOf(
                BluetoothPermission.Denied to Near.NoBluetooth,
                BluetoothPermission.NotAsked to Near.NoBluetooth,
                BluetoothPermission.LocationOff to Near.LocationOff,
            )) {
            bluetooth.permission.value = permission
            assertEquals(near, component.model.value.near)
            assertTrue(Row.Network(near) in component.rows())
        }
    }

    @Test
    fun theNotificationsRowTellsTheSwitchFromTheSystem() {
        val component = component()

        notifications.messages.value = false
        assertTrue(Row.Notifications(Notifying.Off) in component.rows())

        access.permission.value = NotificationPermission.Denied
        assertTrue(Row.Notifications(Notifying.OffInSystem) in component.rows())
    }

    /** The first frame, before anything else is read. */
    @Test
    fun beforeTheSwitchIsReadTheRowDoesNotSayOffInTheSystem() {
        Dispatchers.setMain(StandardTestDispatcher())
        assertTrue(Row.Notifications(state = null) in component().rows())
    }

    @Test
    fun languageIsThereOnlyWhereTheSystemHasThePage() {
        assertFalse(Row.Language in component(choosesLanguage = false).rows())

        component().onRowClicked(Row.Language)

        assertEquals(1, languageOpened)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun aRowOpensItsPage() {
        val component = component()

        component.rows().forEach(component::onRowClicked)

        assertEquals(
            listOf(
                Output.OpenChat(FakeSaved.Chat),
                Output.OpenArchived,
                Output.OpenPage(Page.Notifications),
                Output.OpenPage(Page.Privacy),
                Output.OpenPage(Page.DataStorage),
                Output.OpenPage(Page.Appearance),
                Output.OpenPage(Page.Network),
                Output.OpenPage(Page.About),
                Output.EmergencyWipe,
            ),
            outputs,
        )
    }

    @Test
    fun savedMessagesThatCannotBeMadeSaysNotSaved() {
        saved.full = true
        val component = component()
        var told = 0
        component.notSaved.onEach { told++ }.launchIn(TestScope(UnconfinedTestDispatcher()))

        component.onRowClicked(Row.Saved)

        assertEquals(1, told)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun theTilesOpenTheTwoHalvesAndTheProfile() {
        val component = component()

        component.onMyQrCodeClicked()
        assertIs<FullPage.QrCode>(component.pageSlot.value.child?.instance)
        assertEquals(QrCodeComponent.Half.MyCode, half)

        component.onScanClicked()
        assertEquals(QrCodeComponent.Half.Scan, half)

        component.onEditProfileClicked()
        assertIs<FullPage.EditProfile>(component.pageSlot.value.child?.instance)
    }

    @Test
    fun aSecondLanguageAddedInTheSystemShowsTheRowOnTheWayBack() {
        val component = component(choosesLanguage = false)

        lifecycle.pause()
        choosesLanguage = true
        assertFalse(Row.Language in component.rows())
        lifecycle.resume()

        assertTrue(Row.Language in component.rows())
    }

    private var half: QrCodeComponent.Half? = null

    private fun SettingsComponent.rows(): List<Row> = model.value.groups.flatten()

    private fun component(choosesLanguage: Boolean = true): SettingsComponent {
        this.choosesLanguage = choosesLanguage
        return create(DefaultComponentContext(lifecycle.apply { resume() })) { outputs += it }
    }

    private val create
        get() =
            DefaultSettingsComponentFactory(
                SettingsStoreFactory(
                    DefaultStoreFactory(),
                    SettingsSources(identity, settings, notifications, access, bluetooth, live, chats, saved, blocks),
                ),
                SettingsChildFactories(
                    qrCode = { _, start, _ ->
                        half = start
                        PreviewQrCodeComponent {}
                    },
                    editProfile = { _, _ -> PreviewEditProfileComponent() },
                    avatarPicker = { _, _, _ -> PreviewAvatarPickerComponent() },
                ),
                settings,
                object : AppLanguage {
                    override val isChoosable
                        get() = choosesLanguage

                    override fun open() {
                        languageOpened++
                    }
                },
            )
}
