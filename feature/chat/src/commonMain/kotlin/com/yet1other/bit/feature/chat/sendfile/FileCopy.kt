package com.yet1other.bit.feature.chat.sendfile

sealed interface FileCopy {
    /** [name] as the other app gives it, to be cleaned; null when it gives none. */
    data class Done(val name: String?, val size: Long) : FileCopy {
        override fun toString(): String = "Done(***)"
    }

    data object TooLarge : FileCopy

    data object Unreadable : FileCopy
}
