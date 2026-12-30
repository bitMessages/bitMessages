package com.yet1other.bit.feature.chat.sheet.info.mapper

import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.feature.chat.main.mapper.quotedBody
import com.yet1other.bit.feature.chat.mapper.momentOf
import com.yet1other.bit.feature.chat.mapper.toStatus
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.Path
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.Receipt
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.Step
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.StepKind
import com.yet1other.bit.feature.chat.sheet.info.store.MessageInfoStore
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * The steps of an own message from its stored times; the peer's message gets its arrival time and its Path. No
 * transport: which bearer carried a message is not stored.
 */
internal fun MessageInfoStore.State.toModel(zone: TimeZone, now: Instant): MessageInfoComponent.Model {
    val today = now.toLocalDateTime(zone).date
    val found = message
    val arrived = details?.receivedAt?.takeIf { found?.mine == false }
    return MessageInfoComponent.Model(
        body = found?.quotedBody(),
        mine = found?.mine == true,
        status = found?.status?.toStatus(),
        at = found?.let { momentOf(arrived ?: it.at, zone, today) },
        steps = found?.let { stepsOf(it, details, zone, today) }.orEmpty(),
        transport = null,
        path = details?.takeIf { found?.mine == false }?.hops?.let(::pathOf),
        editedAt = details?.editedAt?.takeIf { found != null }?.let { momentOf(it, zone, today) },
        editWaiting = found?.mine == true && details?.editWaiting == true,
        receipts =
            details
                ?.takeIf { found?.mine == true }
                ?.receipts
                .orEmpty()
                .map { (peer, delivered) ->
                    Receipt(peer.id, peer.name, peer.avatar, peer.verified, delivered)
                },
    )
}

/**
 * Sent, then Delivered and Read where their times are stored, never past the status the sheet shows (the two are read
 * apart, so a time can come before its status). Sent is shown at the time the message was written: when it first left
 * the phone is not stored (M4). Queued and Sending have no steps: the sheet shows their status.
 */
private fun stepsOf(message: ChatMessage, details: MessageDetails?, zone: TimeZone, today: LocalDate): List<Step> {
    if (!message.mine || details == null) return emptyList()
    if (
        message.status != DeliveryStatus.Sent &&
            message.status != DeliveryStatus.Delivered &&
            message.status != DeliveryStatus.Read
    ) {
        return emptyList()
    }
    return buildList {
        add(Step(StepKind.Sent, momentOf(details.sentAt, zone, today)))
        details.deliveredAt
            ?.takeIf { message.status != DeliveryStatus.Sent }
            ?.let { add(Step(StepKind.Delivered, momentOf(it, zone, today))) }
        details.readAt
            ?.takeIf { message.status == DeliveryStatus.Read }
            ?.let { add(Step(StepKind.Read, momentOf(it, zone, today))) }
    }
}

/** The relays' own count, not verified (relays change it): shown, never used to decide anything. */
private fun pathOf(hops: Int): Path? =
    when {
        hops < 0 -> null
        hops == 0 -> Path.Direct
        else -> Path.ViaHops(hops)
    }
