package com.yet1other.bit.domain.verify.model

/** 12 groups of 5 digits. */
data class SafetyNumber(val groups: List<String>) {
    override fun toString(): String = "SafetyNumber(***)"
}
