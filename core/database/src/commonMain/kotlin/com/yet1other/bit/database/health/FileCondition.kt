package com.yet1other.bit.database.health

enum class FileCondition {
    Whole,

    /** A page is not what was written, or says something that cannot be. */
    Damaged,

    /** It could not be read to the end: an I/O error, a lock, no memory. That says nothing about the file. */
    Unknown,
}
