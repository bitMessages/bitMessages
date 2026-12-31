package com.yet1other.bit.database.saved.model

/**
 * One Saved messages row to store. [atMs] is when it was saved; the row sorts after every row already there. [from] is
 * the author's label of a forwarded copy, null for your own note. [replyTo] is the row a note replies to.
 */
class NewSaved(
    val messageId: ByteArray,
    val body: String,
    val atMs: Long,
    val from: String?,
    val replyTo: ByteArray? = null,
)
