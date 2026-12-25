package com.yet1other.bit.domain.photo

/** What both phones hold a photo message to (ADR-049 §2); [Photo] has the limits of what this app makes. */
object PhotoLimits {
    /** Photos in one album. */
    const val MAX_ALBUM = 10

    /** UTF-8. */
    const val MAX_CAPTION_BYTES = 1_024

    /** The sides and the pixels a received photo may claim. */
    const val MAX_SIDE = 4_096
    const val MAX_PIXELS = 16_000_000
}
