package com.yet1other.bit.database.group.model

/** The `kind` values of `group_message`. */
object GroupMessageKind {
    const val TEXT = "TEXT"

    /** Content of a later version. */
    const val UNKNOWN = "UNKNOWN"

    const val CREATED = "CREATED"
    const val INVITED = "INVITED"
    const val REMOVED = "REMOVED"
    const val RENAMED = "RENAMED"
    const val AVATAR = "AVATAR"
    const val JOINED = "JOINED"
    const val LEFT = "LEFT"

    /** Somebody started a call. */
    const val CALL = "CALL"
}
