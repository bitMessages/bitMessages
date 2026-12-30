package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository

/**
 * A photo in a message (ADR-049 §2). [width] and [height] give the bubble its shape and [blurhash] fills it before the
 * picture is here; all three are the sender's claim, within the limits. The picture itself:
 * [ChatRepository.photoContent].
 */
data class MessagePhoto(
    val width: Int,
    val height: Int,
    val blurhash: String,
    val state: PhotoState,
    val partsHere: Int,
    val parts: Int,
    /** Null for a photo alone. */
    val album: PhotoAlbum? = null,
    /** From a peer you never wrote to: it stays blurred until you tap it. */
    val covered: Boolean = false,
)
