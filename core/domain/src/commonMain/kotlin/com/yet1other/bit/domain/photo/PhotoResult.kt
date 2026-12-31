package com.yet1other.bit.domain.photo

sealed interface PhotoResult {
    data class Done(val photo: Photo) : PhotoResult

    /** Not a picture this phone can read, or it cannot be made small or clean enough. Nothing may be sent. */
    data object Unreadable : PhotoResult
}
