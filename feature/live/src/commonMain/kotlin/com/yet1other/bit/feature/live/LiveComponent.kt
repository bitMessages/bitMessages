package com.yet1other.bit.feature.live

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.PeerKey
import com.yet1other.bit.feature.live.dialog.block.BlockPeerComponent
import com.yet1other.bit.feature.live.menu.nickname.NicknameMenuComponent
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent

/**
 * C5 Live area (design: Live, Live-states, Flow-leave-area, Composer-states): the public, not encrypted chat of
 * everyone in this area. Header: public icon, "Live area", "12 in this area · Public" (radar) or "Out of range"
 * (link_off); no menu. Banner: "Public. Not encrypted. Anyone in this area can read this." or, after you left the
 * area, "You are no longer in this area.". Messages from peers show the nickname, the "#B71C" fingerprint suffix
 * that tells peers apart and the verified icon that shows trust; your own show "Sent". System lines: joined the
 * area, N hops away, you left the area. Composer: "Message everyone in this area", 500-byte counter (one packet),
 * Send off over the limit and while you are out of the area ("You can read this history. Sending is off until you
 * are back in the area."). The Live area never notifies (pass 4 proposal).
 *
 * Children: the nickname menu (tap a nickname) and the message menu (long press) in [menuSlot], the Block
 * confirmation in [dialogSlot].
 *
 * No Default yet: the Live area comes with **M3** (docs/architecture/12-milestones.md). The Default needs, in
 * `core:domain`: a `LiveRepository` (messages as a Flow with author key, nickname, fingerprint suffix, verified
 * flag and time; `send(text)` with the 500 B rule; history per the "Live area history" setting) over signed
 * LIVE_MESSAGE broadcasts (ADR-011: text only, never in the Outbox, relays verify the signature), `PeerDirectory.area`
 * for the in-area count (sending off at 0), announces for "Alex joined the area" and "Sam is 3 hops away now",
 * `PeerRepository.block` (M5) and a way to a peer's private chat (`ChatId`) for Message privately / View profile.
 */
interface LiveComponent {
    val model: Value<Model>

    /** The nickname menu ([Menu.Nickname]) or the message menu ([Menu.MessageActions]). */
    val menuSlot: Value<ChildSlot<*, Menu>>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    fun onBackClicked()

    /** Tap on the nickname of a peer's message: the nickname menu, anchored at that message. */
    fun onNicknameClicked(key: MessageKey)

    /** Long press on a bubble: Reply, Copy, Message privately, Block (Reply and Copy only for your own). */
    fun onMessageLongPressed(key: MessageKey)

    /** Swipe right on a bubble past the threshold: the reply preview in the composer. */
    fun onSwipedToReply(key: MessageKey)

    fun onReplyCancelled()

    fun onTextChanged(text: String)

    fun onSendClicked()

    data class Model(
        /** Peers in this area now; 0 = you left the area (banner, history only, sending off). */
        val inArea: Int,
        /** Oldest first. Empty: "No messages yet. 12 people in this area can read what you send here." */
        val messages: List<Message>,
        val composer: Composer,
    )

    sealed interface Message {
        val key: MessageKey

        /** A peer's message: avatar, nickname, suffix / verified, time, text. */
        data class Incoming(
            override val key: MessageKey,
            val author: Author,
            val text: String,
            val time: String,
            val quote: Quote?,
        ) : Message

        /** Your message: text, "14:13 · Sent". A Live message is a broadcast: it has no delivery status. */
        data class Outgoing(
            override val key: MessageKey,
            val text: String,
            val time: String,
            val quote: Quote?,
        ) : Message

        data class Event(
            override val key: MessageKey,
            val event: LiveEvent,
        ) : Message
    }

    /**
     * Who wrote a Live message. [fingerprintSuffix]: "#B71C" (4 hex of the fingerprint, ADR-011), shown when the
     * nickname alone does not tell the peer apart; null when not shown. [verified]: you verified this peer (M5).
     */
    data class Author(
        val peer: PeerKey,
        val nickname: String,
        val initial: String,
        val colorIndex: Int,
        val fingerprintSuffix: String?,
        val verified: Boolean,
    )

    /** The quoted block of a reply. [from] null = you. */
    data class Quote(
        val message: MessageKey,
        val from: String?,
        val text: String,
    )

    sealed interface LiveEvent {
        /** radar: "Alex joined the area". */
        data class Joined(val nickname: String) : LiveEvent

        /** route: "Sam is 3 hops away now". */
        data class HopsAway(val nickname: String, val hops: Int) : LiveEvent

        /** link_off: "You left the area at 14:40". */
        data class YouLeft(val time: String) : LiveEvent
    }

    /**
     * [counter]: characters left from 80 % of 500 bytes (negative = over: error colour, Send off, "Too long for
     * the Live area. Shorten it."; below the limit the hint is "Live messages fit one packet."). [canSend] is
     * false over the limit, with an empty field and while [Model.inArea] is 0.
     */
    data class Composer(
        val text: String,
        val replyTo: Quote?,
        val counter: Int?,
        val canSend: Boolean,
    )

    sealed interface Menu {
        class Nickname(val component: NicknameMenuComponent) : Menu

        class MessageActions(val component: MessageMenuComponent) : Menu
    }

    sealed interface Dialog {
        class Block(val component: BlockPeerComponent) : Dialog
    }

    sealed interface Output {
        data object Back : Output

        /** Message privately: the peer's private chat. */
        data class OpenChat(val chat: ChatId) : Output

        /** View profile. */
        data class OpenProfile(val chat: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): LiveComponent
    }
}
