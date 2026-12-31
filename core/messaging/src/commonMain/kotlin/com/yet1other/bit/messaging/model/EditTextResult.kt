package com.yet1other.bit.messaging.model

import com.yet1other.bit.domain.photo.PhotoLimits

enum class EditTextResult {
    /** Also for the text the message already has: then nothing is written or sent. */
    Done,

    /**
     * Empty or over [com.yet1other.bit.domain.chat.MessageText.MAX_BYTES]; for a photo only over
     * [PhotoLimits.MAX_CAPTION_BYTES].
     */
    Invalid,

    /** Not this phone's own text or photo, too old, or in a chat with a blocked peer. */
    NotAllowed,
    NoSuchMessage,
}
