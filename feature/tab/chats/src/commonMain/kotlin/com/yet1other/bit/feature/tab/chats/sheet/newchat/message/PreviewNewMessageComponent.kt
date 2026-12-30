package com.yet1other.bit.feature.tab.chats.sheet.newchat.message

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.groups.person.SeenTime
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent.Empty
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent.Output
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent.Person

/** For Compose previews and UI tests: the board's people, or [empty]; without Bluetooth nobody is nearby. */
class PreviewNewMessageComponent(
    query: String = "",
    bluetooth: Bluetooth = Bluetooth.On,
    empty: Empty? = null,
    private val onOutput: (Output) -> Unit = {},
) : NewMessageComponent {

    private val near = if (bluetooth == Bluetooth.On) PersonReach.Nearby else PersonReach.Seen(SeenTime.Today("14:10"))

    private val state =
        MutableValue(
            NewMessageComponent.Model(
                query = query,
                hasActions = query.isEmpty(),
                verified =
                    if (empty != null) emptyList()
                    else
                        listOf(
                            person("Mariam", 0x4821, near),
                            person("Sam", 0x7C41, near),
                            person("Levan", 0x1290, PersonReach.Seen(SeenTime.Today("13:05"))),
                        ),
                inArea =
                    if (empty != null || bluetooth != Bluetooth.On) emptyList()
                    else
                        listOf(
                            person("Dato", 0x2208, near, verified = false),
                            person("Nino", 0x5512, near, verified = false),
                        ),
                bluetooth = bluetooth.takeIf { it != Bluetooth.On && query.isEmpty() },
                empty = empty,
            ),
        )
    override val model: Value<NewMessageComponent.Model> = state

    override fun onQueryChanged(query: String) {
        state.value = state.value.copy(query = query, hasActions = query.isBlank())
    }

    override fun onNewGroupClicked() = onOutput(Output.NewGroup)

    override fun onScanClicked() = onOutput(Output.ScanCode)

    override fun onPersonClicked(chat: ChatId) = onOutput(Output.OpenChat(chat))

    override fun onBluetoothClicked() = onOutput(Output.FixBluetooth)

    override fun onCloseClicked() = onOutput(Output.Close)

    private fun person(nickname: String, code: Long, reach: PersonReach, verified: Boolean = true): Person {
        val id = PeerId(code shl 48)
        return Person(
            ChatId(code),
            PeerName(nickname, id.code),
            Avatar.Shape(index = (code % 50).toInt(), color = id.colorIndex),
            verified,
            reach,
        )
    }
}
