package com.yet1other.bit.feature.tab.settings.page.licenses

import com.arkivanov.decompose.ComponentContext

/**
 * Open-source licenses, opened from About: every library that ships in the app with its version, licenses and
 * full notice text. The list is a bundled resource (core:resources `loadLibraries`, written by the AboutLibraries
 * Gradle plugin) that the UI reads itself, so the component has no state and no store.
 */
interface LicensesComponent {
    fun onBackClicked()

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onBack: () -> Unit): LicensesComponent
    }
}
