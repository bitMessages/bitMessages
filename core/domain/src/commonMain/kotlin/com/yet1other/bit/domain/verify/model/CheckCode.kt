package com.yet1other.bit.domain.verify.model

/** 2 groups of 4 hex, "A7F3 09C2". Computed on each phone, never sent. */
data class CheckCode(val groups: List<String>) {
    override fun toString(): String = "CheckCode(***)"
}
