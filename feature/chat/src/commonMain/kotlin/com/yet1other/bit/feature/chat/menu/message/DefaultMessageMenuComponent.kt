package com.yet1other.bit.feature.chat.menu.message

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.QuickReaction
import com.yet1other.bit.feature.chat.menu.message.MessageMenuComponent.MessageAction
import com.yet1other.bit.feature.chat.menu.message.MessageMenuComponent.Output
import dev.zacsweers.metro.Inject

/**
 * What the domain can do today: the quick reaction row (yours pressed) with its "+" for the emoji picker, Reply, Copy
 * (text), Info, Select and Delete. In Saved messages ([saved]): Copy, Select and Delete only, with no reaction row;
 * Reply and Info have nothing to say about a note that is never sent.
 */
internal class DefaultMessageMenuComponent(
    componentContext: ComponentContext,
    bubble: MessageMenuComponent.Bubble,
    mine: Set<String>,
    saved: Boolean,
    private val onOutput: (Output) -> Unit,
) : MessageMenuComponent, ComponentContext by componentContext {

    override val model: Value<MessageMenuComponent.Model> = MutableValue(
        MessageMenuComponent.Model(
            bubble = bubble,
            reactions = if (saved) {
                emptyList()
            } else {
                QuickReaction.entries.map { MessageMenuComponent.QuickChoice(it, mine = it.emoji in mine) }
            },
            moreReactions = !saved,
            actions = actionsOf(bubble, saved),
        ),
    )

    override fun onReactionClicked(reaction: QuickReaction) {
        if (model.value.reactions.isNotEmpty()) onOutput(Output.ReactionToggled(reaction))
    }

    override fun onMoreReactionsClicked() {
        if (model.value.moreReactions) onOutput(Output.MoreReactions)
    }

    override fun onActionClicked(action: MessageAction) {
        if (action in model.value.actions) onOutput(Output.ActionClicked(action))
    }

    override fun onDismissed() = onOutput(Output.Dismissed)

    companion object {
        internal fun actionsOf(bubble: MessageMenuComponent.Bubble, saved: Boolean = false): List<MessageAction> = listOfNotNull(
            MessageAction.Reply.takeUnless { saved },
            MessageAction.Copy.takeIf { bubble.body is ChatComponent.Body.Text },
            MessageAction.Forward.takeIf { bubble.body is ChatComponent.Body.Text },
            MessageAction.Info.takeUnless { saved },
            MessageAction.Select,
            MessageAction.Delete,
        )
    }
}

@Inject
internal class DefaultMessageMenuComponentFactory : MessageMenuComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        bubble: MessageMenuComponent.Bubble,
        mine: Set<String>,
        saved: Boolean,
        onOutput: (Output) -> Unit,
    ): MessageMenuComponent = DefaultMessageMenuComponent(componentContext, bubble, mine, saved, onOutput)
}
