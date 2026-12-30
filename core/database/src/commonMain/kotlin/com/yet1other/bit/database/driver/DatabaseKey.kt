package com.yet1other.bit.database.driver

/**
 * The key of the encrypted database (ADR-006): 32 random bytes, used as they are, without a password function. Never
 * logged, never in SQL: both platforms hand it over through the C function for keys, so that no error text can hold it.
 */
class DatabaseKey(private val bytes: ByteArray) {
    init {
        require(bytes.size == SIZE) { "a database key has $SIZE bytes" }
    }

    /**
     * `x'<64 hex digits>'` as ASCII, SQLCipher's form of a raw key. A new array each time; the caller clears it when it
     * can.
     */
    internal fun raw(): ByteArray {
        val raw = ByteArray(2 * SIZE + 3)
        raw[0] = 'x'.code.toByte()
        raw[1] = '\''.code.toByte()
        for ((i, byte) in bytes.withIndex()) {
            raw[2 + 2 * i] = DIGITS[(byte.toInt() shr 4) and 0xF].code.toByte()
            raw[3 + 2 * i] = DIGITS[byte.toInt() and 0xF].code.toByte()
        }
        raw[raw.lastIndex] = '\''.code.toByte()
        return raw
    }

    override fun toString(): String = "DatabaseKey(***)"

    companion object {
        const val SIZE = 32
        private const val DIGITS = "0123456789abcdef"
    }
}

/**
 * [version] is what `PRAGMA cipher_version` says. Plain SQLite knows no such pragma and answers with nothing; it would
 * also take a key without a word and write in the clear. Asked on every connection before the first other statement.
 */
internal fun checkCipher(version: String?) =
    check(!version.isNullOrEmpty()) { "the SQLite of this build does not encrypt" }
