package com.yet1other.bit.feature.chat.menu.link

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.menu.link.LinkMenuComponent.Output

/** For Compose previews and UI tests. */
class PreviewLinkMenuComponent(
    link: LinkMenuComponent.Model = LinkMenuComponent.Model("example.com/map", "https://example.com/map"),
    private val onOutput: (Output) -> Unit = {},
) : LinkMenuComponent {
    override val model: Value<LinkMenuComponent.Model> = MutableValue(link)

    override fun onOpenClicked() = onOutput(Output.Dismissed)

    override fun onCopyClicked() = onOutput(Output.Copied)

    override fun onDismissed() = onOutput(Output.Dismissed)
}
