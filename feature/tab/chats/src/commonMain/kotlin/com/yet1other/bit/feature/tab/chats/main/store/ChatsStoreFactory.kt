package com.yet1other.bit.feature.tab.chats.main.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.chat.ChatDraftRepository
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveAreaRepository
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.ChatAction
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Inject
internal class ChatsStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
    private val bluetooth: BluetoothAccess,
    private val live: LiveAreaRepository,
    private val saved: SavedMessagesRepository,
    private val drafts: ChatDraftRepository,
    private val calls: CallRepository,
) {
    fun create(): ChatsStore =
        object :
            ChatsStore,
            Store<ChatsStore.Intent, ChatsStore.State, ChatsStore.Label> by storeFactory.create(
                name = "ChatsStore",
                initialState = ChatsStore.State(permission = bluetooth.permission.value),
                bootstrapper =
                    SimpleBootstrapper(
                        ChatsStore.Action.ObserveChats,
                        ChatsStore.Action.ObservePermission,
                        ChatsStore.Action.ObserveLiveArea,
                        ChatsStore.Action.ObserveSaved,
                        ChatsStore.Action.ObserveTyping,
                        ChatsStore.Action.ObserveDrafts,
                        ChatsStore.Action.ObserveCall,
                    ),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<ChatsStore.Intent, ChatsStore.Action, ChatsStore.State, ChatsStore.Msg, ChatsStore.Label>() {
        private val nearby = MutableStateFlow(emptySet<ChatId>())

        override fun executeAction(action: ChatsStore.Action) {
            when (action) {
                ChatsStore.Action.ObserveChats ->
                    scope.launch {
                        chats.chats().collect {
                            dispatch(ChatsStore.Msg.ChatsLoaded(it))
                            nearby.value = it.nearbyIds()
                        }
                    }

                ChatsStore.Action.ObserveTyping ->
                    scope.launch { chats.typingIn(nearby).collect { dispatch(ChatsStore.Msg.TypingChanged(it)) } }

                ChatsStore.Action.ObserveDrafts ->
                    scope.launch { drafts.drafts.collect { dispatch(ChatsStore.Msg.DraftsChanged(it)) } }

                ChatsStore.Action.ObserveCall ->
                    scope.launch {
                        calls.call
                            .map { call -> call?.takeIf { it.stage is CallStage.Talking }?.peer }
                            .distinctUntilChanged()
                            .collect { dispatch(ChatsStore.Msg.InCallChanged(it)) }
                    }

                ChatsStore.Action.ObservePermission ->
                    scope.launch { bluetooth.permission.collect { dispatch(ChatsStore.Msg.PermissionChanged(it)) } }

                ChatsStore.Action.ObserveLiveArea ->
                    scope.launch { live.area.collect { dispatch(ChatsStore.Msg.LiveAreaChanged(it)) } }

                ChatsStore.Action.ObserveSaved ->
                    scope.launch {
                        // The first look makes the chat; without room for it the row is not there, and nothing else is
                        // lost.
                        storing(onNotStored = { Log.w(TAG, "no Saved messages row: not stored") }) {
                            saved.summary.collect { dispatch(ChatsStore.Msg.SavedLoaded(it)) }
                        }
                    }
            }
        }

        override fun executeIntent(intent: ChatsStore.Intent) {
            when (intent) {
                is ChatsStore.Intent.Search -> dispatch(ChatsStore.Msg.QueryChanged(intent.query))
                ChatsStore.Intent.FixBluetooth -> fixBluetooth()
                ChatsStore.Intent.OpenLiveArea -> save { publish(ChatsStore.Label.OpenChat(live.chat())) }
                is ChatsStore.Intent.ToggleSelected -> toggleSelected(intent.id)
                ChatsStore.Intent.ClearSelection -> dispatch(ChatsStore.Msg.SelectionChanged(emptySet()))
                is ChatsStore.Intent.Act -> act(setOf(intent.id), intent.action)
                is ChatsStore.Intent.ActOnSelection -> {
                    val selected = state().selection
                    dispatch(ChatsStore.Msg.SelectionChanged(emptySet()))
                    act(selected, intent.action)
                }
            }
        }

        /** Rows on the list only, so never Saved messages (C16) nor an archived chat outside a search. */
        private fun toggleSelected(id: ChatId) {
            if (state().chats.none { it.id == id && it.listedFor(state().query) }) return
            val selection = state().selection
            dispatch(ChatsStore.Msg.SelectionChanged(if (id in selection) selection - id else selection + id))
        }

        /**
         * Pin and Mute turn off when every target already has them, else on (the selection bar's label says which).
         * Archive always archives; an archived chat comes back by itself (ChatRepository.setArchived).
         */
        private fun act(ids: Set<ChatId>, action: ChatAction) {
            val targets = state().chats.filter { it.id in ids }
            if (targets.isEmpty()) return
            val chosen = targets.mapTo(mutableSetOf(), ChatSummary::id)
            save {
                when (action) {
                    ChatAction.Pin -> chats.setPinned(chosen, on = !targets.all { it.pinned })
                    ChatAction.Mute -> chats.setMuted(chosen, on = !targets.all { it.muted })
                    ChatAction.Archive -> chats.setArchived(chosen, on = true)
                    // Not in this task: Delete touches the Outbox and the known-peer rule, so actions never offer it.
                    ChatAction.Delete -> Unit
                    // The component asks its parent for the question.
                    ChatAction.Leave -> Unit
                }
            }
        }

        private fun fixBluetooth() {
            when (state().permission) {
                BluetoothPermission.NotAsked ->
                    scope.launch { dispatch(ChatsStore.Msg.PermissionChanged(bluetooth.request())) }
                BluetoothPermission.Denied -> bluetooth.openSettings()
                BluetoothPermission.LocationOff -> bluetooth.openLocationSettings()
                // Off is the switch of the phone: no part of the app can turn it, so the card has no button then.
                BluetoothPermission.Granted -> Unit
            }
        }

        /** The rows follow the database, so a write that failed leaves them as they were. */
        private fun save(write: suspend () -> Unit) {
            scope.launch { storing(onNotStored = { publish(ChatsStore.Label.NotSaved) }) { write() } }
        }
    }

    private object ReducerImpl : Reducer<ChatsStore.State, ChatsStore.Msg> {
        override fun ChatsStore.State.reduce(msg: ChatsStore.Msg): ChatsStore.State =
            when (msg) {
                is ChatsStore.Msg.ChatsLoaded -> copy(chats = msg.chats).keepListedSelection()
                is ChatsStore.Msg.PermissionChanged -> copy(permission = msg.permission)
                is ChatsStore.Msg.QueryChanged -> copy(query = msg.query).keepListedSelection()
                is ChatsStore.Msg.LiveAreaChanged -> copy(area = msg.area)
                is ChatsStore.Msg.SavedLoaded -> copy(saved = msg.saved)
                is ChatsStore.Msg.TypingChanged -> copy(typing = msg.typing)
                is ChatsStore.Msg.DraftsChanged -> copy(drafts = msg.drafts)
                is ChatsStore.Msg.InCallChanged -> copy(inCallWith = msg.with)
                is ChatsStore.Msg.SelectionChanged -> copy(selection = msg.selection)
            }

        /** A selected chat that left the list (deleted, archived, or out of a search that ended) is unselected. */
        private fun ChatsStore.State.keepListedSelection(): ChatsStore.State =
            copy(
                selection =
                    selection.filterTo(mutableSetOf()) { id -> chats.any { it.id == id && it.listedFor(query) } },
            )
    }

    private companion object {
        const val TAG = "Chats"
    }
}

/** Home lists the chats that are not archived; a search finds archived chats too. */
internal fun ChatSummary.listedFor(query: String): Boolean = !archived || query.isNotBlank()
