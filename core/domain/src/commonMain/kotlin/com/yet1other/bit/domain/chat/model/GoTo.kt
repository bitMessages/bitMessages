package com.yet1other.bit.domain.chat.model

enum class GoTo {
    /** The window is there, or is about to be. */
    Shown,

    /** The message does not exist any more: the window stays, and the screen says so. */
    Gone,

    /** A later call won, or the chat was closed: there is nothing to do. */
    Overtaken,
}
