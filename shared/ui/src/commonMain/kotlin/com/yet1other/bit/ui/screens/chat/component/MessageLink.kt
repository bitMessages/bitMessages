package com.yet1other.bit.ui.screens.chat.component

/** A link found in a message: where it sits in the text, the [text] as written and the address it opens. */
internal data class MessageLink(val range: IntRange, val text: String, val url: String)
