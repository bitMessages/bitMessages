package com.yet1other.bit.feature.tab.chats.sheet.newchat.message

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent

/**
 * The first step of [com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent]: New group, Scan QR code, and
 * the people to write to. Verified people first, those in reach on top, then the others who are in the area now. A tap
 * opens the chat. Nobody you blocked is here.
 */
interface NewMessageComponent {
    val model: Value<Model>

    fun onQueryChanged(query: String)

    fun onNewGroupClicked()

    /** Verify a friend who is near and start a chat. */
    fun onScanClicked()

    fun onPersonClicked(chat: ChatId)

    fun onBluetoothClicked()

    fun onCloseClicked()

    data class Model(
        val query: String,
        /** New group and Scan QR code stand over the people; not while they are searched. */
        val hasActions: Boolean,
        val verified: List<Person>,
        /** Not verified, and in the area now. */
        val inArea: List<Person>,
        /** Why nobody nearby is shown, with a button; null while they are, and during a search. */
        val bluetooth: ChatsComponent.Bluetooth?,
        val empty: Empty?,
    )

    data class Person(
        val chat: ChatId,
        val name: PeerName,
        val avatar: Avatar,
        val verified: Boolean,
        val reach: PersonReach,
    )

    enum class Empty {
        NoOne,
        NoResults,
    }

    sealed interface Output {
        data object Close : Output

        data object NewGroup : Output

        data object ScanCode : Output

        data object FixBluetooth : Output

        data class OpenChat(val id: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            bluetooth: Value<ChatsComponent.Bluetooth>,
            onOutput: (Output) -> Unit,
        ): NewMessageComponent
    }
}
