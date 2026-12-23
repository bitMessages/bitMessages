package com.yet1other.bit.feature.onboarding

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent

/**
 * C1 onboarding: welcome, how messages travel, permissions (Bluetooth refused blocks), create identity (avatar,
 * nickname), and "my QR code". The identity is finished when the person taps Start; the root
 * follows the identity state and leaves onboarding by itself.
 */
interface OnboardingComponent {
    val model: Value<Model>
    val sheetSlot: Value<ChildSlot<*, Sheet>>

    fun onPrimaryClicked()

    fun onSecondaryClicked()

    fun onBackClicked()

    fun onNicknameChanged(text: String)

    /** "Change" next to the avatar on the identity step: opens the avatar picker. */
    fun onAvatarClicked()

    /** "Shuffle" next to the avatar: another picture and colour at once, without the picker. */
    fun onShuffleClicked()

    /** [LocationOff]: Android 10 and 11, the permission is granted but location services are off. */
    enum class Step { Welcome, HowItWorks, Permissions, BluetoothRefused, LocationOff, Identity, MyQrCode }

    data class Model(
        val step: Step,
        /** "Step N of 4". */
        val stepNumber: Int,
        val canGoBack: Boolean,
        val nickname: String,
        /** The person tapped Start with an empty nickname. */
        /** Why the nickname cannot be used; null while there is nothing to say. */
        val nicknameError: NicknameCheck?,
        /** What an avatar of the kind Letter shows: the first letter of the nickname, "?" without one. */
        val initial: String,
        /** The chosen avatar, or the one made from the key; null until the keys exist. */
        val avatar: Avatar?,
        /** Nothing was chosen: [avatar] is the one made from the key. */
        val isDefaultAvatar: Boolean,
        val fingerprint: String,
        val qrText: String,
        /** Waiting for the system prompt or the vault. */
        val busy: Boolean,
    )

    sealed interface Sheet {
        data class AvatarPicker(val component: AvatarPickerComponent) : Sheet
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext): OnboardingComponent
    }
}
