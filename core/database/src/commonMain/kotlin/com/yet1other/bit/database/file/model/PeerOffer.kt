package com.yet1other.bit.database.file.model

import com.yet1other.bit.database.FileOf

/** What became of a peer's offer. */
sealed interface PeerOffer {
    /** A new message. */
    class Inserted(val file: FileOf) : PeerOffer

    /**
     * The message was here; this is a later offer of its file. [wasComing]: an earlier one had been asked for and was
     * not whole, and the user has not stopped it since.
     */
    class Again(val change: FileChange, val wasComing: Boolean) : PeerOffer

    /**
     * This offer or a later one is here, another content is whole here, or the message was deleted. Nothing changed.
     */
    data object Known : PeerOffer
}
