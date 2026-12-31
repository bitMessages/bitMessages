package com.yet1other.bit.feature.tab.chats.sheet.newchat

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.groups.name.GroupNameComponent
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent

/**
 * The sheet behind the create button (NewChat7 board, ADR-061): somebody to write to, the QR code of a friend, or a new
 * group in three more steps. Back goes one step; a drag down, the scrim and Close end all of it. What was chosen for
 * the group outlives the process and a way back to the first step.
 */
interface NewChatComponent {
    val stack: Value<ChildStack<*, Step>>

    /** One step back; on the first step the sheet closes. */
    fun onBackClicked()

    /** While a group is being made it waits for that: then [Output.OpenChat] or [Output.NotSaved] ends it. */
    fun onCloseClicked()

    sealed interface Step {
        class Message(val component: NewMessageComponent) : Step

        class People(val component: GroupPeopleComponent) : Step

        class Name(val component: GroupNameComponent) : Step

        class Avatar(val component: AvatarPickerComponent) : Step

        class Scan(val component: ScanCodeComponent) : Step
    }

    sealed interface Output {
        data object Close : Output

        /** The chat with a person, or the group that was made. */
        data class OpenChat(val id: ChatId) : Output

        /** The group could not be made, and the sheet was closed before it could say so. */
        data object NotSaved : Output

        /** The button of the Bluetooth note, as [ChatsComponent.onBluetoothActionClicked]. */
        data object FixBluetooth : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            bluetooth: Value<ChatsComponent.Bluetooth>,
            onOutput: (Output) -> Unit,
        ): NewChatComponent
    }
}
