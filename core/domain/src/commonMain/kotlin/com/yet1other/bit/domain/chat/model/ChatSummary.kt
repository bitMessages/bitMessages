package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.call.PastCall
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Peer
import kotlin.time.Instant

/**
 * A Home row (C2). [peer] is who the chat is with: name and avatar come from it (ADR-055). [peerCode] is the code of
 * [peer]; it goes when nothing reads it any more.
 */
data class ChatSummary(
    val id: ChatId,
    val peerCode: String,
    val nearby: Boolean,
    val lastMessage: LastMessage?,
    val lastActivity: Instant,
    /** In the Pinned section. Never with [archived]. */
    val pinned: Boolean = false,
    /** On the Archived page, not in Chats; still found by search. */
    val archived: Boolean = false,
    /** Shows the muted icon and keeps an archived chat archived when the peer writes (notifications come in M8). */
    val muted: Boolean = false,
    /**
     * Messages from the peer since the chat was last on screen with its newest messages (task 6). Of a group with an
     * open invitation: 1 until [ChatRepository.markOpened], also when somebody is invited again; after Join its texts
     * count as in every chat.
     */
    val unread: Int = 0,
    /**
     * Null only in Saved messages and in a group: the repository names every private chat's peer, also before the first
     * announce.
     */
    val peer: Peer? = null,
    /** A group; its row has no [peer] and an empty [peerCode], and [nearby] says that some member is in reach. */
    val group: GroupSummary? = null,
    /** The last call, when nothing was written since: the row shows it in place of [lastMessage]. */
    val lastCall: PastCall? = null,
)
