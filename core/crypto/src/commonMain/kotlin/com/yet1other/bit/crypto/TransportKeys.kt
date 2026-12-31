package com.yet1other.bit.crypto

/**
 * The two transport keys after Split(). Whoever gets them zeroes them with [destroy]: a [TransportCipher] has copies of
 * its own.
 */
class TransportKeys(val send: ByteArray, val receive: ByteArray) {
    fun destroy() {
        send.fill(0)
        receive.fill(0)
    }

    override fun toString(): String = "TransportKeys(***)"
}
