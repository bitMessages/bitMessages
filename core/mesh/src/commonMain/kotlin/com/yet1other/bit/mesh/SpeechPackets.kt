package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SpeechSendResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The sound of calls at the router. A TALK_FRAME goes over the one link that the other phone proved to be at the other
 * end of ([MeshRouter.setBound]), and is never relayed, acked or sent again. The router doesn't look for repeated ones:
 * the call has a replay window of its own.
 */
interface SpeechPackets {
    /** The router waits for no collector: the oldest of [WAITING] frames gives way. */
    val talkFrames: Flow<ReceivedTalkFrame>
        get() = emptyFlow()

    /** LinkGone when there is no such link to [to]. Any thread, never suspends. */
    fun sendTalkFrame(to: PeerId, frame: TalkFrame): SpeechSendResult = SpeechSendResult.LinkGone

    companion object {
        const val WAITING = 64
    }
}
