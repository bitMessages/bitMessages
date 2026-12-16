package com.yet1other.bit.feature.tab.chats.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveRepository
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class ChatsStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
    private val bluetooth: BluetoothAccess,
    private val live: LiveRepository,
    private val saved: SavedMessagesRepository,
) {
    fun create(): ChatsStore =
        object : ChatsStore, Store<ChatsStore.Intent, ChatsStore.State, Nothing> by storeFactory.create(
            name = "ChatsStore",
            initialState = ChatsStore.State(permission = bluetooth.permission.value),
            bootstrapper = SimpleBootstrapper(
                ChatsStore.Action.ObserveChats,
                ChatsStore.Action.ObservePermission,
                ChatsStore.Action.ObserveLiveArea,
                ChatsStore.Action.ObserveSaved,
            ),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<ChatsStore.Intent, ChatsStore.Action, ChatsStore.State, ChatsStore.Msg, Nothing>() {

        override fun executeAction(action: ChatsStore.Action) {
            when (action) {
                ChatsStore.Action.ObserveChats ->
                    scope.launch { chats.chats().collect { dispatch(ChatsStore.Msg.ChatsLoaded(it)) } }

                ChatsStore.Action.ObservePermission ->
                    scope.launch { bluetooth.permission.collect { dispatch(ChatsStore.Msg.PermissionChanged(it)) } }

                ChatsStore.Action.ObserveLiveArea ->
                    scope.launch { live.area.collect { dispatch(ChatsStore.Msg.LiveAreaChanged(it.inArea)) } }

                ChatsStore.Action.ObserveSaved ->
                    scope.launch { saved.summary.collect { dispatch(ChatsStore.Msg.SavedLoaded(it)) } }
            }
        }

        override fun executeIntent(intent: ChatsStore.Intent) {
            when (intent) {
                is ChatsStore.Intent.Search -> dispatch(ChatsStore.Msg.QueryChanged(intent.query))
                is ChatsStore.Intent.ToggleSection -> dispatch(ChatsStore.Msg.SectionToggled(intent.kind))
                ChatsStore.Intent.FixBluetooth -> fixBluetooth()
            }
        }

        private fun fixBluetooth() {
            when (state().permission) {
                BluetoothPermission.NotAsked ->
                    scope.launch { dispatch(ChatsStore.Msg.PermissionChanged(bluetooth.request())) }
                BluetoothPermission.Denied -> bluetooth.openSettings()
                BluetoothPermission.LocationOff -> bluetooth.openLocationSettings()
                BluetoothPermission.Granted -> Unit
            }
        }
    }

    private object ReducerImpl : Reducer<ChatsStore.State, ChatsStore.Msg> {
        override fun ChatsStore.State.reduce(msg: ChatsStore.Msg): ChatsStore.State =
            when (msg) {
                is ChatsStore.Msg.ChatsLoaded -> copy(chats = msg.chats)
                is ChatsStore.Msg.PermissionChanged -> copy(permission = msg.permission)
                is ChatsStore.Msg.QueryChanged -> copy(query = msg.query)
                is ChatsStore.Msg.SectionToggled ->
                    copy(collapsed = if (msg.kind in collapsed) collapsed - msg.kind else collapsed + msg.kind)
                is ChatsStore.Msg.LiveAreaChanged -> copy(liveInArea = msg.inArea)
                is ChatsStore.Msg.SavedLoaded -> copy(saved = msg.saved)
            }
    }
}
