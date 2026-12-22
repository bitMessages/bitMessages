package com.yet1other.bit.feature.onboarding

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value

/** For Compose previews and UI tests. */
class PreviewOnboardingComponent(step: OnboardingComponent.Step = OnboardingComponent.Step.Welcome) : OnboardingComponent {
    override val model: Value<OnboardingComponent.Model> = MutableValue(
        OnboardingComponent.Model(
            step = step,
            stepNumber = 1,
            canGoBack = step != OnboardingComponent.Step.Welcome,
            nickname = "Ruslan",
            nicknameError = null,
            initial = "R",
            colorIndex = 4,
            fingerprint = "3F2A 9C1E 77B0 D45A 0E8C 21F7 B9A3 6D0C",
            qrText = "bitmessage:fp:3f2a9c1e77b0d45a0e8c21f7b9a36d0c",
            busy = false,
            canAddPhoto = true,
        ),
    )
    override fun onPrimaryClicked() = Unit
    override fun onSecondaryClicked() = Unit
    override fun onBackClicked() = Unit
    override fun onNicknameChanged(text: String) = Unit
    override fun onAddPhotoClicked() = Unit
}
