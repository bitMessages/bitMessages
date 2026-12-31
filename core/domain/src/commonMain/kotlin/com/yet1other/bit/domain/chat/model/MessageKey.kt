package com.yet1other.bit.domain.chat.model

import kotlin.jvm.JvmInline

/** A message as the UI knows it; the id is opaque (hex of the 16-byte message id). */
@JvmInline value class MessageKey(val value: String)
