package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Peer

/**
 * The C3 header. Reach is [nearby] (M3 adds "via N hops"). The lock is not here: it shows [kind], and every private
 * chat is end-to-end encrypted (13-ui-coverage), whatever the session is doing right now.
 */
data class ChatHeader(
    val id: ChatId,
    val kind: ChatKind,
    val nearby: Boolean,
    /** The peer is typing to you now (told over a direct link only, so only while [nearby]). */
    val typing: Boolean = false,
    /** [ChatKind.Live] only: other phones in the area now; 0 = nobody, a message is kept as not sent. */
    val inArea: Int? = null,
    /** Muted on Chats or in the chat menu ([ChatRepository.setMuted]); only a kind with [ChatCapabilities.canMute]. */
    val muted: Boolean = false,
    /** [ChatKind.Private] only: who the chat is with, now and after every change of their name or avatar. */
    val peer: Peer? = null,
    /** [ChatKind.Group] only. */
    val group: GroupSummary? = null,
)
