package com.yet1other.bit.database.saved.model

import com.yet1other.bit.database.saved.SavedDao

/**
 * The outcome of [SavedDao.edit]. [Done]: also when the note already has that text; nothing is written then. [Invalid]:
 * no text, or no caption, that it can have.
 */
enum class SavedEdit {
    Done,
    NotAllowed,
    NoSuchMessage,
    Invalid,
}
