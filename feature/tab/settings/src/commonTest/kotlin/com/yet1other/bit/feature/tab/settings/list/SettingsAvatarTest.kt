package com.yet1other.bit.feature.tab.settings.list

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.identity.IdentityKeysView
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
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
import com.yet1other.bit.feature.tab.settings.list.store.SettingsSources
import com.yet1other.bit.feature.tab.settings.list.store.SettingsStoreFactory
import com.yet1other.bit.feature.tab.settings.page.appearance.FakeAppearanceSettings
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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

/** The avatar picker over Settings: opened from the card, in the component's sheet slot. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsAvatarTest {

    private val fromKey = Avatar.Shape(index = 3, color = 9)
    private val identity = FakeIdentity(MyIdentity("Alex", IdentityKeysView("3F2A", 4, fromKey), Avatar.Letter(2)))
    private val back = BackDispatcher()

    /** What the picker was opened with, and its output. */
    private var start: AvatarPickerComponent.Start? = null
    private var pickerOutput: (AvatarPickerComponent.Output) -> Unit = {}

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
    fun thePickerStartsOnTheAvatarOfTheCard() {
        val settings = settings()
        assertNull(settings.sheetSlot.value.child)

        settings.onAvatarClicked()

        assertNotNull(settings.sheetSlot.value.child)
        assertEquals(AvatarPickerComponent.Start("Alex", Avatar.Letter(2), default = fromKey), start)
    }

    @Test
    fun theChosenAvatarIsStoredAndTheCardShowsIt() {
        val settings = settings()
        settings.onAvatarClicked()

        pickerOutput(AvatarPickerComponent.Output.Chosen(Avatar.Emoji(index = 5, color = 27)))

        assertNull(settings.sheetSlot.value.child)
        assertEquals(listOf<Avatar>(Avatar.Emoji(index = 5, color = 27)), identity.stored)
        assertEquals(Avatar.Emoji(index = 5, color = 27), settings.model.value.me?.avatar)
    }

    @Test
    fun theAvatarInUseIsNotWrittenAgain() {
        val settings = settings()
        settings.onAvatarClicked()

        pickerOutput(AvatarPickerComponent.Output.Chosen(Avatar.Letter(2)))

        assertNull(settings.sheetSlot.value.child)
        assertEquals(emptyList(), identity.stored)
    }

    @Test
    fun closeAndBackChangeNothing() {
        val settings = settings()

        settings.onAvatarClicked()
        pickerOutput(AvatarPickerComponent.Output.Dismissed)
        assertNull(settings.sheetSlot.value.child)

        settings.onAvatarClicked()
        assertTrue(back.back())
        assertNull(settings.sheetSlot.value.child)
        assertEquals(emptyList(), identity.stored)
    }

    @Test
    fun beforeTheIdentityIsReadThereIsNothingToOpen() {
        identity.state.value = IdentityState.Loading
        val settings = settings()

        settings.onAvatarClicked()

        assertNull(settings.model.value.me?.avatar)
        assertNull(settings.sheetSlot.value.child)
    }

    @Test
    fun theOpenPickerComesBackAfterProcessDeath() {
        val before = StateKeeperDispatcher()
        settings(before).onAvatarClicked()
        val opened = start
        start = null

        val after = settings(StateKeeperDispatcher(before.save()))

        assertNotNull(after.sheetSlot.value.child)
        assertEquals(opened, start)
    }

    @Test
    fun anAvatarThePhoneCannotStoreSaysNotSavedAndTheCardKeepsTheOldOne() {
        identity.full = true
        val settings = settings()
        var told = 0
        settings.notSaved.onEach { told++ }.launchIn(TestScope(UnconfinedTestDispatcher()))
        settings.onAvatarClicked()

        pickerOutput(AvatarPickerComponent.Output.Chosen(Avatar.Emoji(index = 5, color = 27)))

        assertEquals(1, told)
        assertNull(settings.sheetSlot.value.child)
        assertEquals(Avatar.Letter(2), settings.model.value.me?.avatar)
    }

    private fun settings(stateKeeper: StateKeeperDispatcher = StateKeeperDispatcher()): SettingsComponent {
        val factory =
            DefaultSettingsComponentFactory(
                SettingsStoreFactory(
                    DefaultStoreFactory(),
                    SettingsSources(
                        identity,
                        FakeAppearanceSettings(),
                        FakeNotificationSettings(),
                        FakeNotificationAccess(),
                        FakeBluetooth(),
                        FakeLiveArea(),
                        FakeChats(),
                        FakeSaved(),
                        FakeBlocks(),
                    ),
                ),
                SettingsChildFactories(
                    qrCode = QrCodeComponent.Factory { _, _, _ -> error("No page here") },
                    editProfile = EditProfileComponent.Factory { _, _ -> error("No page here") },
                    avatarPicker =
                        AvatarPickerComponent.Factory { _, start, onOutput ->
                            this.start = start
                            pickerOutput = onOutput
                            PreviewAvatarPickerComponent()
                        },
                ),
                FakeAppearanceSettings(),
                object : AppLanguage {
                    override val isChoosable = true

                    override fun open() = Unit
                },
            )
        val context: ComponentContext =
            DefaultComponentContext(
                lifecycle = LifecycleRegistry().apply { resume() },
                stateKeeper = stateKeeper,
                backHandler = back,
            )
        return factory(context) {}
    }
}
