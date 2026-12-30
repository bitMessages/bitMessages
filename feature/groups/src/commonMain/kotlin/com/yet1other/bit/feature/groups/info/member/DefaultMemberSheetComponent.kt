package com.yet1other.bit.feature.groups.info.member

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Item
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Model
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Output
import dev.zacsweers.metro.Inject

internal class DefaultMemberSheetComponent(
    componentContext: ComponentContext,
    model: Model,
    private val onOutput: (Output) -> Unit,
) : MemberSheetComponent, ComponentContext by componentContext {

    override val model: Value<Model> = MutableValue(model)

    override fun onItemClicked(item: Item) = onOutput(Output.ItemClicked(item))

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultMemberSheetComponentFactory : MemberSheetComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        model: Model,
        onOutput: (Output) -> Unit,
    ): MemberSheetComponent = DefaultMemberSheetComponent(componentContext, model, onOutput)
}
