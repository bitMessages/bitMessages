package com.yet1other.bit.transport.frame

enum class CloseReason(val code: Int) {
    Other(0),
    Duplicate(1),
    Busy(2),
    Version(3),
    Shutdown(4);

    companion object {
        fun of(code: Int): CloseReason = entries.firstOrNull { it.code == code } ?: Other
    }
}
