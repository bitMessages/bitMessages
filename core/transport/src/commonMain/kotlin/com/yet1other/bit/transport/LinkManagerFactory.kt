package com.yet1other.bit.transport

import kotlinx.coroutines.CoroutineScope

/** Creates the link manager of one runtime run: the identity is known only after the vault opened. */
fun interface LinkManagerFactory {
    fun create(self: PeerId, scope: CoroutineScope): LinkManager
}
