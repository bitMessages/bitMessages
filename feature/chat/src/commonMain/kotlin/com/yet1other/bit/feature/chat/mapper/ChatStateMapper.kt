package com.yet1other.bit.feature.chat.mapper

import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.emoji.EmojiText
import com.yet1other.bit.feature.chat.ChatComponent.Body
import com.yet1other.bit.feature.chat.ChatComponent.Composer
import com.yet1other.bit.feature.chat.ChatComponent.Counter
import com.yet1other.bit.feature.chat.ChatComponent.Item
import com.yet1other.bit.feature.chat.ChatComponent.Model
import com.yet1other.bit.feature.chat.ChatComponent.Note
import com.yet1other.bit.feature.chat.ChatComponent.Peer
import com.yet1other.bit.feature.chat.ChatComponent.Quote
import com.yet1other.bit.feature.chat.ChatComponent.Reach
import com.yet1other.bit.feature.chat.ChatComponent.ReactionChip
import com.yet1other.bit.feature.chat.ChatComponent.Reactions
import com.yet1other.bit.feature.chat.ChatComponent.Selection
import com.yet1other.bit.feature.chat.ChatComponent.SelectionAction
import com.yet1other.bit.feature.chat.ChatComponent.SystemEvent
import com.yet1other.bit.feature.chat.ChatComponent.Transport
import com.yet1other.bit.feature.chat.ChatComponent.Voice
import com.yet1other.bit.feature.chat.PeerName
import com.yet1other.bit.feature.chat.store.ChatStore
import com.yet1other.bit.feature.chat.store.searchMatches
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Maps store state to the C3 model using [ChatKind.capabilities] as the single source of truth for which features
 * are active (reply, reactions, delete for everyone, typing, read receipts). [now] names the days (Today, Yesterday,
 * a date).
 */
internal fun ChatStore.State.toModel(zone: TimeZone, now: Instant): Model {
    val kind = header?.kind ?: ChatKind.Private(peerCode = "")
    val caps = kind.capabilities
    val code = (kind as? ChatKind.Private)?.peerCode.orEmpty()
    val nearby = header?.nearby == true
    val mappedItems = itemsOf(messages, selection, search?.current ?: original, zone, now.toLocalDateTime(zone).date, kind)
    val items = if (kind == ChatKind.Saved && mappedItems.isNotEmpty()) {
        listOf(Item.System(SAVED_LINE_ID, SystemEvent.OnlyOnThisPhone, null)) + mappedItems
    } else {
        mappedItems
    }
    return Model(
        kind = kind,
        peer = Peer(
            name = PeerName(nickname = null, code = code),
            initial = initialOf(code),
            colorIndex = identityColorOf(code),
            verified = false,
            favorite = false,
            muted = false,
        ),
        reach = if (nearby) Reach.Nearby else Reach.OutOfRange(lastSeen = null),
        typing = caps.canTyping && nearby && header?.typing == true,
        transport = if (nearby) Transport.Bluetooth else null,
        noPeers = false,
        canReply = header != null && caps.canReply,
        // The search match while searching, else the original of the last tapped quote.
        items = items,
        composer = Composer(
            text = text,
            canSend = !committing && MessageText.normalize(text) != null,
            counter = counterOf(text),
            reply = if (caps.canReply) {
                replyTo?.let { key -> messages.firstOrNull { it.key == key } }
                    ?.let { Quote(it.key, it.mine, Body.Text(it.text)) }
            } else {
                null
            },
            toOutbox = header != null && !nearby && kind != ChatKind.Saved,
            canAttach = false,
            voice = Voice.NotAvailable,
            blocked = false,
            note = kind == ChatKind.Saved,
        ),
        selection = selectionOf(messages, selection),
        search = search?.let { searchOf(messages, it) },
    )
}

private const val SAVED_LINE_ID = "saved:only-here"

/** "1 of 3" counts from the newest match, as Telegram does; up goes to older matches. */
private fun searchOf(messages: List<ChatMessage>, search: ChatStore.Search): ChatComponent.Search {
    val matches = searchMatches(messages, search.query)
    val index = matches.indexOf(search.current)
    return ChatComponent.Search(
        query = search.query,
        count = matches.size,
        position = if (index < 0) 0 else matches.size - index,
        canGoOlder = index > 0,
        canGoNewer = index >= 0 && index < matches.lastIndex,
    )
}

private fun itemsOf(
    messages: List<ChatMessage>,
    selection: Set<MessageKey>,
    match: MessageKey?,
    zone: TimeZone,
    today: LocalDate,
    kind: ChatKind,
): List<Item> {
    val items = ArrayList<Item>(messages.size + 4)
    var day: LocalDate? = null
    val caps = kind.capabilities
    for ((index, message) in messages.withIndex()) {
        val at = message.at.toLocalDateTime(zone)
        if (at.date != day) {
            day = at.date
            items += Item.Day(dayLabelOf(at.date, today))
        }
        val next = messages.getOrNull(index + 1)
        val quote = if (caps.canReply) {
            message.replyTo?.let { quoted ->
                quoted.text?.let { Quote(quoted.key, quoted.mine == true, Body.Text(it)) }
            }
        } else {
            null
        }
        items += Item.Message(
            key = message.key,
            mine = message.mine,
            body = Body.Text(message.text, bigEmoji = if (quote == null && message.forwardedFrom == null) EmojiText.bigEmoji(message.text) else emptyList()),
            time = clockOf(at),
            status = if (message.mine && kind != ChatKind.Saved) message.status?.toStatus() else null,
            // Under the last of a run of queued messages (Chat.dc.html "out-of-range", "no-peers").
            note = Note.Queued(failsInHours = null).takeIf { message.isQueued() && next?.isQueued() != true },
            // Only a quote this phone has; a reply to a message it never got (or deleted) shows no quote.
            quote = quote,
            reactions = if (caps.canReact) message.reactions.let { reactionsOf(it.peer, it.mine, it.pending) } else null,
            forwardedFrom = message.forwardedFrom,
            selected = message.key in selection,
            // The current search match or a quote's original: outlined, and the list scrolls to it.
            highlighted = message.key == match,
        )
    }
    return joinRuns(items)
}

private fun ChatMessage.isQueued(): Boolean = mine && status == DeliveryStatus.Queued

/** Copy only: Forward and Delete on this phone come with M4. */
private fun selectionOf(messages: List<ChatMessage>, selection: Set<MessageKey>): Selection? {
    if (selection.isEmpty()) return null
    val selected = messages.filter { it.key in selection }
    return Selection(
        count = selected.size,
        actions = listOf(SelectionAction.Copy, SelectionAction.Forward, SelectionAction.Delete),
        copyText = selected.joinToString("\n") { it.text },
    )
}

/**
 * The byte counter (Limits, rule 1): null below 80 % of [limit]; else the characters left, counted in the bytes of
 * the last character (Latin 1, Cyrillic 2, CJK 3, emoji 4). Over the limit [Counter.left] is negative. Counts the
 * trimmed text, as [MessageText.normalize] does.
 */
internal fun counterOf(text: String, limit: Int = MessageText.MAX_BYTES): Counter? {
    val trimmed = text.trim()
    val bytes = trimmed.encodeToByteArray().size
    if (bytes * 5 < limit * 4) return null
    val per = lastCharBytes(trimmed)
    return if (bytes > limit) {
        Counter(left = -((bytes - limit + per - 1) / per), over = true)
    } else {
        Counter(left = (limit - bytes) / per, over = false)
    }
}

/** UTF-8 bytes of the last code point (a surrogate pair is one code point of 4 bytes); 1 for empty text. */
private fun lastCharBytes(text: String): Int {
    val last = text.lastOrNull() ?: return 1
    if (last.isLowSurrogate() && text.length >= 2 && text[text.length - 2].isHighSurrogate()) return 4
    return when {
        last.code < 0x80 -> 1
        last.code < 0x800 -> 2
        else -> 3
    }
}

/**
 * Bubble runs (Chat.dc.html grouping pass): a message joins the previous one when both are bubbles from the same
 * side, it has no quote, and the previous one has no reactions, note, Send again or transfer with Cancel. Albums are
 * not bubbles. Recomputes [Item.Message.joined] for every message.
 */
internal fun joinRuns(items: List<Item>): List<Item> =
    items.mapIndexed { index, item ->
        if (item !is Item.Message) return@mapIndexed item
        val previous = items.getOrNull(index - 1) as? Item.Message
        val joined = previous != null && joins(previous, item)
        if (item.joined == joined) item else item.copy(joined = joined)
    }

private fun joins(previous: Item.Message, current: Item.Message): Boolean =
    previous.mine == current.mine &&
        previous.body !is Body.Album &&
        current.body !is Body.Album &&
        current.quote == null &&
        previous.reactions == null &&
        previous.note == null &&
        !previous.sendAgain &&
        (previous.body as? Body.File)?.transfer?.cancellable != true

/** Up to 5 chips, else 4 and "+N" (Reactions-spec). */
internal const val MAX_REACTION_CHIPS: Int = 5

/**
 * Reaction chips for one message of a private chat (Reactions-spec, Pass 5): the peer's emoji first, then yours, each
 * emoji once with its count; [pending] are yours not delivered yet. Null when nobody reacted.
 */
internal fun reactionsOf(peer: List<String>, mine: List<String>, pending: Set<String> = emptySet()): Reactions? {
    val order = (peer + mine).distinct()
    if (order.isEmpty()) return null
    val chips = order.map { emoji ->
        ReactionChip(
            emoji = emoji,
            count = (if (emoji in peer) 1 else 0) + (if (emoji in mine) 1 else 0),
            mine = emoji in mine,
            pending = emoji in pending && emoji in mine,
        )
    }
    if (chips.size <= MAX_REACTION_CHIPS) return Reactions(chips, more = 0)
    val shown = MAX_REACTION_CHIPS - 1
    return Reactions(chips.take(shown), more = chips.size - shown)
}
