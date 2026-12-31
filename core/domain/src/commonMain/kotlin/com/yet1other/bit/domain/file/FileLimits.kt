package com.yet1other.bit.domain.file

/** What both phones hold a file to (ADR-049 §3). */
object FileLimits {
    /** Over Bluetooth, until the speed is measured. */
    const val MAX_BYTES = 1024L * 1024

    /** UTF-8. */
    const val MAX_NAME_BYTES = 255
    const val MAX_CAPTION_BYTES = 1_024

    /** With less free space than this nothing is received. */
    const val MIN_FREE_BYTES = 200L * 1024 * 1024
}
