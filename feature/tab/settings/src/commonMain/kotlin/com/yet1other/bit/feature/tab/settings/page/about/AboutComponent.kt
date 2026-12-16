package com.yet1other.bit.feature.tab.settings.page.about

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/**
 * C10 About subpage: Version, Protocol version, Open-source licenses and Source code. The licenses page is not in
 * the code yet (nothing generates the license list), so the Default leaves it out; the Source code row opens the
 * public repository.
 */
interface AboutComponent {
    val model: Value<Model>

    fun onBackClicked()

    /** Opens the open-source licenses. Only when [Model.hasLicenses]. */
    fun onLicensesClicked()

    data class Model(
        val version: String,
        val protocolVersion: Int,
        /** The "Open-source licenses" row. */
        val hasLicenses: Boolean,
        /** The "Source code" row; the UI opens it in the browser. Null: no row. */
        val sourceCodeUrl: String?,
    )

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onBack: () -> Unit): AboutComponent
    }
}
