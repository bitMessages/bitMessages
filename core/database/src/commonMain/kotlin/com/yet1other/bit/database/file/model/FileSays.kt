package com.yet1other.bit.database.file.model

/**
 * What this phone tells the peer about a file (ADR-049 §3). [OVER]: a cancel because the offer ended, not by the user.
 */
enum class FileSays {
    ACCEPT,
    DECLINE,
    COMPLETE,
    CANCEL,
    OVER,
}
