package com.yet1other.bit.feature.groups.leave

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent.Model
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent.Output

/** For Compose previews and UI tests. */
class PreviewLeaveGroupComponent(model: Model = Model(name = "Camp B"), private val onOutput: (Output) -> Unit = {}) :
    LeaveGroupComponent {
    override val model: Value<Model> = MutableValue(model)

    override fun onLeaveClicked() = onOutput(Output.Left)

    override fun onCancelClicked() = onOutput(Output.Cancelled)
}
