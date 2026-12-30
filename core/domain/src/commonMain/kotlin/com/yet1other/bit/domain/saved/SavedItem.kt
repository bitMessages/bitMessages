package com.yet1other.bit.domain.saved

/** One message to keep: its text and, for someone else's message, the author's label ("3F2A"). */
data class SavedItem(val text: String, val from: String?)
