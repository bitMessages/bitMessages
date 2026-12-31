package com.yet1other.bit.feature.chat.sheet.forward

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.Output
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.Target
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.TargetKind
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.TargetReach
import kotlinx.coroutines.CompletableDeferred

/**
 * For Compose previews and UI tests: Nino (checked), Mariam Beridze, Levan (out of range) and Camp B. [photo]: the
 * "forward-photo" frame, where Levan is not available and Camp B reaches 4 members in range.
 */
class PreviewForwardComponent(
    photo: Boolean = false,
    private val onOutput: (Output) -> Unit = {},
) : ForwardComponent {

    private val body: ChatComponent.Body =
        if (photo) {
            ChatComponent.Body.File(
                name = "IMG_2041.jpg",
                bytes = 800_000,
                photo = true,
                transport = null,
                transfer = null,
            )
        } else {
            ChatComponent.Body.Text("Battery at 40%. I stay near the tent.")
        }

    private val all: List<Target> =
        listOf(
            Target(
                ChatId(11),
                TargetKind.Person,
                "Nino",
                "N",
                3,
                TargetReach.Nearby,
                available = true,
                checked = true,
                peer = PeerName("Nino", "62A4"),
                avatar = Avatar.Shape(index = 43, color = 22),
            ),
            Target(
                ChatId(12),
                TargetKind.Person,
                "Mariam Beridze",
                "M",
                0,
                TargetReach.Nearby,
                available = true,
                checked = false,
                peer = PeerName("Mariam Beridze", "C7E1"),
                avatar = Avatar.Shape(index = 17, color = 0),
            ),
            if (photo) {
                Target(
                    ChatId(13),
                    TargetKind.Person,
                    "Levan",
                    "L",
                    2,
                    TargetReach.PhotosOnlyNearby,
                    available = false,
                    checked = false,
                    peer = PeerName("Levan", "0D44"),
                    avatar = Avatar.Letter(color = 11),
                )
            } else {
                Target(
                    ChatId(13),
                    TargetKind.Person,
                    "Levan",
                    "L",
                    2,
                    TargetReach.WaitsInOutbox,
                    available = true,
                    checked = false,
                    peer = PeerName("Levan", "0D44"),
                    avatar = Avatar.Letter(color = 11),
                )
            },
            Target(
                ChatId(14),
                TargetKind.Group,
                "Camp B",
                "CB",
                6,
                if (photo) TargetReach.MembersInRange(4) else TargetReach.Members(8),
                available = true,
                checked = false,
            ),
        )

    private var checked: Set<ChatId> = all.filter { it.checked }.map { it.chat }.toSet()
    private val current = MutableValue(modelOf(""))
    override val model: Value<ForwardComponent.Model> = current

    override fun onQueryChanged(query: String) {
        current.value = modelOf(query)
    }

    override fun onTargetClicked(chat: ChatId) {
        if (all.none { it.chat == chat && it.available }) return
        checked = if (chat in checked) checked - chat else checked + chat
        current.value = modelOf(current.value.query)
    }

    override fun onSendClicked() {
        if (checked.isEmpty()) return
        val result =
            ForwardResult(chats = checked.size, asked = checked.size, stored = checked.size, toSavedOnly = false)
        onOutput(Output.Sent(CompletableDeferred(result)))
    }

    override fun onDismissed() = onOutput(Output.Dismissed)

    private fun modelOf(query: String): ForwardComponent.Model {
        val q = query.trim()
        return ForwardComponent.Model(
            body = body,
            query = query,
            targets =
                all.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
                    .map { it.copy(checked = it.chat in checked) },
            checked = checked.size,
            canSend = checked.isNotEmpty(),
        )
    }
}
