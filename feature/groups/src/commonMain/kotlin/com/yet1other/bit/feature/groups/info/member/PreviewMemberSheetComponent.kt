package com.yet1other.bit.feature.groups.info.member

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Item
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Model
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Output

/** For Compose previews and UI tests. */
class PreviewMemberSheetComponent(model: Model, private val onOutput: (Output) -> Unit = {}) : MemberSheetComponent {
    override val model: Value<Model> = MutableValue(model)

    override fun onItemClicked(item: Item) = onOutput(Output.ItemClicked(item))

    override fun onDismissed() = onOutput(Output.Dismissed)
}
