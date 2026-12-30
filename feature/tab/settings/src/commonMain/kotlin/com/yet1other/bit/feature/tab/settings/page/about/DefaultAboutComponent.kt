package com.yet1other.bit.feature.tab.settings.page.about

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.settings.SettingsRepository
import dev.zacsweers.metro.Inject

/** Fixed values, so no store. The licenses list is a bundled resource, so the row is always there. */
internal class DefaultAboutComponent(
    componentContext: ComponentContext,
    settings: SettingsRepository,
    private val onOutput: (AboutComponent.Output) -> Unit,
) : AboutComponent, ComponentContext by componentContext {

    override val model: Value<AboutComponent.Model> =
        MutableValue(
            AboutComponent.Model(
                version = settings.about.version,
                protocolVersion = settings.about.protocolVersion,
                privacyPolicyUrl = PRIVACY_POLICY_URL,
                hasLicenses = true,
                sourceCodeUrl = SOURCE_CODE_URL,
            ),
        )

    override fun onBackClicked() = onOutput(AboutComponent.Output.Back)

    override fun onLicensesClicked() = onOutput(AboutComponent.Output.OpenLicenses)
}

/** The public repository, GPL-3.0. The UI opens it in the browser, so the app needs no network permission for it. */
internal const val SOURCE_CODE_URL = "https://github.com/bitMessages/bitMessages"

/** The privacy policy in the public repository, the same page the stores link to. Opened like [SOURCE_CODE_URL]. */
internal const val PRIVACY_POLICY_URL = "$SOURCE_CODE_URL/blob/main/PRIVACY.md"

@Inject
internal class DefaultAboutComponentFactory(
    private val settings: SettingsRepository,
) : AboutComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (AboutComponent.Output) -> Unit,
    ): AboutComponent = DefaultAboutComponent(componentContext, settings, onOutput)
}
