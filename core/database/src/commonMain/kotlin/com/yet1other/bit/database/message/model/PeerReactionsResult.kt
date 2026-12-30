package com.yet1other.bit.database.message.model

/** What became of a peer's reaction set. */
enum class PeerReactionsResult {
    Applied,

    /** An older version, or a message outside that peer's private chat or deleted on this phone. */
    Ignored,

    /** The target is not on this phone (yet). */
    NoMessage,
}
