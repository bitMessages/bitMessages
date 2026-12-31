package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.algorithms.SHA512

object Sha512 {
    fun hash(data: ByteArray): ByteArray = platformProvider.get(SHA512).hasher().hashBlocking(data)
}
