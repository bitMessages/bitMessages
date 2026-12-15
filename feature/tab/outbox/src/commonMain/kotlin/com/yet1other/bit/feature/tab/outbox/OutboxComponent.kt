package com.yet1other.bit.feature.tab.outbox

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.MessageKey

/**
 * C9 Outbox: the summary ("2 waiting · 1 failed" or "Nothing waiting"), one platform line, and a card per message
 * that waits: who it goes to, the text or "Photo · 800 KB", why it waits (with group progress), the time left, and
 * Cancel / Retry now (Delete / Send again once it failed). The failed count is the Outbox badge in the navigation
 * bar (TabComponent.Model.outboxFailed).
 *
 * The Model carries what the domain can do today: [Model.actions] is false while there is no Cancel or Retry, a card
 * has no [Item.timeLeft] while nothing ends a wait, and [Reason.PeerOutOfRange] has no time while nobody records when
 * the peer left. The time limit, Failed, Cancel, Retry now and Send again come with M4's delivery work.
 * [PreviewOutboxComponent] draws the design.
 */
interface OutboxComponent {
    val model: Value<Model>

    /** Cancel while it waits, Delete once it failed. */
    fun onCancelClicked(key: MessageKey)

    /** Retry now while it waits, Send again once it failed. */
    fun onRetryClicked(key: MessageKey)

    data class Model(
        /** Oldest first. Empty: "Nothing waiting" and the line that explains what waits here. */
        val items: List<Item>,
        val waiting: Int,
        val failed: Int,
        /** Cancel / Retry now (Delete / Send again once failed) exist; false hides the cards' buttons. */
        val actions: Boolean,
    )

    data class Item(
        val key: MessageKey,
        val chat: ChatId,
        val name: String,
        /** One letter for a person, two for a group. */
        val initials: String,
        val colorIndex: Int?,
        val group: Boolean,
        val preview: Preview,
        val reason: Reason,
        /** Group delivery 0..1 for the progress bar; null for no bar. */
        val progress: Float?,
        /** Null while nothing ends a wait (no time limit yet): the card has no time line. */
        val timeLeft: TimeLeft?,
        val failed: Boolean,
    )

    sealed interface Preview {
        data class Text(val text: String) : Preview

        /** "Photo · 800 KB". */
        data class Photo(val bytes: Long) : Preview
    }

    /** Why it waits, or why it failed. [since] is the formatted clock ("13:05"). */
    sealed interface Reason {
        /** "Peer out of range since 13:05", or "Peer out of range" when [since] is not known. */
        data class PeerOutOfRange(val since: String?) : Reason

        /** "Sending now": on its way to the next phone, which has not acknowledged it yet. */
        data object Sending : Reason

        /**
         * "Waiting for the recipient's phone": the next phone has it (Sent, a hop ack), but the recipient has not
         * confirmed storing it. A relay's ack never ends the wait (ADR-028); only Delivered or Read does.
         */
        data object WaitingForRecipient : Reason

        /**
         * "Peer in range, not sent yet": Queued while the peer is nearby (an Established session over a Ready link).
         * It was just queued, waits out a backoff, or got no hop ack; it promises no next try. With no path at all the
         * peer is not nearby, and the reason is [PeerOutOfRange].
         */
        data object InRangeNotSent : Reason

        /** "No peers nearby since 14:40". */
        data class NoPeersNearby(val since: String) : Reason

        /** "This photo goes when Sam is nearby.": photos and files go only over a direct link. */
        data object WaitsUntilNearby : Reason

        /** "Delivered to 3 of 7". */
        data class DeliveredTo(val delivered: Int, val members: Int) : Reason

        /** "Waiting for 7 members". */
        data class WaitingForMembers(val members: Int) : Reason

        /** "Failed: the Outbox time limit ended". */
        data object TimeLimitEnded : Reason

        /** "Not delivered to 4 members". */
        data class NotDeliveredTo(val members: Int) : Reason
    }

    sealed interface TimeLeft {
        /** "Fails in 70 h". */
        data class FailsIn(val hours: Int) : TimeLeft

        /** "Not delivered after 72 h". */
        data class NotDeliveredAfter(val hours: Int) : TimeLeft

        /** "Delivered to 3 of 7. The Outbox time limit ended". */
        data class PartlyDelivered(val delivered: Int, val members: Int) : TimeLeft
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext): OutboxComponent
    }
}
