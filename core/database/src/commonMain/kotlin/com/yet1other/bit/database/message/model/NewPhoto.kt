package com.yet1other.bit.database.message.model

/** The shape and the blur of a photo's bubble (ADR-049), and its place in an album when it was sent with others. */
class NewPhoto(val width: Int, val height: Int, val blurhash: String, val album: AlbumPlace? = null)
