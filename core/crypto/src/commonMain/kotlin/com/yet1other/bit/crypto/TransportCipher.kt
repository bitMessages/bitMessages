package com.yet1other.bit.crypto

/**
 * Noise transport with an explicit 8-byte nonce and a replay window (ADR-004), so the mesh may lose, duplicate and
 * reorder packets: `seal` = `nonce(8, big-endian) ‖ ciphertext ‖ tag(16)`; the ChaChaPoly nonce is the Noise encoding
 * of the same counter. Associated data is empty, as in Noise transport messages.
 *
 * Not thread-safe: one owner (the session manager) uses it.
 */
class TransportCipher(keys: TransportKeys) {
    private val sendKey = keys.send.copyOf()
    private val receiveKey = keys.receive.copyOf()
    private var nextNonce = 0L

    /** Highest nonce opened so far, -1 before the first. */
    private var highest = -1L

    /** Bit i set = nonce (highest - i) was opened; covers [WINDOW] nonces. */
    private val window = LongArray(WINDOW / 64)

    var isDestroyed = false
        private set

    /** Messages sealed so far (rekey after 2^20, ADR-004). */
    val sealed: Long
        get() = nextNonce

    fun seal(plaintext: ByteArray): ByteArray {
        check(!isDestroyed) { "destroyed" }
        check(nextNonce < MAX_NONCE) { "nonce space exhausted: rekey" }
        val n = nextNonce++
        val out = ByteArray(NONCE_SIZE)
        for (i in 0 until NONCE_SIZE) out[i] = (n ushr (8 * (NONCE_SIZE - 1 - i))).toByte()
        return out + ChaChaPoly.seal(sendKey, noiseNonce(n), EMPTY, plaintext)
    }

    fun open(message: ByteArray): OpenResult {
        if (isDestroyed || message.size < NONCE_SIZE + ChaChaPoly.TAG_SIZE) return OpenResult.Invalid
        var n = 0L
        for (i in 0 until NONCE_SIZE) n = (n shl 8) or (message[i].toLong() and 0xFF)
        if (n < 0 || n >= MAX_NONCE) return OpenResult.Invalid
        if (seen(n)) return OpenResult.Replay
        val plaintext =
            ChaChaPoly.open(receiveKey, noiseNonce(n), EMPTY, message.copyOfRange(NONCE_SIZE, message.size))
                ?: return OpenResult.Invalid
        mark(n)
        return OpenResult.Ok(plaintext)
    }

    /** Zeroes both keys; afterwards nothing opens and [seal] fails. For keys whose time is over. */
    fun destroy() {
        isDestroyed = true
        sendKey.fill(0)
        receiveKey.fill(0)
    }

    /** True when [n] was opened already or is older than the window. */
    private fun seen(n: Long): Boolean {
        if (n > highest) return false
        val age = highest - n
        if (age >= WINDOW) return true
        return window[(age / 64).toInt()] and (1L shl (age % 64).toInt()) != 0L
    }

    private fun mark(n: Long) {
        if (n > highest) {
            shift(if (highest < 0) WINDOW.toLong() else n - highest)
            highest = n
        }
        val age = highest - n
        window[(age / 64).toInt()] = window[(age / 64).toInt()] or (1L shl (age % 64).toInt())
    }

    /** Moves the window by [by] nonces toward newer ones. */
    private fun shift(by: Long) {
        if (by >= WINDOW) {
            window.fill(0)
            return
        }
        val words = (by / 64).toInt()
        val bits = (by % 64).toInt()
        for (i in window.indices.reversed()) {
            val from = i - words
            var value = if (from >= 0) window[from] shl bits else 0L
            if (bits != 0 && from - 1 >= 0) value = value or (window[from - 1] ushr (64 - bits))
            window[i] = value
        }
    }

    companion object {
        const val NONCE_SIZE = 8
        const val WINDOW = 1024

        /** 2^64 - 1 is reserved by Noise; the counter is a signed Long here, so stop below 2^63. */
        const val MAX_NONCE = Long.MAX_VALUE
        private val EMPTY = ByteArray(0)
    }
}

sealed interface OpenResult {
    class Ok(val plaintext: ByteArray) : OpenResult

    data object Replay : OpenResult

    data object Invalid : OpenResult
}
