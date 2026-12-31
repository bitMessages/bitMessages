package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.group.model.GroupDelivery
import com.yet1other.bit.domain.peer.model.Peer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

data class ChatMessage(
    override val key: MessageKey,
    val text: String,
    val mine: Boolean,
    /** Null for a message from the peer. */
    val status: DeliveryStatus?,
    override val at: Instant,
    /** The message this one replies to; null when it is not a reply. */
    val replyTo: QuotedMessage? = null,
    val reactions: MessageReactions = MessageReactions.NONE,
    /** Saved messages only: the author's label of a forwarded copy ("3F2A"); null for your own note or message. */
    val forwardedFrom: String? = null,
    /** Who wrote it, where [ChatCapabilities.showsAuthors]; null for your own and in every other chat. */
    val author: Peer? = null,
    /**
     * Your own message in the Live area that no phone took ([SendResult.OutOfArea]): "Not sent", with Send again
     * ([ChatRepository.sendAgain]). One that a link took says nothing more: the Live area has no ticks (ADR-046 §7).
     */
    val notSent: Boolean = false,
    /** The voice note this message is (its [text] is empty then); null for a text message. */
    val voice: MessageVoice? = null,
    /**
     * Content in parts that this build cannot open: a kind it does not know, or a voice note in a codec it cannot play.
     * Its [text] is empty and [voice] null; the bubble asks to update BitMessage.
     */
    val needsUpdate: Boolean = false,
    /** Its text was changed after somebody could have seen it (ADR-048): the bubble says "edited". */
    val edited: Boolean = false,
    /** The photo this message is, with its caption in [text]; null for any other message. */
    val photo: MessagePhoto? = null,
    /** The file this message is, with its caption in [text]; null for any other message. */
    val file: MessageFile? = null,
    /** Your own message in a group. [status] is Delivered once every member of it has the message. */
    val groupDelivery: GroupDelivery? = null,
) : ChatEntry {
    /**
     * Edit is offered for it at [now]: your own text or the caption of your photo, in a private chat for [EDIT_TIME],
     * in Saved messages always.
     */
    fun canBeEdited(kind: ChatKind, now: Instant): Boolean =
        kind.capabilities.canEdit &&
            mine &&
            forwardedFrom == null &&
            voice == null &&
            file == null &&
            !needsUpdate &&
            (kind == ChatKind.Saved || now - at <= EDIT_TIME)

    companion object {
        /** By this phone's clock; the peer's phone does not check it, an edit may reach it days later. */
        val EDIT_TIME: Duration = 48.hours
    }
}
