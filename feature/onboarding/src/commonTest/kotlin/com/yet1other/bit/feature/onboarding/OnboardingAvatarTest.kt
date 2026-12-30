package com.yet1other.bit.feature.onboarding

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.identity.IdentityKeysView
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.onboarding.OnboardingComponent.Step
import com.yet1other.bit.feature.onboarding.store.OnboardingStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The avatar picker over the identity step, in the component's sheet slot. */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingAvatarTest {

    private val fromKey = Avatar.Shape(index = 3, color = 9)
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
    fun thePickerOpensOnlyOnceThereAreKeys() {
        val onboarding = onboarding()

        onboarding.onAvatarClicked()
        assertNull(onboarding.sheetSlot.value.child)

        onboarding.toIdentity()
        onboarding.onNicknameChanged("Ruslan")
        onboarding.onAvatarClicked()
        assertNotNull(onboarding.sheetSlot.value.child)
        assertEquals(AvatarPickerComponent.Start("Ruslan", avatar = fromKey, default = fromKey), start)
    }

    @Test
    fun theChosenAvatarIsShownAndOpensThePickerNextTime() {
        val onboarding = onboarding().also { it.toIdentity() }
        onboarding.onAvatarClicked()

        pickerOutput(AvatarPickerComponent.Output.Chosen(Avatar.Letter(2)))

        assertNull(onboarding.sheetSlot.value.child)
        assertEquals(Avatar.Letter(2), onboarding.model.value.avatar)
        onboarding.onAvatarClicked()
        assertEquals(AvatarPickerComponent.Start("", avatar = Avatar.Letter(2), default = fromKey), start)
    }

    @Test
    fun backClosesThePickerAndKeepsTheAvatarAndTheStep() {
        val onboarding = onboarding().also { it.toIdentity() }
        onboarding.onAvatarClicked()

        assertTrue(back.back())

        assertNull(onboarding.sheetSlot.value.child)
        assertEquals(fromKey, onboarding.model.value.avatar)
        assertEquals(Step.Identity, onboarding.model.value.step)
    }

    @Test
    fun afterProcessDeathNoPickerStandsOverTheFirstStep() {
        val before = StateKeeperDispatcher()
        onboarding(before).also { it.toIdentity() }.onAvatarClicked()

        val after = onboarding(StateKeeperDispatcher(before.save()))

        assertEquals(Step.Welcome, after.model.value.step)
        assertNull(after.sheetSlot.value.child)
    }

    private fun OnboardingComponent.toIdentity() = repeat(3) { onPrimaryClicked() }

    private fun onboarding(stateKeeper: StateKeeperDispatcher = StateKeeperDispatcher()): OnboardingComponent {
        val factory =
            DefaultOnboardingComponentFactory(
                OnboardingStoreFactory(DefaultStoreFactory(), identity, bluetooth, notifications),
                avatarPicker = { _, start, onOutput ->
                    this.start = start
                    pickerOutput = onOutput
                    PreviewAvatarPickerComponent()
                },
            )
        return factory(DefaultComponentContext(LifecycleRegistry().apply { resume() }, stateKeeper, backHandler = back))
    }

    private val identity =
        object : IdentityRepository {
            override val state = MutableStateFlow<IdentityState>(IdentityState.NeedsOnboarding)

            override suspend fun prepare() = IdentityKeysView("3F2A 9C1E", colorIndex = 5, defaultAvatar = fromKey)

            override suspend fun finish(nickname: String, avatar: Avatar?) = true

            override suspend fun rename(nickname: String) = true

            override suspend fun setAvatar(avatar: Avatar) = true
        }

    private val bluetooth =
        object : BluetoothAccess {
            override val permission = MutableStateFlow(BluetoothPermission.NotAsked)

            override suspend fun request() = BluetoothPermission.Granted.also { permission.value = it }

            override fun openSettings() = Unit
        }

    private val notifications =
        object : NotificationAccess {
            override val permission = MutableStateFlow(NotificationPermission.NotAsked)
            override val controlsLockScreenText = true

            override suspend fun request() = NotificationPermission.Granted.also { permission.value = it }

            override fun openSettings() = Unit
        }
}
