package com.yet1other.bit.feature.groups.info.remove

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent.Model
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent.Output

/** For Compose previews and UI tests. */
class PreviewRemoveMemberComponent(model: Model, private val onOutput: (Output) -> Unit = {}) : RemoveMemberComponent {
    override val model: Value<Model> = MutableValue(model)

    override fun onRemoveClicked() = onOutput(Output.Removed)

    override fun onCancelClicked() = onOutput(Output.Cancelled)
}
