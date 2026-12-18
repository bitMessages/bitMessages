package com.yet1other.bit.feature.chat.mapper

import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.PeerInitial
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.Moment
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** "14:03": 24 h; the UI may re-format for a 12 h locale later. */
internal fun clockOf(at: LocalDateTime): String =
    "${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"

internal fun clockOf(at: Instant, zone: TimeZone): String = clockOf(at.toLocalDateTime(zone))

/** Today, Yesterday or the date (a date after [today] is named by its date too). */
internal fun dayLabelOf(date: LocalDate, today: LocalDate): DayLabel =
    when (date.daysUntil(today)) {
        0 -> DayLabel.Today
        1 -> DayLabel.Yesterday
        else -> DayLabel.Date(date)
    }

internal fun momentOf(at: Instant, zone: TimeZone, today: LocalDate): Moment {
    val local = at.toLocalDateTime(zone)
    return Moment(dayLabelOf(local.date, today), clockOf(local))
}

internal fun DeliveryStatus.toStatus(): MessageStatus =
    when (this) {
        DeliveryStatus.Queued -> MessageStatus.Queued
        DeliveryStatus.Sending -> MessageStatus.Sending
        DeliveryStatus.Sent -> MessageStatus.Sent
        DeliveryStatus.Delivered -> MessageStatus.Delivered
        DeliveryStatus.Read -> MessageStatus.Read
    }

/**
 * The identity colour index 0-7: the first fingerprint byte mod 8 (13-ui-coverage, C1). The peer code is the first 2 bytes
 * of the PeerId, which are the first fingerprint bytes, so its first two hex digits are that byte. Null when the
 * code is not hex.
 */
internal fun identityColorOf(code: String): Int? = code.take(2).takeIf { it.length == 2 }?.toIntOrNull(16)?.rem(8)

/** The avatar letter of a name, by the same rule as the Chats rows: see [PeerInitial]. */
internal fun initialOf(name: String): String = PeerInitial.of(name)
