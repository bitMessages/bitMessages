package com.yet1other.bit.feature.tab.settings.page.licenses

import com.arkivanov.decompose.ComponentContext
import dev.zacsweers.metro.Inject

internal class DefaultLicensesComponent(
    componentContext: ComponentContext,
    private val onBack: () -> Unit,
) : LicensesComponent, ComponentContext by componentContext {
    override fun onBackClicked() = onBack()
}

@Inject
internal class DefaultLicensesComponentFactory : LicensesComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onBack: () -> Unit): LicensesComponent =
        DefaultLicensesComponent(componentContext, onBack)
}
