package com.yet1other.bit.messaging.model

sealed interface SendPhotosResult {
    /** In the order of the photos. */
    data class Committed(val ids: List<MessageId>) : SendPhotosResult

    data object NoSuchChat : SendPhotosResult

    data object Blocked : SendPhotosResult

    /** None or too many, a caption that is too long, or a photo that is not a clean JPEG of its size. */
    data object Invalid : SendPhotosResult
}
