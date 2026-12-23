package com.yet1other.bit.feature.onboarding.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.feature.avatar.AvatarShuffler
import com.yet1other.bit.feature.onboarding.OnboardingComponent.Step
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class OnboardingStoreFactory(
    private val storeFactory: StoreFactory,
    private val identity: IdentityRepository,
    private val bluetooth: BluetoothAccess,
    private val notifications: NotificationAccess,
    private val shuffler: AvatarShuffler,
) {
    fun create(): OnboardingStore =
        object : OnboardingStore, Store<OnboardingStore.Intent, OnboardingStore.State, Nothing> by storeFactory.create(
            name = "OnboardingStore",
            initialState = OnboardingStore.State(),
            bootstrapper = SimpleBootstrapper(OnboardingStore.Action.ObservePermission),
            executorFactory = { ExecutorImpl() },
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<OnboardingStore.Intent, OnboardingStore.Action, OnboardingStore.State, OnboardingStore.Msg, Nothing>() {

        override fun executeAction(action: OnboardingStore.Action) {
            // Back from the system settings with Bluetooth allowed: leave the blocking screen.
            scope.launch {
                bluetooth.permission.collect { permission ->
                    val step = state().step
                    if (permission == BluetoothPermission.Granted && (step == Step.BluetoothRefused || step == Step.LocationOff)) toIdentity()
                    if (permission == BluetoothPermission.LocationOff && step == Step.BluetoothRefused) {
                        dispatch(OnboardingStore.Msg.StepChanged(Step.LocationOff))
                    }
                }
            }
        }

        override fun executeIntent(intent: OnboardingStore.Intent) {
            val state = state()
            if (state.busy) return
            when (intent) {
                is OnboardingStore.Intent.ChangeNickname -> {
                    dispatch(OnboardingStore.Msg.NicknameChanged(intent.text))
                    if (state.nicknameError != null && Nickname.check(intent.text) is NicknameCheck.Valid) {
                        dispatch(OnboardingStore.Msg.NicknameError(null))
                    }
                }
                is OnboardingStore.Intent.ChooseAvatar -> choose(intent.avatar)
                OnboardingStore.Intent.ShuffleAvatar ->
                    (state.avatar ?: state.keys?.defaultAvatar)?.let { choose(shuffler.shuffled(it)) }
                OnboardingStore.Intent.Primary -> when (state.step) {
                    Step.Welcome -> dispatch(OnboardingStore.Msg.StepChanged(Step.HowItWorks))
                    Step.HowItWorks -> dispatch(OnboardingStore.Msg.StepChanged(Step.Permissions))
                    Step.Permissions -> askBluetooth()
                    Step.BluetoothRefused -> bluetooth.openSettings()
                    Step.LocationOff -> bluetooth.openLocationSettings()
                    Step.Identity, Step.MyQrCode -> start()
                }
                OnboardingStore.Intent.Secondary -> if (state.step == Step.Identity) {
                    dispatch(OnboardingStore.Msg.StepChanged(Step.MyQrCode))
                }
                OnboardingStore.Intent.Back -> back(state.step)?.let { dispatch(OnboardingStore.Msg.StepChanged(it)) }
            }
        }

        /** The default is kept as "nothing chosen": it is never stored (ADR-055 §8). */
        private fun choose(avatar: Avatar) =
            dispatch(OnboardingStore.Msg.AvatarChosen(avatar.takeIf { it != state().keys?.defaultAvatar }))

        private fun askBluetooth() {
            dispatch(OnboardingStore.Msg.Busy(true))
            scope.launch {
                val result = bluetooth.request()
                if (result == BluetoothPermission.Granted) askNotifications()
                dispatch(OnboardingStore.Msg.Busy(false))
                when (result) {
                    BluetoothPermission.Granted -> toIdentity()
                    BluetoothPermission.LocationOff -> dispatch(OnboardingStore.Msg.StepChanged(Step.LocationOff))
                    BluetoothPermission.Denied, BluetoothPermission.NotAsked -> dispatch(OnboardingStore.Msg.StepChanged(Step.BluetoothRefused))
                }
            }
        }

        /** Optional, so once and with no step of its own: a refusal is changed on the Notifications page (ADR-058). */
        private suspend fun askNotifications() {
            if (notifications.permission.value == NotificationPermission.NotAsked) notifications.request()
        }

        /** Step 4 shows the avatar of the key, so the keys are made when it opens (ADR-005: only here). */
        private fun toIdentity() {
            dispatch(OnboardingStore.Msg.StepChanged(Step.Identity))
            if (state().keys != null) return
            dispatch(OnboardingStore.Msg.Busy(true))
            scope.launch {
                identity.prepare()?.let { dispatch(OnboardingStore.Msg.KeysReady(it)) }
                dispatch(OnboardingStore.Msg.Busy(false))
            }
        }

        private fun start() {
            val state = state()
            val check = Nickname.check(state.nickname)
            if (check !is NicknameCheck.Valid) {
                dispatch(OnboardingStore.Msg.NicknameError(check))
                if (state.step == Step.MyQrCode) dispatch(OnboardingStore.Msg.StepChanged(Step.Identity))
                return
            }
            dispatch(OnboardingStore.Msg.Busy(true))
            scope.launch {
                // Success moves the identity to Ready and the root leaves onboarding.
                if (!identity.finish(state.nickname, state.avatar)) dispatch(OnboardingStore.Msg.Busy(false))
            }
        }

        private fun back(step: Step): Step? = when (step) {
            Step.Welcome -> null
            Step.HowItWorks -> Step.Welcome
            Step.Permissions -> Step.HowItWorks
            Step.BluetoothRefused, Step.LocationOff, Step.Identity -> Step.Permissions
            Step.MyQrCode -> Step.Identity
        }
    }

    private object ReducerImpl : Reducer<OnboardingStore.State, OnboardingStore.Msg> {
        override fun OnboardingStore.State.reduce(msg: OnboardingStore.Msg): OnboardingStore.State =
            when (msg) {
                is OnboardingStore.Msg.StepChanged -> copy(step = msg.step)
                is OnboardingStore.Msg.NicknameChanged -> copy(nickname = msg.text)
                is OnboardingStore.Msg.NicknameError -> copy(nicknameError = msg.reason)
                is OnboardingStore.Msg.KeysReady -> copy(keys = msg.keys)
                is OnboardingStore.Msg.AvatarChosen -> copy(avatar = msg.avatar)
                is OnboardingStore.Msg.Busy -> copy(busy = msg.on)
            }
    }
}
