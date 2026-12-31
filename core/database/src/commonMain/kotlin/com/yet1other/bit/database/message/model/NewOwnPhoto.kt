package com.yet1other.bit.database.message.model

/** An own message with content in [parts]; its body is the caption. */
class NewOwnPhoto(val message: NewOutgoing, val media: NewMedia, val parts: List<NewPart>)
