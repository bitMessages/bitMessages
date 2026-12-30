package com.yet1other.bit.feature.tab.settings.dialog.choice

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value

/** For Compose previews and UI tests: [options] with [selected] checked; selecting moves the check. */
class PreviewChoiceComponent<T : Any>(options: List<T>, selected: T) : ChoiceComponent<T> {
    private val state = MutableValue(ChoiceComponent.Model(options, selected))

    override val model: Value<ChoiceComponent.Model<T>> = state

    override fun onOptionSelected(option: T) {
        state.value = state.value.copy(selected = option)
    }

    override fun onConfirmClicked() = Unit

    override fun onCancelClicked() = Unit
}
