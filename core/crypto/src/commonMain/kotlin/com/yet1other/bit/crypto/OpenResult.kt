package com.yet1other.bit.crypto

sealed interface OpenResult {
    class Ok(val plaintext: ByteArray) : OpenResult

    data object Replay : OpenResult

    data object Invalid : OpenResult
}
