package com.yet1other.bit.feature.groups.info.member

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent.Item
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent.Output
import dev.zacsweers.metro.Inject

internal class DefaultMemberMenuComponent(
    componentContext: ComponentContext,
    name: PeerName,
    items: List<Item>,
    private val onOutput: (Output) -> Unit,
) : MemberMenuComponent, ComponentContext by componentContext {

    override val model: Value<MemberMenuComponent.Model> = MutableValue(MemberMenuComponent.Model(name, items))

    override fun onItemClicked(item: Item) = onOutput(Output.ItemClicked(item))

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultMemberMenuComponentFactory : MemberMenuComponent.Factory {
    override fun invoke(componentContext: ComponentContext, name: PeerName, items: List<Item>, onOutput: (Output) -> Unit): MemberMenuComponent =
        DefaultMemberMenuComponent(componentContext, name, items, onOutput)
}
