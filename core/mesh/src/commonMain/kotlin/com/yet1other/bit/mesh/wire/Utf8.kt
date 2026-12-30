package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.malformed

/** Strict UTF-8 for text fields on the wire: an invalid sequence is malformed input, never a replacement character. */
internal fun utf8(bytes: ByteArray, what: String): String =
    try {
        bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        malformed("$what not utf-8")
    }

/** Exactly [size] bytes, for fixed-size TLV values (keys, ids). */
internal fun ByteArray.exactly(size: Int, what: String): ByteArray =
    if (this.size == size) this else malformed("$what is not $size bytes")
