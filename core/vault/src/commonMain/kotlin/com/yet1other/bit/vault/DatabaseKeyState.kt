package com.yet1other.bit.vault

/** What the store says about the key of the database (ADR-006 §4). Never printed with the key. */
sealed interface DatabaseKeyState {
    class Present(val key: ByteArray) : DatabaseKeyState {
        override fun toString(): String = "Present(***)"
    }

    /** The store was read and has no key. */
    data object Absent : DatabaseKeyState

    /**
     * The phone was not unlocked since its start, or the store refuses for now. It says nothing about the key: ask
     * again.
     */
    data object Unavailable : DatabaseKeyState

    /**
     * There is an entry, and it is proven that it cannot be opened, or what was in it is no key. No later try helps.
     */
    data object Damaged : DatabaseKeyState
}
