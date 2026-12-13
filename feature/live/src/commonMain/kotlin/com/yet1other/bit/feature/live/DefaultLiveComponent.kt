package com.yet1other.bit.feature.live

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.PeerKey
import com.yet1other.bit.feature.live.LiveComponent.Dialog
import com.yet1other.bit.feature.live.LiveComponent.Menu
import com.yet1other.bit.feature.live.LiveComponent.Message
import com.yet1other.bit.feature.live.LiveComponent.Output
import com.yet1other.bit.feature.live.mapper.toModel
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent
import com.yet1other.bit.feature.live.store.LiveStore
import com.yet1other.bit.feature.live.store.LiveStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable

/**
 * The Live area as M3 phase 1 can do it: the history, the in-area count, sending with a reply, and the message
 * menu with Reply and Copy. A peer cannot be reached from here yet: Message privately and View profile need a way
 * from a [PeerKey] to its private chat, Block needs `PeerRepository.block` (M5). So the nickname menu does not
 * open and [dialogSlot] stays empty.
 */
internal class DefaultLiveComponent(
    componentContext: ComponentContext,
    storeFactory: LiveStoreFactory,
    private val messageMenu: MessageMenuComponent.Factory,
    private val onOutput: (Output) -> Unit,
) : LiveComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val zone = TimeZone.currentSystemDefault()
    private val menuNavigation = SlotNavigation<MenuConfig>()

    override val model: Value<LiveComponent.Model> = store.asValue().map { it.toModel(zone) }

    override val menuSlot: Value<ChildSlot<*, Menu>> = childSlot(
        source = menuNavigation,
        serializer = MenuConfig.serializer(),
        key = "MenuSlot",
        handleBackButton = true,
        childFactory = ::menu,
    )

    /** Block is M5. */
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = MutableValue(ChildSlot<Any, Dialog>())

    private fun menu(config: MenuConfig, context: ComponentContext): Menu =
        when (config) {
            is MenuConfig.MessageActions -> Menu.MessageActions(
                messageMenu(
                    context,
                    MessageMenuComponent.Model(
                        message = MessageKey(config.key),
                        peer = config.peer?.let(::PeerKey),
                        from = config.from,
                        fingerprintSuffix = config.fingerprintSuffix,
                        text = config.text,
                        time = config.time,
                        actions = MESSAGE_ACTIONS,
                    ),
                    ::onMessageMenuOutput,
                ),
            )
        }

    private fun onMessageMenuOutput(output: MessageMenuComponent.Output) {
        menuNavigation.dismiss()
        if (output !is MessageMenuComponent.Output.Picked) return
        when (output.action) {
            MessageMenuComponent.Action.Reply -> store.accept(LiveStore.Intent.Reply(output.message))
            // Copy: the UI has put the text on the clipboard. The rest is not offered (see the class comment).
            MessageMenuComponent.Action.Copy,
            MessageMenuComponent.Action.MessagePrivately,
            MessageMenuComponent.Action.Block,
            -> Unit
        }
    }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onNicknameClicked(key: MessageKey) = Unit

    override fun onMessageLongPressed(key: MessageKey) {
        val config = when (val message = model.value.messages.firstOrNull { it.key == key }) {
            is Message.Incoming -> MenuConfig.MessageActions(
                key = key.value,
                peer = message.author.peer.value,
                from = message.author.nickname,
                fingerprintSuffix = message.author.fingerprintSuffix,
                text = message.text,
                time = message.time,
            )
            is Message.Outgoing -> MenuConfig.MessageActions(
                key = key.value,
                peer = null,
                from = null,
                fingerprintSuffix = null,
                text = message.text,
                time = message.time,
            )
            is Message.Event, null -> return
        }
        menuNavigation.activate(config)
    }

    override fun onSwipedToReply(key: MessageKey) = store.accept(LiveStore.Intent.Reply(key))

    override fun onReplyCancelled() = store.accept(LiveStore.Intent.CancelReply)

    override fun onTextChanged(text: String) = store.accept(LiveStore.Intent.ChangeText(text))

    override fun onSendClicked() = store.accept(LiveStore.Intent.Send)

    @Serializable
    private sealed interface MenuConfig {
        /** A snapshot of the pressed message, so the menu survives a config change as it was opened. */
        @Serializable
        data class MessageActions(
            val key: String,
            val peer: String?,
            val from: String?,
            val fingerprintSuffix: String?,
            val text: String,
            val time: String,
        ) : MenuConfig
    }

    private companion object {
        val MESSAGE_ACTIONS = listOf(MessageMenuComponent.Action.Reply, MessageMenuComponent.Action.Copy)
    }
}

@Inject
internal class DefaultLiveComponentFactory(
    private val storeFactory: LiveStoreFactory,
    private val messageMenu: MessageMenuComponent.Factory,
) : LiveComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): LiveComponent =
        DefaultLiveComponent(componentContext, storeFactory, messageMenu, onOutput)
}
