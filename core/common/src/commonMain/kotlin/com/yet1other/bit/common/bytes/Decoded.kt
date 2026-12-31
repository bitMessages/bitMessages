package com.yet1other.bit.common.bytes

/** The result of every wire decoder (architecture §5): bad input is a value, never an exception. */
sealed interface Decoded<out T> {
    data class Ok<T>(val value: T) : Decoded<T>

    data class Malformed(val reason: String) : Decoded<Nothing>
}
