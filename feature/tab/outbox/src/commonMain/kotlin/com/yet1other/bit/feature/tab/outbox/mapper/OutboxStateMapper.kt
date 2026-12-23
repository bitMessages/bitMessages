package com.yet1other.bit.feature.tab.outbox.mapper

import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.outbox.OutboxContent
import com.yet1other.bit.domain.outbox.OutboxItem
import com.yet1other.bit.domain.outbox.OutboxTimeLimit
import com.yet1other.bit.domain.outbox.canSendAgain
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.tab.outbox.OutboxComponent
import com.yet1other.bit.feature.tab.outbox.OutboxComponent.Preview
import com.yet1other.bit.feature.tab.outbox.OutboxComponent.Reason
import com.yet1other.bit.feature.tab.outbox.OutboxComponent.Recipient
import com.yet1other.bit.feature.tab.outbox.OutboxComponent.TimeLeft
import com.yet1other.bit.feature.tab.outbox.store.OutboxStore
import kotlin.time.Duration
import kotlin.time.Instant

/** In the repository's order, oldest first. Nobody records when a peer left, so "out of range" has no time. */
internal fun OutboxStore.State.toModel(): OutboxComponent.Model {
    val cards = items.map { it.toCard(peers[it.peer]?.name ?: PeerName(nickname = null, code = it.peer.code), now) }
    val failed = cards.count { it.failed }
    return OutboxComponent.Model(items = cards, waiting = cards.size - failed, failed = failed)
}

private fun OutboxItem.toCard(name: PeerName, now: Instant): OutboxComponent.Item {
    val failed = status == DeliveryStatus.Failed
    return OutboxComponent.Item(
        key = key,
        chat = chat,
        recipient = Recipient.Person(name),
        initials = initialOf(name),
        colorIndex = peer.colorIndex,
        preview = when (val content = content) {
            is OutboxContent.Text -> Preview.Text(content.text)
            is OutboxContent.Voice -> Preview.Voice(voiceLength(content.duration))
        },
        reason = reason(),
        progress = null,
        timeLeft = when {
            !failed -> TimeLeft.FailsIn(hoursUntil(expiresAt, now))
            canSendAgain(sentAt, now) -> TimeLeft.NotDeliveredAfter(OutboxTimeLimit.inWholeHours.toInt())
            else -> TimeLeft.TooOldToSendAgain
        },
        failed = failed,
    )
}

/**
 * On its way: Sending. On the next phone: waiting for the recipient's. Queued with no path (the peer is not nearby,
 * so no Established session over a Ready link): out of range. Queued while nearby: in range, not sent yet.
 */
private fun OutboxItem.reason(): Reason = when {
    status == DeliveryStatus.Failed -> Reason.TimeLimitEnded
    status == DeliveryStatus.Sending -> Reason.Sending
    status == DeliveryStatus.Sent -> Reason.WaitingForRecipient
    !nearby -> Reason.PeerOutOfRange(since = null)
    else -> Reason.InRangeNotSent
}

/** Started hours count whole, so it reads 72 at first and never 0; a clock that was set back cannot make it more. */
private fun hoursUntil(end: Instant, now: Instant): Int =
    ((end - now).inWholeMilliseconds.coerceAtLeast(1) + HourMs - 1).div(HourMs).coerceAtMost(OutboxTimeLimit.inWholeHours).toInt()

private const val HourMs = 3_600_000L

/** "0:12", whole seconds rounded up, as in Chats. */
private fun voiceLength(length: Duration): String {
    val seconds = (length.inWholeMilliseconds + 999) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** The avatar letter: the first character of the nickname, else of the code. A surrogate pair stays whole. */
private fun initialOf(name: PeerName): String {
    val text = name.nickname?.trim()?.takeIf { it.isNotEmpty() } ?: name.code
    if (text.length > 1 && text[0].isHighSurrogate() && text[1].isLowSurrogate()) return text.take(2)
    // Only a letter with a one-character upper case is raised ("ß" stays).
    return text.take(1).let { first -> first.uppercase().takeIf { it.length == 1 } ?: first }
}
