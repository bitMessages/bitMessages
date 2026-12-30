package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.algorithms.SHA256

/** SHA-256 of something read piece by piece, such as a file. [digest] ends it. */
class Sha256Stream {
    private val function = platformProvider.get(SHA256).hasher().createHashFunction()

    fun update(data: ByteArray) = function.update(data)

    fun digest(): ByteArray = function.use { it.hashToByteArray() }
}
