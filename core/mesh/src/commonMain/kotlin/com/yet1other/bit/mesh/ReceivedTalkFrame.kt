package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.transport.PeerId

/** [frame] came over the link that [from] proved to be at the other end of. Not decrypted yet. */
class ReceivedTalkFrame(val from: PeerId, val frame: TalkFrame)
