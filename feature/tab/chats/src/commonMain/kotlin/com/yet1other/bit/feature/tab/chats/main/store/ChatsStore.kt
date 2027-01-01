package com.yet1other.bit.feature.tab.chats.main.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.chat.model.ChatDraft
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.ChatAction

internal interface ChatsStore : Store<ChatsStore.Intent, ChatsStore.State, ChatsStore.Label> {

    sealed interface Intent {
        data class Search(val query: String) : Intent

        /** The Bluetooth card's button: ask for the permission, or open the system page that fixes it. */
        data object FixBluetooth : Intent

        /** The Live area's row: [Label.OpenChat] with its chat. */
        data object OpenLiveArea : Intent

        /** Long press, or a tap while selecting: adds or removes a private chat; the last one out ends selection. */
        data class ToggleSelected(val id: ChatId) : Intent

        data object ClearSelection : Intent

        /** A swipe or a custom action on one row. */
        data class Act(val id: ChatId, val action: ChatAction) : Intent

        /** The selection bar: on every selected chat, then selection ends. */
        data class ActOnSelection(val action: ChatAction) : Intent
    }

    data class State(
        val chats: List<ChatSummary> = emptyList(),
        val query: String = "",
        val permission: BluetoothPermission = BluetoothPermission.NotAsked,
        /** The Live area now, with the switch of Bluetooth; null until it reports. */
        val area: LiveArea? = null,
        /** The Saved messages row; null until it loads. */
        val saved: SavedSummary? = null,
        /** Selected private chats; empty when not selecting. */
        val selection: Set<ChatId> = emptySet(),
        /** Chats whose peer is typing now. */
        val typing: Set<ChatId> = emptySet(),
        /** What was not sent, of every kind of chat. */
        val drafts: Map<ChatId, ChatDraft> = emptyMap(),
        /** Who this phone talks with in a call. */
        val inCallWith: OngoingCall.With? = null,
    )

    sealed interface Label {
        data class OpenChat(val id: ChatId) : Label

        /** The phone could not store the change; the rows still show what is stored. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object ObserveChats : Action

        data object ObservePermission : Action

        data object ObserveLiveArea : Action

        data object ObserveSaved : Action

        data object ObserveTyping : Action

        data object ObserveDrafts : Action

        data object ObserveCall : Action
    }

    sealed interface Msg {
        data class ChatsLoaded(val chats: List<ChatSummary>) : Msg

        data class PermissionChanged(val permission: BluetoothPermission) : Msg

        data class QueryChanged(val query: String) : Msg

        data class LiveAreaChanged(val area: LiveArea) : Msg

        data class SavedLoaded(val saved: SavedSummary) : Msg

        data class TypingChanged(val typing: Set<ChatId>) : Msg

        data class DraftsChanged(val drafts: Map<ChatId, ChatDraft>) : Msg

        data class InCallChanged(val with: OngoingCall.With?) : Msg

        data class SelectionChanged(val selection: Set<ChatId>) : Msg
    }
}
