package com.yet1other.bit.common.state

data class Next<S, X>(val state: S, val effects: List<X> = emptyList())
