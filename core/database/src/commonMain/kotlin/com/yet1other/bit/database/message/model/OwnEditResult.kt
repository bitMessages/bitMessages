package com.yet1other.bit.database.message.model

import com.yet1other.bit.database.message.MessageDao

sealed interface OwnEditResult {
    /**
     * The row has the new text. [replaced]: the event of an earlier edit, not acked; its entry is DONE and delivery
     * must drop it. [event]: goes now. Null when nobody can have the earlier text, or when the event waits for the
     * message to be DELIVERED ([MessageDao.markDelivered] gives it then).
     */
    class Committed(val replaced: ByteArray?, val event: EventEntry?) : OwnEditResult

    /** The message has this text already: nothing written. */
    data object Unchanged : OwnEditResult

    /** Not this phone's own, a voice note, or too old. */
    data object NotAllowed : OwnEditResult

    /** Not a text, or not a caption, that this message can have. */
    data object Invalid : OwnEditResult

    data object NoSuchMessage : OwnEditResult
}
