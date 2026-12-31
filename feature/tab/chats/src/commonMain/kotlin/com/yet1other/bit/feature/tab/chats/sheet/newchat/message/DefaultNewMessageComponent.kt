package com.yet1other.bit.feature.tab.chats.sheet.newchat.message

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.combine
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent.Output
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.mapper.toModel
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.store.NewMessageStore
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.store.NewMessageStoreFactory
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.datetime.TimeZone

/** [bluetooth] comes from the chat list, which knows it already. */
internal class DefaultNewMessageComponent(
    componentContext: ComponentContext,
    storeFactory: NewMessageStoreFactory,
    bluetooth: Value<ChatsComponent.Bluetooth>,
    private val onOutput: (Output) -> Unit,
) : NewMessageComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val zone
        get() = TimeZone.currentSystemDefault()

    override val model: Value<NewMessageComponent.Model> =
        combine(store.asValue(), bluetooth) { state, access -> state.toModel(access, zone, Clock.System.now()) }

    override fun onQueryChanged(query: String) = store.accept(NewMessageStore.Intent.ChangeQuery(query))

    override fun onNewGroupClicked() {
        // Back finds everybody again.
        store.accept(NewMessageStore.Intent.ChangeQuery(""))
        onOutput(Output.NewGroup)
    }

    override fun onScanClicked() {
        store.accept(NewMessageStore.Intent.ChangeQuery(""))
        onOutput(Output.ScanCode)
    }

    override fun onPersonClicked(chat: ChatId) = onOutput(Output.OpenChat(chat))

    override fun onBluetoothClicked() = onOutput(Output.FixBluetooth)

    override fun onCloseClicked() = onOutput(Output.Close)
}

@Inject
internal class DefaultNewMessageComponentFactory(private val storeFactory: NewMessageStoreFactory) :
    NewMessageComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        bluetooth: Value<ChatsComponent.Bluetooth>,
        onOutput: (Output) -> Unit,
    ): NewMessageComponent = DefaultNewMessageComponent(componentContext, storeFactory, bluetooth, onOutput)
}
