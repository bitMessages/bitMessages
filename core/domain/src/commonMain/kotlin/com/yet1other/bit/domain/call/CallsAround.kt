package com.yet1other.bit.domain.call

import com.yet1other.bit.domain.peer.model.PeerId

/** Who can be called now. [near]: everybody with a link of their own to this phone; true: they can take a call. */
data class CallsAround(
    private val support: CallSupport,
    private val meshOn: Boolean,
    private val near: Map<PeerId, Boolean>,
) {
    /** For a call that nobody has to answer, as in a group. */
    val own: CallReach
        get() =
            when {
                support == CallSupport.Off -> CallReach.Off
                support == CallSupport.No -> CallReach.ThisPhoneCannot
                !meshOn -> CallReach.MeshOff
                else -> CallReach.Ready
            }

    fun reach(peer: PeerId): CallReach =
        if (own != CallReach.Ready) own
        else
            when (near[peer]) {
                null -> CallReach.NotInRange
                false -> CallReach.TheyCannot
                true -> CallReach.Ready
            }

    companion object {
        /** Before anything is known, and in a build without calls. */
        val Off: CallsAround = CallsAround(CallSupport.Off, meshOn = false, near = emptyMap())
    }
}
