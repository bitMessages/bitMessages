package com.yet1other.bit.feature.tab.settings.dialog.choice

import com.arkivanov.decompose.value.Value

/**
 * A choice dialog for one setting: a title, an optional description, radio options, Cancel and OK. The value changes
 * only on OK. Settings uses it for each choice of Data and storage; the parent's Dialog type says which, so the UI
 * picks the title and option labels.
 */
interface ChoiceComponent<T : Any> {
    val model: Value<Model<T>>

    fun onOptionSelected(option: T)

    fun onConfirmClicked()

    fun onCancelClicked()

    data class Model<T : Any>(
        val options: List<T>,
        val selected: T,
    )

    sealed interface Output<out T : Any> {
        data class Confirmed<out T : Any>(val value: T) : Output<T>

        data object Cancelled : Output<Nothing>
    }
}
