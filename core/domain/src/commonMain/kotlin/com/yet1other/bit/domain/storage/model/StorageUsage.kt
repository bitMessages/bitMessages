package com.yet1other.bit.domain.storage.model

/**
 * What the app has on this phone. A kind with nothing is not in [kinds]. [other]: texts, keys and what the database
 * needs for itself. [free]: left on the phone, null when it does not say. [largest]: the chats with the most content,
 * the largest first, [LARGEST_CHATS] at most; without Saved messages, which has a kind of its own, and without chats
 * that have none.
 */
data class StorageUsage(
    val kinds: Map<StoredKind, StoredAmount>,
    val other: Long,
    val free: Long?,
    val largest: List<ChatAmount>,
) {
    val total: Long
        get() = other + kinds.values.sumOf { it.bytes }

    companion object {
        const val LARGEST_CHATS = 4
    }
}
