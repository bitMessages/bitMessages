package com.yet1other.bit.domain.photo

/** Makes a picked picture small enough to send (ADR-049 §2). */
interface PhotoEncoder {
    /**
     * Reads the picture at [path], a copy in the app's own cache that the caller deletes, and never changes it. The
     * result is turned upright, sRGB, at most [Photo.MAX_BYTES], and holds nothing but the picture: no place, camera or
     * time.
     */
    suspend fun encode(path: String): PhotoResult
}
