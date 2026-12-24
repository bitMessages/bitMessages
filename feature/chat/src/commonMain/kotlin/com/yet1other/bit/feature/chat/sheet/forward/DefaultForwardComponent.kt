package com.yet1other.bit.feature.chat.sheet.forward

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.Log
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.mapper.identityColorOf
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.Output
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.Target
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.TargetKind
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.TargetReach
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

/**
 * Forward of texts (handoff task 5): Saved messages first, then the private chats of `ChatRepository.chats()`
 * (Nearby, or out of range and waiting in the Outbox). Saved messages stays first whatever the search, as its name
 * is the UI's. Several messages go in list order; one deleted while the sheet is open is skipped. Send works once:
 * [ForwardSender] owns the sending, so a double tap or a closed sheet changes nothing.
 */
internal class DefaultForwardComponent(
    componentContext: ComponentContext,
    private val source: ChatId,
    private val keys: List<MessageKey>,
    chats: ChatRepository,
    saved: SavedMessagesRepository,
    private val sender: ForwardSender,
    private val onOutput: (Output) -> Unit,
) : ForwardComponent, ComponentContext by componentContext {

    private data class State(
        val query: String = "",
        val chats: List<ChatSummary> = emptyList(),
        val saved: SavedSummary? = null,
        val messages: List<ChatMessage> = emptyList(),
        /** The source chat's peer code: the author label of the peer's messages in Saved messages. */
        val sourceCode: String? = null,
        val checked: List<ChatId> = emptyList(),
        val sent: Boolean = false,
    )

    private val wanted = keys.toSet()
    private var state = State()
    private val current = MutableValue(state.toModel())
    override val model: Value<ForwardComponent.Model> = current

    init {
        val scope = coroutineScope()
        scope.launch { chats.chats().collect { list -> update { copy(chats = list) } } }
        scope.launch {
            // The first look makes the chat; without room for it Saved messages is not among the targets.
            storing(onNotStored = { Log.w(TAG, "no Saved messages to forward to: not stored") }) {
                saved.summary.collect { summary -> update { copy(saved = summary) } }
            }
        }
        scope.launch { chats.chat(source).collect { header -> update { copy(sourceCode = (header?.kind as? ChatKind.Private)?.peerCode?.ifEmpty { null }) } } }
        scope.launch { chats.messages(source).collect { list -> update { copy(messages = list) } } }
    }

    private inline fun update(change: State.() -> State) {
        state = state.change()
        current.value = state.toModel()
    }

    override fun onQueryChanged(query: String) = update { copy(query = query) }

    override fun onTargetClicked(chat: ChatId) {
        if (state.sent || state.targets().none { it.chat == chat && it.available }) return
        update { copy(checked = if (chat in checked) checked - chat else checked + chat) }
    }

    override fun onSendClicked() {
        val now = state
        if (now.sent || now.checked.isEmpty()) return
        val items = now.selected().map { SavedItem(it.text, from = if (it.mine) it.forwardedFrom else now.sourceCode) }
        if (items.isEmpty()) return
        update { copy(sent = true) }
        // In the list's order: Saved messages, then the chats as Chats lists them.
        val order = now.targets().map { it.chat }
        val targets = now.checked.sortedBy { order.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        onOutput(Output.Sent(sender.send(targets, now.saved?.id, items)))
    }

    override fun onDismissed() = onOutput(Output.Dismissed)

    /** The messages to forward that this phone still has, in the chat's list order whatever the order of [keys]. */
    private fun State.selected(): List<ChatMessage> = messages.filter { it.key in wanted }

    private fun State.targets(): List<Target> {
        val needle = query.trim()
        // Forwarding from Saved messages to itself would only copy it again.
        val savedTarget = saved?.takeIf { it.id != source }?.let {
            Target(it.id, TargetKind.Saved, name = "", initials = "", colorIndex = null, TargetReach.OnThisPhone,
                available = true, checked = it.id in checked)
        }
        val people = chats
            .map { it to (it.peer?.name ?: PeerName(nickname = null, code = it.peerCode)) }
            .filter { (_, name) -> name.matches(needle) }
            .map { (it, name) ->
                Target(
                    chat = it.id,
                    kind = TargetKind.Person,
                    name = name.nickname ?: name.code,
                    initials = name.initial,
                    colorIndex = identityColorOf(name.code),
                    reach = if (it.nearby) TargetReach.Nearby else TargetReach.WaitsInOutbox,
                    available = true,
                    checked = it.id in checked,
                    peer = name,
                    avatar = it.peer?.avatar,
                )
            }
        return listOfNotNull(savedTarget) + people
    }

    /** By nickname or code, the code also as the screen shows it ("#3F2A"). */
    private fun PeerName.matches(needle: String): Boolean =
        needle.isEmpty() || nickname?.contains(needle, ignoreCase = true) == true ||
            code.contains(if (needle.length > 1) needle.removePrefix("#") else needle, ignoreCase = true)

    private fun State.toModel(): ForwardComponent.Model {
        val selected = selected()
        return ForwardComponent.Model(
            body = ChatComponent.Body.Text(selected.firstOrNull()?.text.orEmpty()),
            query = query,
            targets = targets(),
            checked = checked.size,
            canSend = !sent && checked.isNotEmpty() && selected.isNotEmpty(),
            count = selected.size,
        )
    }

    private companion object {
        const val TAG = "Forward"
    }
}

@Inject
internal class DefaultForwardComponentFactory(
    private val chats: ChatRepository,
    private val saved: SavedMessagesRepository,
    private val sender: ForwardSender,
) : ForwardComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        keys: List<MessageKey>,
        onOutput: (Output) -> Unit,
    ): ForwardComponent = DefaultForwardComponent(componentContext, chat, keys, chats, saved, sender, onOutput)
}
