package com.yet1other.bit.messaging.group.model

import com.yet1other.bit.transport.PeerId

/** What the group engine does later. Each is due at most once: a second wish for it moves it or changes nothing. */
internal sealed interface GroupJob {
    /** Of one group: goes with it. */
    sealed interface OfGroup : GroupJob {
        val chatId: Long
    }

    /** Say "what I have". */
    data class Have(override val chatId: Long, val epoch: Long) : OfGroup

    /** Send an own text again that somebody in reach lacks. */
    data class Repeat(override val chatId: Long, val epoch: Long) : OfGroup

    /** The creator tells the members what they do not know yet; a member that lost its keys asks for them. */
    data class Tell(override val chatId: Long) : OfGroup

    /** Tell a neighbor what is here, so that it gives what is missing. [answer]: and ask for the same. */
    data class Sync(val peer: PeerId, val answer: Boolean) : GroupJob

    /** Say once more that this phone left. */
    data object Farewell : GroupJob

    /** Open what came before Join. */
    data class Open(override val chatId: Long) : OfGroup

    /** Move the chains of the others behind what the database counts as had. */
    data object CatchUp : GroupJob

    /** Write the chains of the others. */
    data object Store : GroupJob

    data object Sweep : GroupJob
}
