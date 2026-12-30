package com.yet1other.bit.domain.chat.model

/**
 * The place of a photo in an album. Photos with the same [id] and author that stand next to each other are drawn as
 * one; one that is late, lost or deleted leaves the others as they are, so [count] is only what the sender said.
 */
data class PhotoAlbum(val id: String, val index: Int, val count: Int)
