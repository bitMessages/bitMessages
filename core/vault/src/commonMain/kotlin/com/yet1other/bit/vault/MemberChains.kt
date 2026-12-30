package com.yet1other.bit.vault

import com.yet1other.bit.crypto.group.ChainKey

/** Where both chains of a member stand. */
class MemberChains(val content: ChainKey, val state: ChainKey) {
    fun destroy() {
        content.destroy()
        state.destroy()
    }

    override fun toString(): String = "MemberChains(***)"
}
