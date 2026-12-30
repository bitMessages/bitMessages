package com.yet1other.bit.vault

class StoredGroupKeys(
    val tagKey: ByteArray,
    val headKey: ByteArray,
    val own: OwnChains,
    val others: Map<Int, MemberChains>,
) {
    /** Zeroes them all: for keys that nobody took over. */
    fun destroy() {
        tagKey.fill(0)
        headKey.fill(0)
        own.chains.destroy()
        own.epochKey?.fill(0)
        others.values.forEach(MemberChains::destroy)
    }

    override fun toString(): String = "StoredGroupKeys(***)"
}
