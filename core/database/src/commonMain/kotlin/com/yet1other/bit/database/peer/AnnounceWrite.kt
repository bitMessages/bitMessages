package com.yet1other.bit.database.peer

/** What became of an announce that should be stored. All but [Written] changed nothing. */
enum class AnnounceWrite {
    Written,

    /** The row holds a newer announce. */
    OldSequence,

    /** The row belongs to another key with the same peer id. */
    OtherKey,
    NoRow,
}
