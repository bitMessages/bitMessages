package com.yet1other.bit.domain.outbox

import kotlin.time.Duration

sealed interface OutboxContent {
    data class Text(val text: String) : OutboxContent {
        override fun toString(): String = "Text(***)"
    }

    data class Voice(val duration: Duration) : OutboxContent

    /** [caption] is often empty. */
    data class Photo(val caption: String) : OutboxContent {
        override fun toString(): String = "Photo(***)"
    }

    /** The offer of a file; its bytes go only when the peer asks (ADR-049). [caption] is often empty. */
    data class File(val name: String, val caption: String) : OutboxContent {
        override fun toString(): String = "File(***)"
    }
}
