package com.yet1other.bit.feature.groups.person

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/** The clock today, the weekday this week, else the date. */
sealed interface SeenTime {
    data class Today(val clock: String) : SeenTime

    data class ThisWeek(val day: DayOfWeek) : SeenTime

    data class Earlier(val date: LocalDate) : SeenTime
}
