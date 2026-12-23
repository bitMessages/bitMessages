package com.yet1other.bit.feature.onboarding.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.identity.IdentityKeysView
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.feature.avatar.AvatarShuffler
import com.yet1other.bit.feature.onboarding.OnboardingComponent.Step
import com.yet1other.bit.feature.onboarding.mapper.toModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingStoreTest {

    private val permission = MutableStateFlow(BluetoothPermission.NotAsked)
    private var answer = BluetoothPermission.Granted
    private var settingsOpened = 0
    private var prepared = 0
    private val finished = mutableListOf<Pair<String, Avatar?>>()
    private val fromKey = Avatar.Shape(index = 3, color = 9)

    private val bluetooth = object : BluetoothAccess {
        override val permission = this@OnboardingStoreTest.permission
        override suspend fun request(): BluetoothPermission = answer.also { permission.value = it }
        override fun openSettings() {
            settingsOpened++
        }
    }

    private var notificationAnswer = NotificationPermission.Granted
    private var notificationRequests = 0

    private val notifications = object : NotificationAccess {
        override val permission = MutableStateFlow(NotificationPermission.NotAsked)
        override val controlsLockScreenText = true
        override suspend fun request(): NotificationPermission {
            notificationRequests++
            return notificationAnswer.also { permission.value = it }
        }
        override fun openSettings() = Unit
    }

    private val identity = object : IdentityRepository {
        override val state = MutableStateFlow<IdentityState>(IdentityState.NeedsOnboarding)
        override suspend fun prepare(): IdentityKeysView {
            prepared++
            return IdentityKeysView("3F2A 9C1E", colorIndex = 5, qrText = "qr", defaultAvatar = fromKey)
        }
        override suspend fun finish(nickname: String, avatar: Avatar?) = finished.add(nickname to avatar)
        override suspend fun rename(nickname: String) = true
        override suspend fun setAvatar(avatar: Avatar) = true
    }

    private val shuffler = AvatarShuffler { size -> ByteArray(size) }

    private fun store() = OnboardingStoreFactory(DefaultStoreFactory(), identity, bluetooth, notifications, shuffler).create()

    private fun atIdentity() = store().also { store -> repeat(3) { store.accept(OnboardingStore.Intent.Primary) } }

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
    fun theStepsLeadToTheIdentityWithTheKeyAvatarAndStart() {
        val store = store()
        assertEquals(Step.Welcome, store.state.step)
        store.accept(OnboardingStore.Intent.Primary)
        store.accept(OnboardingStore.Intent.Primary)
        assertEquals(Step.Permissions, store.state.step)
        assertEquals(3, store.state.toModel().stepNumber)

        store.accept(OnboardingStore.Intent.Primary)
        assertEquals(Step.Identity, store.state.step)
        assertEquals(fromKey, store.state.toModel().avatar)
        assertEquals(1, prepared)

        store.accept(OnboardingStore.Intent.Secondary)
        assertEquals(Step.MyQrCode, store.state.step)
        store.accept(OnboardingStore.Intent.Back)
        assertEquals(Step.Identity, store.state.step)
        assertEquals(1, prepared, "the keys are made once")

        store.accept(OnboardingStore.Intent.ChangeNickname("  Ruslan "))
        assertEquals("R", store.state.toModel().initial)
        store.accept(OnboardingStore.Intent.Primary)
        assertEquals(listOf<Pair<String, Avatar?>>("  Ruslan " to null), finished, "nothing chosen, so nothing is stored")
    }

    @Test
    fun theChosenAvatarIsFinishedWithTheNickname() {
        val store = atIdentity()
        assertTrue(store.state.toModel().isDefaultAvatar)

        store.accept(OnboardingStore.Intent.ChooseAvatar(Avatar.Emoji(index = 5, color = 27)))
        assertEquals(Avatar.Emoji(index = 5, color = 27), store.state.toModel().avatar)
        assertFalse(store.state.toModel().isDefaultAvatar)

        store.accept(OnboardingStore.Intent.ChangeNickname("Ruslan"))
        store.accept(OnboardingStore.Intent.Primary)
        assertEquals(listOf<Pair<String, Avatar?>>("Ruslan" to Avatar.Emoji(index = 5, color = 27)), finished)
    }

    @Test
    fun backToTheDefaultIsNothingChosen() {
        val store = atIdentity()
        store.accept(OnboardingStore.Intent.ChooseAvatar(Avatar.Letter(2)))
        store.accept(OnboardingStore.Intent.ChooseAvatar(fromKey))

        assertNull(store.state.avatar)
        assertTrue(store.state.toModel().isDefaultAvatar)
    }

    @Test
    fun eachShuffleChangesTheAvatar() {
        val store = atIdentity()

        store.accept(OnboardingStore.Intent.ShuffleAvatar)
        val first = store.state.toModel().avatar
        assertNotEquals<Avatar?>(fromKey, first)

        store.accept(OnboardingStore.Intent.ShuffleAvatar)
        assertNotEquals(first, store.state.toModel().avatar)
        assertEquals(1, prepared)
    }

    @Test
    fun anEmptyNicknameShowsTheErrorUntilOneIsTyped() {
        val store = store()
        repeat(3) { store.accept(OnboardingStore.Intent.Primary) }

        store.accept(OnboardingStore.Intent.Primary)
        assertEquals(NicknameCheck.Empty, store.state.nicknameError)
        assertEquals("?", store.state.toModel().initial)
        assertTrue(finished.isEmpty())

        store.accept(OnboardingStore.Intent.ChangeNickname("S"))
        assertNull(store.state.nicknameError)
    }

    @Test
    fun aNumberSignIsNamedAsTheReasonUntilItIsGone() {
        val store = store()
        repeat(3) { store.accept(OnboardingStore.Intent.Primary) }
        store.accept(OnboardingStore.Intent.ChangeNickname("C#"))

        store.accept(OnboardingStore.Intent.Primary)
        assertEquals(NicknameCheck.HasNumberSign, store.state.toModel().nicknameError)
        assertTrue(finished.isEmpty())

        store.accept(OnboardingStore.Intent.ChangeNickname("C"))
        assertNull(store.state.nicknameError)
    }

    @Test
    fun android10WithLocationOffAsksForLocationThenContinues() {
        answer = BluetoothPermission.LocationOff
        val store = store()
        repeat(3) { store.accept(OnboardingStore.Intent.Primary) }
        assertEquals(Step.LocationOff, store.state.step)
        assertEquals(3, store.state.toModel().stepNumber)

        permission.value = BluetoothPermission.Granted // location turned on in the settings
        assertEquals(Step.Identity, store.state.step)
    }

    @Test
    fun refusedBluetoothBlocksUntilItIsAllowedInTheSettings() {
        answer = BluetoothPermission.Denied
        val store = store()
        repeat(3) { store.accept(OnboardingStore.Intent.Primary) }
        assertEquals(Step.BluetoothRefused, store.state.step)

        store.accept(OnboardingStore.Intent.Primary)
        assertEquals(1, settingsOpened)
        assertEquals(Step.BluetoothRefused, store.state.step)

        permission.value = BluetoothPermission.Granted // back from the settings
        assertEquals(Step.Identity, store.state.step)
        assertEquals(0, identity.let { finished.size })
    }

    @Test
    fun notificationsAreAskedOnceAfterBluetoothAndARefusalDoesNotBlock() {
        notificationAnswer = NotificationPermission.Denied
        val store = store()
        repeat(3) { store.accept(OnboardingStore.Intent.Primary) }
        assertEquals(Step.Identity, store.state.step)
        assertEquals(1, notificationRequests)

        store.accept(OnboardingStore.Intent.Back)
        store.accept(OnboardingStore.Intent.Primary)
        assertEquals(Step.Identity, store.state.step)
        assertEquals(1, notificationRequests)
    }

    @Test
    fun notificationsAreNotAskedWhileBluetoothIsRefused() {
        answer = BluetoothPermission.Denied
        val store = store()
        repeat(3) { store.accept(OnboardingStore.Intent.Primary) }

        assertEquals(Step.BluetoothRefused, store.state.step)
        assertEquals(0, notificationRequests)
    }
}
