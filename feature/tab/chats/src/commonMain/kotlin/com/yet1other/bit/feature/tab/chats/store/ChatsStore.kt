package com.yet1other.bit.feature.tab.chats.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ModelState
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.feature.tab.chats.ChatsComponent.SectionKind

internal interface ChatsStore : Store<ChatsStore.Intent, ChatsStore.State, Nothing> {

    sealed interface Intent {
        data class Search(val query: String) : Intent

        data class ToggleSection(val kind: SectionKind) : Intent

        /** The Bluetooth card's button: ask for the permission, or open the system page that fixes it. */
        data object FixBluetooth : Intent
    }

    data class State(
        val chats: List<ChatSummary> = emptyList(),
        val query: String = "",
        val permission: BluetoothPermission = BluetoothPermission.NotAsked,
        /** Collapsible sections the user closed. */
        val collapsed: Set<SectionKind> = emptySet(),
        /** Phones in the Live area now; null until the Live area reports. */
        val liveInArea: Int? = null,
        /** The assistant's built-in model, its state, and whether it is turned on (ADR-051). */
        val assistantModel: BuiltInModel? = null,
        val assistantState: ModelState = ModelState.Checking,
        val assistantOn: Boolean = false,
    )

    sealed interface Action {
        data object ObserveChats : Action
        data object ObservePermission : Action
        data object ObserveLiveArea : Action
        data object ObserveAssistant : Action
    }

    sealed interface Msg {
        data class ChatsLoaded(val chats: List<ChatSummary>) : Msg
        data class PermissionChanged(val permission: BluetoothPermission) : Msg
        data class QueryChanged(val query: String) : Msg
        data class SectionToggled(val kind: SectionKind) : Msg
        data class LiveAreaChanged(val inArea: Int) : Msg
        data class AssistantChanged(val on: Boolean, val state: ModelState) : Msg
    }
}
