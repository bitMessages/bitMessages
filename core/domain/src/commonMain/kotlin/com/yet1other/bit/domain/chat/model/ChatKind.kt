package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.live.LiveText

/**
 * What kind of chat this is (ADR-044). A kind is added with its first user, never ahead of it. "Not known yet" is no
 * kind: whoever has no header yet holds null.
 */
sealed interface ChatKind {
    /**
     * What a chat of this kind can do. A screen asks this, not the kind, so a kind gets a feature in one place. The
     * kind itself is still asked for how a chat looks: its name, its icon, the lock.
     */
    val capabilities: ChatCapabilities
        get() =
            when (this) {
                is Private ->
                    ChatCapabilities(
                        hasProfile = true,
                        showsAuthors = false,
                        hasGreeting = true,
                        canReply = true,
                        reactionsPerPerson = MessageReactions.MAX_PER_PERSON,
                        canDeleteForEveryone = true,
                        canEdit = true,
                        hasDeliveryInfo = true,
                        maxTextBytes = MessageText.MAX_BYTES,
                        acceptsForwards = true,
                        canAttach = true,
                        showsTyping = true,
                        canSelect = true,
                        canForward = true,
                        canSearch = true,
                        canDeleteMessages = true,
                        canPin = true,
                        canMute = true,
                        canArchive = true,
                        canDelete = true,
                        sendsVoice = true,
                    )
                Saved ->
                    ChatCapabilities(
                        hasProfile = false,
                        showsAuthors = false,
                        hasGreeting = false,
                        canReply = true,
                        reactionsPerPerson = MessageReactions.MAX_PER_PERSON,
                        canDeleteForEveryone = false,
                        canEdit = true,
                        hasDeliveryInfo = false,
                        maxTextBytes = MessageText.MAX_BYTES,
                        acceptsForwards = true,
                        canAttach = true,
                        showsTyping = false,
                        canSelect = true,
                        canForward = true,
                        canSearch = true,
                        canDeleteMessages = true,
                        canPin = false,
                        canMute = false,
                        canArchive = false,
                        canDelete = false,
                        sendsVoice = true,
                    )
                // What ADR-046 does not name stays off here (ADR-044 §12). Reactions, selection, forward and search
                // come with W5.
                Live ->
                    ChatCapabilities(
                        hasProfile = false,
                        showsAuthors = true,
                        hasGreeting = false,
                        canReply = true,
                        reactionsPerPerson = 0,
                        canDeleteForEveryone = false,
                        canEdit = false,
                        hasDeliveryInfo = false,
                        maxTextBytes = LiveText.MAX_BYTES,
                        acceptsForwards = false,
                        canAttach = false,
                        showsTyping = false,
                        canSelect = false,
                        canForward = false,
                        canSearch = false,
                        canDeleteMessages = false,
                        canPin = false,
                        canMute = false,
                        canArchive = false,
                        canDelete = false,
                        sendsVoice = false,
                    )
                // Texts and replies first (ADR-061); reactions, edit, delete for everyone, photos and files come after
                // them.
                Group ->
                    ChatCapabilities(
                        hasProfile = false,
                        showsAuthors = true,
                        hasGreeting = false,
                        canReply = true,
                        reactionsPerPerson = 0,
                        canDeleteForEveryone = false,
                        canEdit = false,
                        hasDeliveryInfo = true,
                        maxTextBytes = MessageText.MAX_BYTES,
                        acceptsForwards = true,
                        canAttach = false,
                        showsTyping = false,
                        canSelect = true,
                        canForward = true,
                        canSearch = true,
                        canDeleteMessages = true,
                        canPin = true,
                        canMute = true,
                        canArchive = true,
                        canDelete = false,
                        sendsVoice = false,
                    )
            }

    /** With one peer, named by the code until the domain has a peer of its own (ADR-055). */
    data class Private(val peerCode: String) : ChatKind

    /**
     * Saved messages (C16, ADR-052): notes on this phone only. No peer and never nearby; its messages are never sent
     * and carry no status. A reply quotes another note, and the reactions are your own, on this phone only.
     */
    data object Saved : ChatKind

    /**
     * The Live area (C5): public, signed and not encrypted (ADR-011). Everybody near reads it, so nothing private may
     * reach it by a slip: see [ChatCapabilities.acceptsForwards].
     */
    data object Live : ChatKind

    /**
     * A group of up to [com.yet1other.bit.domain.group.GroupLimits.MAX_MEMBERS], end-to-end encrypted (ADR-061). Which
     * one: [ChatHeader.group].
     */
    data object Group : ChatKind
}
