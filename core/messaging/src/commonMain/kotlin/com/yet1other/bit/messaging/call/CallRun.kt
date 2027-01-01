package com.yet1other.bit.messaging.call

import com.yet1other.bit.mesh.SpeechPackets
import com.yet1other.bit.protocol.SessionLayer
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope

/** One run of the mesh, as far as calls need it. [scope] ends with it. */
internal class CallRun(
    val self: PeerId,
    val session: SessionLayer,
    val speech: SpeechPackets,
    val scope: CoroutineScope,
)
