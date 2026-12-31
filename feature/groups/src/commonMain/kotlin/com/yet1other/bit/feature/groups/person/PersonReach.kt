package com.yet1other.bit.feature.groups.person

import com.yet1other.bit.domain.peer.model.Peer
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime

/** Under a name: "Nearby", else "Seen 13:05", or "Not nearby" when it is not known since when. */
sealed interface PersonReach {
    data object Nearby : PersonReach

    data class Seen(val at: SeenTime?) : PersonReach

    companion object {
        fun of(peer: Peer, near: Boolean, zone: TimeZone, now: Instant): PersonReach =
            if (near) Nearby else Seen(peer.lastSeen?.toSeenTime(zone, now))
    }
}

/** The clock today, the weekday this week, else the date. */
sealed interface SeenTime {
    data class Today(val clock: String) : SeenTime

    data class ThisWeek(val day: DayOfWeek) : SeenTime

    data class Earlier(val date: LocalDate) : SeenTime
}

private fun Instant.toSeenTime(zone: TimeZone, now: Instant): SeenTime {
    val at = toLocalDateTime(zone)
    val days = at.date.daysUntil(now.toLocalDateTime(zone).date)
    return when {
        days <= 0 -> SeenTime.Today("${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}")
        days < 7 -> SeenTime.ThisWeek(at.date.dayOfWeek)
        else -> SeenTime.Earlier(at.date)
    }
}
