package com.yet1other.bit.feature.chat.mapper

import com.yet1other.bit.domain.chat.ChatCapabilities
import com.yet1other.bit.domain.chat.ChatEntry
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatNote
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.peer.Peer as DomainPeer
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.emoji.EmojiText
import com.yet1other.bit.feature.chat.ChatComponent.Author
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
import com.yet1other.bit.feature.chat.store.ChatStore
import com.yet1other.bit.feature.chat.store.searchMatches
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * What the chat's kind and the domain give today: text messages, the draft, and for a private chat the peer's code and whether
 * they are near (the only bearer is Bluetooth GATT). [now] names the days (Today, Yesterday, a date).
 */
internal fun ChatStore.State.toModel(zone: TimeZone, now: Instant): Model {
    val code = (header?.kind as? ChatKind.Private)?.peerCode.orEmpty()
    val nearby = header?.nearby == true
    // The search match while searching, else the original of the last tapped quote.
    val lines = itemsOf(entries, selection, search?.current ?: original, can?.showsAuthors == true, zone, now.toLocalDateTime(zone).date)
    return Model(
        kind = header?.kind,
        peer = Peer(
            name = PeerName(nickname = null, code = code),
            initial = initialOf(code),
            colorIndex = identityColorOf(code),
            verified = false,
            favorite = false,
            muted = header?.muted == true,
        ),
        reach = if (nearby) Reach.Nearby else Reach.OutOfRange(lastSeen = null),
        typing = nearby && can?.showsTyping == true && header?.typing == true,
        transport = if (nearby) Transport.Bluetooth else null,
        noPeers = false,
        inArea = header?.inArea,
        hasMenu = can?.hasMenu != false,
        canSelect = can?.canSelect == true,
        canReply = can?.canReply == true,
        items = if (lines.isEmpty()) lines else listOfNotNull(firstLineOf(header?.kind)) + lines,
        composer = Composer(
            text = text,
            canSend = canSend,
            counter = can?.let { counterOf(text, it.maxTextBytes) },
            reply = replyQuote(),
            // What has a delivery waits in the Outbox for its peer.
            toOutbox = can?.hasDeliveryInfo == true && !nearby,
            canAttach = false,
            voice = if (can?.canAttach == false) Voice.None else Voice.NotAvailable,
            blocked = false,
            nobodyNear = nobodyNear,
        ),
        selection = can?.let { selectionOf(messages, selection, it) },
        search = search?.let { searchOf(messages, it) },
    )
}

/** The chat menu has an item. */
internal val ChatCapabilities.hasMenu: Boolean get() = hasProfile || canSearch

/** What the list opens with, once it has a line: who can read what is written here, where it is not one peer. */
internal fun firstLineOf(kind: ChatKind?): Item.System? = when (kind) {
    ChatKind.Saved -> Item.System("line:only-here", SystemEvent.OnlyOnThisPhone, null)
    ChatKind.Live -> Item.System("line:public", SystemEvent.PublicArea, null)
    is ChatKind.Private, ChatKind.Group, null -> null
}

private fun ChatStore.State.replyQuote(): Quote? =
    replyTo?.let { key -> messages.firstOrNull { it.key == key } }?.let {
        Quote(it.key, mine = it.mine && it.forwardedFrom == null, Body.Text(it.text), from = it.forwardedFrom, author = it.author?.name)
    }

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
    entries: List<ChatEntry>,
    selection: Set<MessageKey>,
    match: MessageKey?,
    showsMissingQuotes: Boolean,
    zone: TimeZone,
    today: LocalDate,
): List<Item> {
    val items = ArrayList<Item>(entries.size + 4)
    var day: LocalDate? = null
    for ((index, entry) in entries.withIndex()) {
        val at = entry.at.toLocalDateTime(zone)
        if (at.date != day) {
            day = at.date
            items += Item.Day(dayLabelOf(at.date, today))
        }
        val message = when (entry) {
            is ChatMessage -> entry
            is ChatNote.Joined -> {
                items += Item.System(entry.key.value, SystemEvent.JoinedArea, time = null, name = entry.peer.name)
                continue
            }
            is ChatNote.YouLeft -> {
                items += Item.System(entry.key.value, SystemEvent.LeftArea, time = clockOf(at))
                continue
            }
        }
        val next = entries.getOrNull(index + 1) as? ChatMessage
        val quote = message.replyTo?.let { quoted ->
            // A message this phone never got, or that is gone: said in the Live area (ADR-046 §6), no quote elsewhere.
            quoted.text?.let { Quote(quoted.key, quoted.mine == true, Body.Text(it), quoted.from, quoted.author?.name) }
                ?: Quote(quoted.key, mine = false, Body.Text(""), isHere = false).takeIf { showsMissingQuotes }
        }
        items += Item.Message(
            key = message.key,
            mine = message.mine,
            body = Body.Text(message.text, bigEmoji = if (quote == null && message.forwardedFrom == null) EmojiText.bigEmoji(message.text) else emptyList()),
            time = clockOf(at),
            status = if (message.mine) message.status?.toStatus() else null,
            // Under the last of a run of queued messages (Chat.dc.html "out-of-range", "no-peers").
            note = if (message.notSent) Note.NotSent else Note.Queued(failsInHours = null).takeIf { message.isQueued() && next?.isQueued() != true },
            sendAgain = message.notSent,
            canReply = !message.notSent,
            quote = quote,
            reactions = message.reactions.let { reactionsOf(it.peer, it.mine, it.pending) },
            forwardedFrom = message.forwardedFrom,
            author = message.author?.toAuthor(),
            selected = message.key in selection,
            // The current search match or a quote's original: outlined, and the list scrolls to it.
            highlighted = message.key == match,
        )
    }
    return joinRuns(items)
}

private fun DomainPeer.toAuthor(): Author =
    Author(id, name, initialOf(nickname ?: id.code), id.colorIndex, verified)

private fun ChatMessage.isQueued(): Boolean = mine && status == DeliveryStatus.Queued

private fun selectionOf(messages: List<ChatMessage>, selection: Set<MessageKey>, can: ChatCapabilities): Selection? {
    if (selection.isEmpty()) return null
    val selected = messages.filter { it.key in selection }
    return Selection(
        count = selected.size,
        actions = listOfNotNull(
            SelectionAction.Copy,
            SelectionAction.Forward.takeIf { can.canForward },
            SelectionAction.Delete.takeIf { can.canDeleteMessages },
        ),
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
        previous.author?.id == current.author?.id &&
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
