package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.forwardText

/**
 * See [ChatKind.capabilities]. No defaults: a new one is decided for every kind. A flag comes with the code that reads
 * it.
 */
data class ChatCapabilities(
    /** The title and the menu open the peer's profile (C7). */
    val hasProfile: Boolean,
    /**
     * Several people write here: the name and the code stand above a bubble, and a tap on them opens the author's menu.
     */
    val showsAuthors: Boolean,
    /**
     * While it is empty, the chat offers a wave that one tap sends as a message. Only where one person gets it: in the
     * Live area a slip would go to everybody near, and a note greets nobody.
     */
    val hasGreeting: Boolean,
    val canReply: Boolean,
    /** How many emoji one person may put on a message; 0 = no reactions. */
    val reactionsPerPerson: Int,
    /** Offered for your own messages: there is somebody to delete them for. */
    val canDeleteForEveryone: Boolean,
    /** The text of your own message can be changed ([ChatMessage.canBeEdited]). */
    val canEdit: Boolean,
    /** Info shows when a message was sent, delivered and read. */
    val hasDeliveryInfo: Boolean,
    /** The limit of the composer, in bytes of UTF-8. */
    val maxTextBytes: Int,
    /**
     * Offered as a target of Forward. Off where a private message would become public ([forwardText] refuses it too).
     */
    val acceptsForwards: Boolean,
    /** Several messages can be selected, for the actions below and Copy. */
    val canSelect: Boolean,
    /** A copy of a message may leave for another chat. */
    val canForward: Boolean,
    /** Search in this chat. */
    val canSearch: Boolean,
    /** Messages can be deleted from this phone. */
    val canDeleteMessages: Boolean,
    /** The attach and the voice button. */
    val canAttach: Boolean,
    /** "typing" is told and shown. */
    val showsTyping: Boolean,
    /** The actions of its row on Chats (C2); [canDelete] is the whole chat. */
    val canPin: Boolean,
    val canMute: Boolean,
    val canArchive: Boolean,
    val canDelete: Boolean,
    /**
     * Voice notes are recorded here (draft ADR-040 amendment 1): sent in a private chat, kept on this phone in Saved
     * messages (ADR-052 amendment 1). Not in the Live area.
     */
    val sendsVoice: Boolean,
) {
    val canReact: Boolean
        get() = reactionsPerPerson > 0
}
