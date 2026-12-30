package com.yet1other.bit.domain.verify.model

/** [text]: what the QR code holds. [fingerprint]: yours, 8 groups of 4 hex. */
data class MyCode(val text: String, val fingerprint: List<String>) {
    override fun toString(): String = "MyCode(***)"
}
