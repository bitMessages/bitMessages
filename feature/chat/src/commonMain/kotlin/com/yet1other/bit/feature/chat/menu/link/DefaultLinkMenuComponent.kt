package com.yet1other.bit.feature.chat.menu.link

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.menu.link.LinkMenuComponent.Output
import dev.zacsweers.metro.Inject

internal class DefaultLinkMenuComponent(
    componentContext: ComponentContext,
    link: LinkMenuComponent.Model,
    private val onOutput: (Output) -> Unit,
) : LinkMenuComponent, ComponentContext by componentContext {

    override val model: Value<LinkMenuComponent.Model> = MutableValue(link)

    override fun onOpenClicked() = onOutput(Output.Dismissed)

    override fun onCopyClicked() = onOutput(Output.Copied)

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultLinkMenuComponentFactory : LinkMenuComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        link: LinkMenuComponent.Model,
        onOutput: (Output) -> Unit,
    ): LinkMenuComponent = DefaultLinkMenuComponent(componentContext, link, onOutput)
}
