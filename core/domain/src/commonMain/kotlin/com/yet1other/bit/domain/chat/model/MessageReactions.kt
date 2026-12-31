package com.yet1other.bit.domain.chat.model

/**
 * Reactions on one message of a private chat: the peer's set and yours, each in the order chosen. [pending] are yours
 * the peer has not acked yet (it may not support reactions yet, or is not reachable).
 */
data class MessageReactions(val peer: List<String>, val mine: List<String>, val pending: Set<String>) {
    companion object {
        val NONE = MessageReactions(emptyList(), emptyList(), emptySet())

        /** At most this many emoji per person on one message (ADR draft 2026-12-11). The wire limit is this rule. */
        const val MAX_PER_PERSON = 8
    }
}
