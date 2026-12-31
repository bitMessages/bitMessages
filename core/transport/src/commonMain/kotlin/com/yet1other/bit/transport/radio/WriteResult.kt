package com.yet1other.bit.transport.radio

sealed interface WriteResult {
    data object Sent : WriteResult

    data object Disconnected : WriteResult

    data class Failed(val reason: String) : WriteResult
}
