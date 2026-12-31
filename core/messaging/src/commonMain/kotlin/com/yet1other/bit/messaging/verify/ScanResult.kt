package com.yet1other.bit.messaging.verify

/** How a [Scan] ended. */
internal enum class ScanResult {
    Confirmed,
    Different,
    TooOld,
    NoAnswer,
    NotNear,
    Blocked,
}
