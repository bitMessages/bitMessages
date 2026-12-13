package com.yet1other.bit.feature.live

import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.LiveText
import com.yet1other.bit.domain.live.PeerKey
import com.yet1other.bit.feature.live.LiveComponent.Author
import com.yet1other.bit.feature.live.LiveComponent.Composer
import com.yet1other.bit.feature.live.LiveComponent.Dialog
import com.yet1other.bit.feature.live.LiveComponent.LiveEvent
import com.yet1other.bit.feature.live.LiveComponent.Menu
import com.yet1other.bit.feature.live.LiveComponent.Message
import com.yet1other.bit.feature.live.LiveComponent.Output
import com.yet1other.bit.feature.live.LiveComponent.Quote
import com.yet1other.bit.feature.live.dialog.block.BlockPeerComponent
import com.yet1other.bit.feature.live.dialog.block.PreviewBlockPeerComponent
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent
import com.yet1other.bit.feature.live.menu.message.PreviewMessageMenuComponent
import com.yet1other.bit.feature.live.menu.nickname.NicknameMenuComponent
import com.yet1other.bit.feature.live.menu.nickname.PreviewNicknameMenuComponent

/**
 * For Compose previews and UI tests: the design's Live area with 12 peers. [state] picks a frame of Live.dc.html
 * (plus [State.Block], the confirmation the menus open); every intent updates the model or opens its child.
 */
class PreviewLiveComponent(
    state: State = State.Normal,
    private val onOutput: (Output) -> Unit = {},
) : LiveComponent {

    /** The design's states (Live.dc.html `state`), and the Block confirmation. */
    enum class State { Normal, Menu, MessageMenu, Empty, Left, LimitNear, LimitOver, NotSent, Block }

    private var nextKey = 100
    private val current = MutableValue(modelOf(state))
    override val model: Value<LiveComponent.Model> = current

    private val menus = MutableValue<ChildSlot<Any, Menu>>(ChildSlot())
    override val menuSlot: Value<ChildSlot<*, Menu>> = menus

    private val dialogs = MutableValue<ChildSlot<Any, Dialog>>(ChildSlot())
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = dialogs

    init {
        when (state) {
            State.Menu -> onNicknameClicked(MessageKey("l5"))
            State.MessageMenu -> onMessageLongPressed(MessageKey("l5"))
            State.Block -> openBlock(ALEX_B71C.peer)
            else -> Unit
        }
    }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onNicknameClicked(key: MessageKey) {
        val message = current.value.messages.firstOrNull { it.key == key } as? Message.Incoming ?: return
        val author = message.author
        menus.value = previewSlot(
            Menu.Nickname(
                PreviewNicknameMenuComponent(
                    model = NicknameMenuComponent.Model(
                        peer = author.peer,
                        nickname = author.nickname,
                        fingerprintSuffix = author.fingerprintSuffix,
                        verified = author.verified,
                        actions = NicknameMenuComponent.Action.entries,
                    ),
                    onOutput = ::onNicknameMenuOutput,
                ),
            ),
        )
    }

    override fun onMessageLongPressed(key: MessageKey) {
        val menu = when (val message = current.value.messages.firstOrNull { it.key == key }) {
            is Message.Incoming -> MessageMenuComponent.Model(
                message = key,
                peer = message.author.peer,
                from = message.author.nickname,
                fingerprintSuffix = message.author.fingerprintSuffix,
                text = message.text,
                time = message.time,
                actions = MessageMenuComponent.Action.entries,
            )
            is Message.Outgoing -> MessageMenuComponent.Model(
                message = key,
                peer = null,
                from = null,
                fingerprintSuffix = null,
                text = message.text,
                time = message.time,
                actions = listOf(MessageMenuComponent.Action.Reply, MessageMenuComponent.Action.Copy),
            )
            is Message.Event, null -> return
        }
        menus.value = previewSlot(Menu.MessageActions(PreviewMessageMenuComponent(menu, onOutput = ::onMessageMenuOutput)))
    }

    override fun onSwipedToReply(key: MessageKey) {
        val quote = when (val message = current.value.messages.firstOrNull { it.key == key }) {
            is Message.Incoming -> Quote(key, message.author.nickname, message.text)
            is Message.Outgoing -> Quote(key, from = null, text = message.text)
            is Message.Event, null -> return
        }
        updateComposer { it.copy(replyTo = quote) }
    }

    override fun onReplyCancelled() = updateComposer { it.copy(replyTo = null) }

    override fun onTextChanged(text: String) = updateComposer { composerWith(it, text, current.value.inArea) }

    override fun onSendClicked() {
        val model = current.value
        if (!model.composer.canSend) return
        val sent = Message.Outgoing(MessageKey("l${nextKey++}"), model.composer.text.trim(), "14:20", model.composer.replyTo)
        current.value = model.copy(
            messages = model.messages + sent,
            composer = composerWith(model.composer, "", model.inArea).copy(replyTo = null),
        )
    }

    private fun onNicknameMenuOutput(output: NicknameMenuComponent.Output) {
        menus.value = ChildSlot()
        if (output !is NicknameMenuComponent.Output.Picked) return
        when (output.action) {
            NicknameMenuComponent.Action.MessagePrivately -> onOutput(Output.OpenChat(chatOf(output.peer)))
            NicknameMenuComponent.Action.ViewProfile -> onOutput(Output.OpenProfile(chatOf(output.peer)))
            NicknameMenuComponent.Action.Block -> openBlock(output.peer)
        }
    }

    private fun onMessageMenuOutput(output: MessageMenuComponent.Output) {
        menus.value = ChildSlot()
        if (output !is MessageMenuComponent.Output.Picked) return
        val peer = output.peer
        when (output.action) {
            MessageMenuComponent.Action.Reply -> onSwipedToReply(output.message)
            // The UI already put the text on the clipboard.
            MessageMenuComponent.Action.Copy -> Unit
            MessageMenuComponent.Action.MessagePrivately -> if (peer != null) onOutput(Output.OpenChat(chatOf(peer)))
            MessageMenuComponent.Action.Block -> if (peer != null) openBlock(peer)
        }
    }

    private fun openBlock(peer: PeerKey) {
        val author = AUTHORS.firstOrNull { it.peer == peer } ?: return
        dialogs.value = previewSlot(
            Dialog.Block(
                PreviewBlockPeerComponent(
                    peer = peer,
                    nickname = author.nickname,
                    fingerprintSuffix = author.fingerprintSuffix,
                    onOutput = ::onBlockOutput,
                ),
            ),
        )
    }

    private fun onBlockOutput(output: BlockPeerComponent.Output) {
        dialogs.value = ChildSlot()
        if (output is BlockPeerComponent.Output.Confirmed) {
            // A blocked peer's messages leave the feed.
            val model = current.value
            current.value = model.copy(
                messages = model.messages.filterNot { it is Message.Incoming && it.author.peer == output.peer },
            )
        }
    }

    private fun updateComposer(change: (Composer) -> Composer) {
        current.value = current.value.copy(composer = change(current.value.composer))
    }

    private companion object {
        val ALEX_A04E = Author(PeerKey("alex-a04e"), "Alex", "A", 1, fingerprintSuffix = "#A04E", verified = false)
        val NINO = Author(PeerKey("nino"), "Nino", "N", 3, fingerprintSuffix = null, verified = true)
        val ALEX_B71C = Author(PeerKey("alex-b71c"), "Alex", "A", 6, fingerprintSuffix = "#B71C", verified = false)
        val AUTHORS = listOf(ALEX_A04E, NINO, ALEX_B71C)

        /** The drawn draft for "Live area: 500 B, one packet": 435 bytes, 65 left. */
        val DRAFT_NEAR = "Water point at the east side closes at 20:00 tonight. The fire is moved to the north " +
            "gate because of the wind. Please bring your own cups, we have only twelve. If you have a spare power " +
            "bank, tent 4 needs one for the radio. Kids meet at the blue tent at 18:00 for the games. The first aid " +
            "kit is at tent 9 with Nino. Quiet time starts at 23:00, so please keep the music low after that. " +
            "Breakfast is at 08:00 by the fire. Thank you all!"

        /** "Live area: over 500 B": 509 bytes, −9. */
        val DRAFT_OVER = DRAFT_NEAR + " Bring a plate and a spoon, we are short of both. Ask Ana if you need one."

        fun chatOf(peer: PeerKey): ChatId = ChatId(200L + AUTHORS.indexOfFirst { it.peer == peer })

        fun modelOf(state: State): LiveComponent.Model {
            val inArea = if (state == State.Left) 0 else 12
            val messages = when (state) {
                State.Empty -> emptyList()
                State.Left -> base() + Message.Event(MessageKey("l7"), LiveEvent.YouLeft("14:40"))
                else -> base()
            }
            val draft = when (state) {
                State.LimitNear -> DRAFT_NEAR
                State.LimitOver -> DRAFT_OVER
                State.NotSent -> "Who has a spare tent peg?"
                else -> ""
            }
            return LiveComponent.Model(
                inArea = inArea,
                messages = messages,
                composer = composerWith(Composer("", replyTo = null, counter = null, canSend = false), draft, inArea)
                    .copy(notSent = state == State.NotSent),
            )
        }

        fun composerWith(composer: Composer, text: String, inArea: Int): Composer {
            val counter = ByteLimit.charsLeft(text, LiveText.MAX_BYTES)
            return composer.copy(
                text = text,
                notSent = false,
                counter = counter,
                canSend = inArea > 0 && LiveText.normalize(text) != null,
            )
        }

        private fun base(): List<Message> = listOf(
            Message.Event(MessageKey("l1"), LiveEvent.Joined("Alex")),
            Message.Incoming(MessageKey("l2"), ALEX_A04E, "Is the water point still open?", "14:10", quote = null),
            Message.Incoming(MessageKey("l3"), NINO, "Yes, until 20:00. East side.", "14:11", quote = null),
            Message.Event(MessageKey("l4"), LiveEvent.HopsAway("Sam", hops = 3)),
            Message.Incoming(MessageKey("l5"), ALEX_B71C, "Does anyone have a spare power bank?", "14:12", quote = null),
            Message.Outgoing(MessageKey("l6"), "I have one at tent 4", "14:13", quote = null),
        )
    }
}
