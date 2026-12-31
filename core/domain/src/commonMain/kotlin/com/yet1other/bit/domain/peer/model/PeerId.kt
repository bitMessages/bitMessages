package com.yet1other.bit.domain.peer.model

import kotlin.jvm.JvmInline
import kotlinx.serialization.Serializable

/**
 * A person: the first 8 bytes of the fingerprint of their keys, big-endian (ADR-018). The same value as the transport's
 * `PeerId`; features only see this one (ADR-055 §1). Never logged.
 */
@Serializable
@JvmInline
value class PeerId(val value: Long) {
    /** The first 2 bytes in hex, "3F2A". */
    val code: String
        get() = (value ushr 48).toString(16).padStart(4, '0').uppercase()

    /** The color of the name: the first byte mod 8. It comes from the key, so nobody can choose it. */
    val colorIndex: Int
        get() = (value ushr 56).toInt() % 8

    override fun toString(): String = "PeerId(***)"
}
