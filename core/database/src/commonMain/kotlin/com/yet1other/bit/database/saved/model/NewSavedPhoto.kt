package com.yet1other.bit.database.saved.model

import com.yet1other.bit.database.message.model.NewPhoto

/**
 * A photo in Saved (ADR-049): [jpeg] whole, at most 128 KiB; the row's body is its caption. An emergency wipe always
 * erases it.
 */
class NewSavedPhoto(val row: NewSaved, val shape: NewPhoto, val jpeg: ByteArray)
