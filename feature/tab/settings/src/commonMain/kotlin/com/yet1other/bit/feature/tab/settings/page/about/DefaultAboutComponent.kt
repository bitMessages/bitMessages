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

    override val model: Value<AboutComponent.Model> = MutableValue(
        AboutComponent.Model(
            version = settings.about.version,
            protocolVersion = settings.about.protocolVersion,
            hasLicenses = true,
            sourceCodeUrl = SOURCE_CODE_URL,
        ),
    )

    override fun onBackClicked() = onOutput(AboutComponent.Output.Back)

    override fun onLicensesClicked() = onOutput(AboutComponent.Output.OpenLicenses)
}

/** The public repository, GPL-3.0. The UI opens it in the browser, so the app needs no network permission for it. */
internal const val SOURCE_CODE_URL = "https://github.com/yet1other/bitMessage"

@Inject
internal class DefaultAboutComponentFactory(
    private val settings: SettingsRepository,
) : AboutComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (AboutComponent.Output) -> Unit,
    ): AboutComponent = DefaultAboutComponent(componentContext, settings, onOutput)
}
