package com.yet1other.bit.feature.chat.sheet.reactions

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.sheet.reactions.ReactionsComponent.Output
import com.yet1other.bit.feature.chat.sheet.reactions.ReactionsComponent.Row

/**
 * For Compose previews and UI tests: the design's "reaction-sheet" (you 6, Sam 1 on "Battery at 40%…"). Removing one of
 * yours updates the rows and reports [Output.Removed].
 */
class PreviewReactionsComponent(
    mine: List<String> = listOf("🙏", "🔥", "😂", "❤️", "🎉", "👀"),
    peer: List<String> = listOf("🙏"),
    body: ChatComponent.Body = ChatComponent.Body.Text("Battery at 40%. I stay near the tent."),
    private val onOutput: (Output) -> Unit = {},
) : ReactionsComponent {

    private var mine: List<String> = mine
    private val peer: List<String> = peer
    private val body: ChatComponent.Body = body
    private val current = MutableValue(modelOf())
    override val model: Value<ReactionsComponent.Model> = current

    override fun onRemoveClicked(emoji: String) {
        if (emoji !in mine) return
        mine = mine - emoji
        current.value = modelOf()
        onOutput(Output.Removed(emoji))
    }

    override fun onAddClicked() = onOutput(Output.AddReaction)

    override fun onDismissed() = onOutput(Output.Dismissed)

    private fun modelOf() =
        ReactionsComponent.Model(
            count = mine.size + peer.size,
            body = body,
            rows =
                listOfNotNull(
                    Row(
                            mine = true,
                            name = null,
                            initial = "R",
                            colorIndex = 4,
                            avatar = Avatar.Shape(index = 3, color = 9),
                            emoji = mine,
                        )
                        .takeIf { mine.isNotEmpty() },
                    Row(
                            mine = false,
                            name = PeerName("Sam K.", "7C41"),
                            initial = "S",
                            colorIndex = 5,
                            avatar = Avatar.Emoji(index = 5, color = 13),
                            emoji = peer,
                        )
                        .takeIf { peer.isNotEmpty() },
                ),
        )
}
