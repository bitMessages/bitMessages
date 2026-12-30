package com.yet1other.bit.data.storage

internal object NoSweep : StorageSweep {
    override suspend fun sweep(nowMs: Long) = true

    override suspend fun giveBack() = Unit
}
