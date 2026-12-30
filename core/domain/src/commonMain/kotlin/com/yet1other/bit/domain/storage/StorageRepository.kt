package com.yet1other.bit.domain.storage

import com.yet1other.bit.domain.chat.model.ChatId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.flow.Flow

/**
 * What takes space on this phone and can be cleared (ADR-063). Photos and voice notes of private chats are apart from
 * those in Saved messages.
 */
enum class StoredKind {
    Photos,
    Voice,
    Files,

    /**
     * Photos, voice notes and files in Saved messages. Never chosen for the person, and never cleared by
     * [MediaKeeping].
     */
    Saved,
}

/**
 * [bytes] of one kind, of which [clearable] would go now. The rest stays: it waits in the Outbox, is offered to
 * somebody, or is still coming in.
 */
data class StoredAmount(val bytes: Long, val clearable: Long)

/** [bytes] of the content of one chat, and how many [photos], [voice] notes and [files] still have theirs. */
data class ChatAmount(val chat: ChatId, val bytes: Long, val photos: Int, val voice: Int, val files: Int)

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

/** What a clear removed. [all]: false when the phone refused a part of it, so more could go than did. */
data class ClearedContent(val bytes: Long, val all: Boolean)

/**
 * How long photos, voice notes and files of private chats stay, counted from when they came or were sent. [Forever] is
 * the default.
 */
enum class MediaKeeping(val period: Duration?) {
    Forever(null),
    Month(30.days),
    Week(7.days),
    ThreeDays(3.days),
}

/**
 * Which files are asked for without a tap (ADR-049 §3). [AfterTap] is the default. Nothing ever comes by itself from a
 * blocked person.
 */
enum class FileDownloads {
    AfterTap,

    /** From people whose code was checked in person. */
    Verified,

    /** From people the user has written to or verified. */
    Known,
}

/** C10 Data and storage (ADR-063). */
interface StorageRepository {
    /**
     * Counts now, or once a [clear] that runs has ended. Read when the page opens and after a [clear], not kept up to
     * date.
     */
    suspend fun usage(): StorageUsage

    /**
     * Removes the content of [kinds] from this phone for good. The messages stay and say "Removed from this phone";
     * nobody else is told, and nothing of it is asked for again. What is not [StoredAmount.clearable] stays. A kind
     * that the phone refuses does not stop the others, and it does not throw then: what went is gone and is counted. It
     * goes on when the caller has left.
     */
    suspend fun clear(kinds: Set<StoredKind>): ClearedContent

    val keeping: Flow<MediaKeeping>

    /**
     * A shorter period removes what is older at once, unless the clock has just jumped: then the next sweep does
     * (ADR-063).
     */
    suspend fun setKeeping(keeping: MediaKeeping)

    val fileDownloads: Flow<FileDownloads>

    /** Holds for files offered from now on. */
    suspend fun setFileDownloads(downloads: FileDownloads)

    /** Packets passed on for other people since the app started. */
    val passedOn: Flow<Long>
}
