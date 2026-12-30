package com.yet1other.bit.feature.chat.sheet.forward

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.main.ChatComponent
import kotlinx.coroutines.Deferred

/**
 * Forward to (Chat.dc.html "forward", "forward-photo"): what is forwarded, a search field, then people and groups with
 * a checkbox each, and "Send to 1 chat".
 *
 * Texts and photos to private chats and Saved messages work ([DefaultForwardComponent], handoff task 5); groups take
 * texts only. Saved messages is always the first target. A forwarded message is a new message of yours: it carries no
 * reply, reactions, original time or author, and the recipient cannot see that it was forwarded. Only a copy in Saved
 * messages keeps its author's label, and only of a text.
 */
interface ForwardComponent {
    val model: Value<Model>

    fun onQueryChanged(query: String)

    /** Checks or unchecks a target; nothing for one that is not [Target.available]. */
    fun onTargetClicked(chat: ChatId)

    fun onSendClicked()

    fun onDismissed()

    data class Model(
        /** chat_bubble with the quoted text, or image "Photo · 800 KB". */
        val body: ChatComponent.Body,
        val query: String,
        /** Filtered by [query]. */
        val targets: List<Target>,
        /** "Send to 1 chat". */
        val checked: Int,
        val canSend: Boolean,
        /** How many messages go: "3 messages" above the quote when more than one. */
        val count: Int = 1,
    )

    data class Target(
        val chat: ChatId,
        val kind: TargetKind,
        /**
         * The nickname, else the code; the group's name. Empty for [TargetKind.Saved]: the UI writes "Saved messages".
         */
        val name: String,
        /** "N", "CB". */
        val initials: String,
        val colorIndex: Int?,
        val reach: TargetReach,
        /** False: 38 % opacity, not checkable, "Not available" for the screen reader. */
        val available: Boolean,
        val checked: Boolean,
        /** Who a [TargetKind.Person] is: drawn as the nickname and the code apart (ADR-055 §2). */
        val peer: PeerName? = null,
        /** Null when it is not known: [initials] on [colorIndex]. */
        val avatar: Avatar? = null,
    )

    enum class TargetKind {
        /** Saved messages, on this phone only. */
        Saved,
        Person,
        Group,
    }

    /** The line under the name, with its icon. */
    sealed interface TargetReach {
        /** smartphone "Only on this phone" (Saved messages). */
        data object OnThisPhone : TargetReach

        /** radar "Nearby". */
        data object Nearby : TargetReach

        /** link_off "Out of range. Waits in the Outbox." */
        data object WaitsInOutbox : TargetReach

        /** link_off "Out of range. Photos go only to people nearby." (not available). */
        data object PhotosOnlyNearby : TargetReach

        /** group "8 members". */
        data class Members(val count: Int) : TargetReach

        /** group "4 members in range get it" (a photo to a group). */
        data class MembersInRange(val count: Int) : TargetReach
    }

    sealed interface Output {
        data object Dismissed : Output

        /**
         * Send was pressed: the sheet closes and the sending goes on without it. The parent says how it ended once
         * [result] is there, and not before.
         */
        data class Sent(val result: Deferred<ForwardResult>) : Output
    }

    fun interface Factory {
        /** [keys]: the messages to forward, in list order. */
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            keys: List<MessageKey>,
            onOutput: (Output) -> Unit,
        ): ForwardComponent
    }
}
