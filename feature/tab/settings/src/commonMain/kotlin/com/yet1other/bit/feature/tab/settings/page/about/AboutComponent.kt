package com.yet1other.bit.feature.tab.settings.page.about

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/**
 * C10 About subpage: Version, Protocol version, Privacy policy, Open-source licenses and Source code. The licenses
 * row opens the licenses page through [Output.OpenLicenses]; Privacy policy and Source code open in the browser.
 */
interface AboutComponent {
    val model: Value<Model>

    fun onBackClicked()

    /** Opens the open-source licenses. Only when [Model.hasLicenses]. */
    fun onLicensesClicked()

    data class Model(
        val version: String,
        val protocolVersion: Int,
        /** The "Privacy policy" row; the UI opens it in the browser. */
        val privacyPolicyUrl: String,
        /** The "Open-source licenses" row. */
        val hasLicenses: Boolean,
        /** The "Source code" row; the UI opens it in the browser. Null: no row. */
        val sourceCodeUrl: String?,
    )

    sealed interface Output {
        data object Back : Output

        /** The parent opens the licenses page. */
        data object OpenLicenses : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): AboutComponent
    }
}
