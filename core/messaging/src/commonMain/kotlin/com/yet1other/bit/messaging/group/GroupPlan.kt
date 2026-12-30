package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.state.Next
import com.yet1other.bit.common.state.Reducer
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

internal data class GroupPlan(val due: Map<GroupJob, Long> = emptyMap(), val wakeAtMs: Long? = null)

internal sealed interface PlanEvent {
    /** At [atMs], or before it when it is due earlier already. */
    data class Soon(val job: GroupJob, val atMs: Long) : PlanEvent

    /** At [atMs], whatever was planned. */
    data class At(val job: GroupJob, val atMs: Long) : PlanEvent

    data class Fired(val nowMs: Long) : PlanEvent

    data class Gone(val chatId: Long) : PlanEvent

    data object Clear : PlanEvent
}

internal sealed interface PlanEffect {
    data class Run(val job: GroupJob) : PlanEffect

    data class Wake(val atMs: Long) : PlanEffect

    data object NoWake : PlanEffect
}

/** One timer for all of them, so that a timer event lost anywhere is one that the next wish makes up for. */
internal object GroupPlanReducer : Reducer<GroupPlan, PlanEvent, PlanEffect> {
    override fun reduce(state: GroupPlan, event: PlanEvent): Next<GroupPlan, PlanEffect> =
        when (event) {
            is PlanEvent.Soon ->
                state.next(state.due + (event.job to minOf(event.atMs, state.due[event.job] ?: Long.MAX_VALUE)))
            is PlanEvent.At -> state.next(state.due + (event.job to event.atMs))
            is PlanEvent.Gone -> state.next(state.due.filterKeys { (it as? GroupJob.OfGroup)?.chatId != event.chatId })
            PlanEvent.Clear -> state.next(emptyMap())
            is PlanEvent.Fired -> {
                val (now, later) = state.due.entries.partition { it.value <= event.nowMs }
                // The timer is over: what is left needs a new one, also at the same time as before.
                state
                    .copy(wakeAtMs = null)
                    .next(later.associate { it.toPair() }, now.sortedBy { it.value }.map { PlanEffect.Run(it.key) })
            }
        }

    private fun GroupPlan.next(
        due: Map<GroupJob, Long>,
        effects: List<PlanEffect> = emptyList(),
    ): Next<GroupPlan, PlanEffect> {
        val wake = due.values.minOrNull()
        val timer =
            when (wake) {
                wakeAtMs -> null
                null -> PlanEffect.NoWake
                else -> PlanEffect.Wake(wake)
            }
        return Next(GroupPlan(due, wake), effects + listOfNotNull(timer))
    }
}
