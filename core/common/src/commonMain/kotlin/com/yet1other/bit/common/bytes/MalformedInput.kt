package com.yet1other.bit.common.bytes

/** Thrown only inside [decodeTotal]; turned into [Decoded.Malformed] there. */
class MalformedInput(val reason: String) : Exception(reason)
