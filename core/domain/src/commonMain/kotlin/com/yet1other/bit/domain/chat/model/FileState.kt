package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository

/** One set for both sides: what a bubble says and offers also depends on [ChatMessage.mine]. */
enum class FileState {
    /** Nobody asked for it yet. The peer's: [ChatRepository.acceptFile]. Yours: it waits for the peer's tap. */
    Offered,

    /** Asked for, and bytes come. */
    Transferring,

    /** Asked for, but the phones have no direct link now. It goes on by itself from where it was. */
    WaitingNearby,

    /**
     * Asked for, but this phone, or the peer's, has less than [com.yet1other.bit.domain.file.FileLimits.MIN_FREE_BYTES]
     * free.
     */
    NoSpace,

    /** Whole, and it matches its hash: [ChatRepository.openableFile]. In Saved messages at once. */
    Complete,

    /** You or the peer stopped it. See [MessageFile.canAskAgain]. */
    Cancelled,

    /** The offer ended after 72 hours, or its sender deleted it. */
    Expired,

    /** What came did not match its hash. */
    Broken,

    /** Its content was removed from this phone (ADR-063); it is not asked for again. */
    Removed,
}
