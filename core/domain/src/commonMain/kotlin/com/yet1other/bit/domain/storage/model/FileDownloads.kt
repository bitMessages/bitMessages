package com.yet1other.bit.domain.storage.model

/**
 * Which files are asked for without a tap (ADR-049 §3). [AfterTap] is the default. Nothing ever comes by itself from a
 * blocked person.
 */
enum class FileDownloads {
    AfterTap,

    /** From people whose code was checked in person. */
    Verified,

    /** From people the user has written to or verified. */
    Known,
}
