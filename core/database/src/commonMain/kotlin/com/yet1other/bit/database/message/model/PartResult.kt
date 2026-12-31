package com.yet1other.bit.database.message.model

/**
 * What became of a received part. [acked]: the sender is owed an ack. Never for a part that is not here, but for a
 * deleted note.
 */
enum class PartResult(val acked: Boolean) {
    /** Stored; parts are still missing. */
    Stored(true),

    /** The last part: every size and the SHA-256 match, the content is whole. */
    Complete(true),

    /**
     * The last part, but the content does not match its message or is no clean photo of the size it claims: the parts
     * are deleted.
     */
    Broken(false),

    /** A copy of a part already here, or one of a note deleted here or by its sender. */
    Ignored(true),

    /** One that does not fit the message it names. */
    Refused(false),

    /**
     * The note is broken, now or before: its parts are gone, this one is not stored. Only its first message opens it
     * again.
     */
    Late(false),

    /** Its message is not here (yet), so the sender sends it again. */
    NoMessage(false),

    /**
     * A part of a photo while this phone has too little free space (ADR-049 §4): not stored, it waits at the sender.
     */
    NoSpace(false),
}
