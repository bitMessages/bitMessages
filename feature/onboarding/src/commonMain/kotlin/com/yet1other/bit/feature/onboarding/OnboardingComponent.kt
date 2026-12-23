package com.yet1other.bit.feature.onboarding

import com.yet1other.bit.domain.identity.NicknameCheck
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/**
 * C1 onboarding: welcome, how messages travel, permissions (Bluetooth refused blocks), create identity (colour
 * from the key, nickname), and "my QR code". The identity is finished when the person taps Start; the root
 * follows the identity state and leaves onboarding by itself.
 */
interface OnboardingComponent {
    val model: Value<Model>

    fun onPrimaryClicked()

    fun onSecondaryClicked()

    fun onBackClicked()

    fun onNicknameChanged(text: String)

    /** "Add photo" under the avatar on the identity step. Only when [Model.canAddPhoto]. */
    fun onAddPhotoClicked()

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
        /** First letter of the nickname, "?" without one. */
        val initial: String,
        /** Identity colour 0..7 once the keys exist (fingerprint[0] mod 8). */
        val colorIndex: Int?,
        val fingerprint: String,
        val qrText: String,
        /** Waiting for the system prompt or the vault. */
        val busy: Boolean,
        /** The "Add photo" button on the identity step: profile photos come with ADR-016 (M7). */
        val canAddPhoto: Boolean,
    )

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext): OnboardingComponent
    }
}
