package com.yet1other.bit.audio

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal actual fun draftLock(): DraftLock =
    object : DraftLock {
        private val lock = ReentrantLock()

        override fun <T> hold(block: () -> T): T = lock.withLock(block)
    }
