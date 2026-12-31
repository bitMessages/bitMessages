package com.yet1other.bit.crypto.group

/**
 * The two chains a member writes with in an epoch (docs/architecture/05-group-packets.md §1): texts, and "what I have".
 */
enum class GroupChain(val code: Int, internal val label: String) {
    Content(0, "content"),
    State(1, "state");

    companion object {
        fun of(code: Int): GroupChain? = entries.firstOrNull { it.code == code }
    }
}
