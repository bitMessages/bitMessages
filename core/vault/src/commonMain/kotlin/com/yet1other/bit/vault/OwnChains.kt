package com.yet1other.bit.vault

/**
 * What this phone writes with. Written ahead: every counter below that of a chain here may have been used, so it is
 * where a chain goes on after a start. [epochKey]: on the creator's phone, until every member has it.
 */
class OwnChains(val chains: MemberChains, val epochKey: ByteArray? = null) {
    override fun toString(): String = "OwnChains(***)"
}
