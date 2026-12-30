package com.yet1other.bit.audio

import platform.Foundation.NSLock

internal actual fun draftLock(): DraftLock =
    object : DraftLock {
        private val lock = NSLock()

        override fun <T> hold(block: () -> T): T {
            lock.lock()
            try {
                return block()
            } finally {
                lock.unlock()
            }
        }
    }
