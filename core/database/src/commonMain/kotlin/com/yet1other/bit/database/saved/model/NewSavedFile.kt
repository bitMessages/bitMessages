package com.yet1other.bit.database.saved.model

/**
 * A file in Saved (ADR-049 §7): its content is on disk under [storedName], encrypted with [storedKey]; the row's body
 * is its caption.
 */
class NewSavedFile(
    val row: NewSaved,
    val name: String,
    val size: Long,
    val storedName: String,
    val storedKey: ByteArray,
)
