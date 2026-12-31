package com.yet1other.bit.messaging.group

import com.yet1other.bit.messaging.group.model.GroupJob
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals

class GroupPlanTest {

    private var state = GroupPlan()

    private fun on(event: PlanEvent): List<PlanEffect> =
        GroupPlanReducer.reduce(state, event).also { state = it.state }.effects

    private val have = GroupJob.Have(1, 1)
    private val repeat = GroupJob.Repeat(1, 1)
    private val sync = GroupJob.Sync(PeerId(7), answer = false)

    @Test
    fun soonNeverPutsAJobOffAndAtDoes() {
        assertEquals(listOf<PlanEffect>(PlanEffect.Wake(50)), on(PlanEvent.Soon(have, 50)))
        assertEquals(emptyList(), on(PlanEvent.Soon(have, 80)))
        assertEquals(listOf<PlanEffect>(PlanEffect.Wake(20)), on(PlanEvent.Soon(have, 20)))
        assertEquals(listOf<PlanEffect>(PlanEffect.Wake(90)), on(PlanEvent.At(have, 90)))
    }

    @Test
    fun oneTimerForTheEarliest() {
        on(PlanEvent.Soon(have, 50))
        assertEquals(emptyList(), on(PlanEvent.Soon(repeat, 70)), "later than the timer")
        assertEquals(listOf(PlanEffect.Run(have), PlanEffect.Wake(70)), on(PlanEvent.Fired(50)))
        assertEquals(listOf<PlanEffect>(PlanEffect.Run(repeat)), on(PlanEvent.Fired(75)))
        assertEquals(GroupPlan(), state)
    }

    /** A timer that fires early, or an old one, starts nothing and leaves a timer. */
    @Test
    fun aTimerThatIsEarlyIsSetAgain() {
        on(PlanEvent.Soon(have, 50))
        assertEquals(listOf<PlanEffect>(PlanEffect.Wake(50)), on(PlanEvent.Fired(49)))
        assertEquals(50, state.wakeAtMs)
    }

    @Test
    fun whatIsDueTogetherRunsInItsOrder() {
        on(PlanEvent.Soon(repeat, 30))
        on(PlanEvent.Soon(have, 10))
        on(PlanEvent.Soon(sync, 20))
        assertEquals(
            listOf<PlanEffect>(PlanEffect.Run(have), PlanEffect.Run(sync), PlanEffect.Run(repeat)),
            on(PlanEvent.Fired(100)),
        )
    }

    @Test
    fun aGroupThatGoesTakesOnlyItsOwnJobs() {
        on(PlanEvent.Soon(have, 10))
        on(PlanEvent.Soon(GroupJob.Have(2, 1), 40))
        on(PlanEvent.Soon(sync, 60))
        assertEquals(listOf<PlanEffect>(PlanEffect.Wake(40)), on(PlanEvent.Gone(1)))
        assertEquals(setOf(GroupJob.Have(2, 1), sync), state.due.keys)
        assertEquals(listOf<PlanEffect>(PlanEffect.NoWake), on(PlanEvent.Clear))
    }
}
