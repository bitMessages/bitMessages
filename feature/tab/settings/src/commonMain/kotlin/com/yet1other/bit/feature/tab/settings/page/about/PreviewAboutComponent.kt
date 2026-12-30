package com.yet1other.bit.feature.tab.settings.page.about

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value

/** For Compose previews and UI tests: every row of the design. */
class PreviewAboutComponent(
    model: AboutComponent.Model =
        AboutComponent.Model(
            version = "1.0",
            protocolVersion = 1,
            privacyPolicyUrl = "https://example.org/bitmessage/privacy",
            hasLicenses = true,
            sourceCodeUrl = "https://example.org/bitmessage",
        ),
) : AboutComponent {
    override val model: Value<AboutComponent.Model> = MutableValue(model)

    override fun onBackClicked() = Unit

    override fun onLicensesClicked() = Unit
}
