package com.yet1other.bit.feature.groupchat

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.feature.groupchat.dialog.leave.LeaveGroupComponent
import com.yet1other.bit.feature.groupchat.menu.group.GroupMenuComponent
import com.yet1other.bit.feature.groupchat.menu.message.MessageMenuComponent
import com.yet1other.bit.feature.groupchat.page.members.MembersComponent

/**
 * C4 local group chat (design: Group, Group-states, Groupmgmt-states). Every local group is private and
 * invite-only, so the header shows the lock only. Header: initials, name, mute icon, "8 members · 4 in area" or
 * "Out of range"; tapping it opens the member list ([pageSlot], shared-element motion from the title pill).
 * Messages: text and albums from members (runs from one sender join), own messages with group delivery
 * ("Waiting for 7 members", "Delivered to 1 of 7"), system lines (out of range, added, left, removed, renamed).
 * No reactions in groups (pass 4): the message menu has no emoji row. Banners: more than 50 % of the other members
 * out of range, and the whole group out of range (text waits, photos off, Archive / Mute).
 *
 * Children: the group menu and the message menu in [menuSlot], the Leave confirmation in [dialogSlot], the member
 * list (management: rename, remove, invite) in [pageSlot].
 *
 * No Default yet: groups come with **M6** (docs/architecture/12-milestones.md), group albums with **M7**. The
 * Default needs, in `core:domain`: a `GroupRepository` (group header with name, member count, reach and mute /
 * archive flags; messages with per-member delivery from the Group Outbox; `sendText` with reply; `sendAgain` to
 * the members who did not get it; `leave`; `mute`; `archive`), member reachability from `PeerDirectory` (M3) for
 * the counts and the "more than 50 %" banner, group system events (roster changes from the signed roster and
 * GROUP_KEY_UPDATE, ADR-012) and, for albums, `FileTransfer` for group photos that go only to members in range
 * (ADR-023). A group is a chat in the chat list, so it is opened by its [ChatId].
 */
interface GroupComponent : BackHandlerOwner {
    val model: Value<Model>

    /** The group menu ([Menu.Options]) or the message menu ([Menu.MessageActions]). */
    val menuSlot: Value<ChildSlot<*, Menu>>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    /** The member list, over the chat on a phone. */
    val pageSlot: Value<ChildSlot<*, Page>>

    fun onBackClicked()

    /** The title pill: opens the member list. */
    fun onHeaderClicked()

    /** More options: opens the group menu (Members, Mute or Unmute, Archive, Leave group). */
    fun onMenuClicked()

    /** Long press on a bubble or an album: the message menu (no emoji row in groups). */
    fun onMessageLongPressed(key: MessageKey)

    /** Swipe right on a bubble past the threshold (the UI plays the haptic): the reply preview in the composer. */
    fun onSwipedToReply(key: MessageKey)

    fun onReplyCancelled()

    fun onTextChanged(text: String)

    fun onSendClicked()

    /**
     * Attach photo or file; only while [Composer.canAttach]. Opens the attachment sheet, which is drawn for C3 and
     * comes to groups with M7 (the Preview does nothing).
     */
    fun onAttachClicked()

    /** "Send again" under a failed own message: sends it again to the members who did not get it. */
    fun onSendAgainClicked(key: MessageKey)

    /** A downloaded tile of an album ([Tile.State.Done]): opens the media viewer. */
    fun onPhotoClicked(key: MessageKey, index: Int)

    /** A not-downloaded tile ([Tile.State.Preview]): starts the download. */
    fun onPhotoDownloadClicked(key: MessageKey, index: Int)

    /** A failed tile: tries again. */
    fun onPhotoRetryClicked(key: MessageKey, index: Int)

    /** A downloading tile: stops it (the tile goes back to the blurred preview). */
    fun onPhotoCancelClicked(key: MessageKey, index: Int)

    /** Mute or unmute (the out-of-range banner's Mute button; the menu does the same through [Menu.Options]). */
    fun onMuteClicked()

    /** Archive (the out-of-range banner's Archive button; the menu does the same through [Menu.Options]). */
    fun onArchiveClicked()

    data class Model(
        val name: String,
        /** Up to 2 letters for the group avatar ("CB"). */
        val initials: String,
        /** Identity palette index (0-7) of the group avatar. */
        val colorIndex: Int,
        /** Members including you ("8 members"). */
        val memberCount: Int,
        val reach: Reach,
        val muted: Boolean,
        val archived: Boolean,
        /** The empty state says "You created Camp B." only for the creator. */
        val createdByYou: Boolean,
        val banner: Banner?,
        /** In display order, oldest first. Empty: "No messages yet". */
        val messages: List<Message>,
        val composer: Composer,
    )

    /** The header's reach. */
    sealed interface Reach {
        /** "4 in area" (radar): members reachable now, you not counted. */
        data class InArea(val count: Int) : Reach

        /** "Out of range" (link_off): no member is reachable. */
        data object OutOfRange : Reach
    }

    sealed interface Banner {
        /**
         * "Most members are out of range now": more than 50 % of the other members (design value). Body:
         * "[away] of [others] other members are out of range now. Text messages wait …".
         */
        data class MostAway(val away: Int, val others: Int) : Banner

        /**
         * "This group is out of range": text waits, photos are not sent, the group moved to Recent / Out of range,
         * history kept [historyDays] days. Has Archive and Mute buttons ([onArchiveClicked], [onMuteClicked]).
         */
        data class OutOfRange(val historyDays: Int) : Banner
    }

    sealed interface Message {
        val key: MessageKey

        /**
         * A text bubble. [sender] is null for your own messages, which carry [delivery]. [joinPrevious] /
         * [joinNext]: the bubble is part of a run from one sender (header once, 2 dp gap, 4 dp inner corners); a
         * quote or a note under a bubble breaks the run.
         */
        data class Text(
            override val key: MessageKey,
            val sender: Sender?,
            val text: String,
            val time: String,
            val quote: Quote?,
            val delivery: Delivery?,
            val joinPrevious: Boolean,
            val joinNext: Boolean,
        ) : Message

        /** An album (C3/C4 media grid). [sender] null = yours. The grid shows the first 4 [tiles], the 4th with "+N". */
        data class Album(
            override val key: MessageKey,
            val sender: Sender?,
            val tiles: List<Tile>,
            val totalBytes: Long,
            val time: String,
            val delivery: Delivery?,
        ) : Message

        /** A system line (icon + text), centred. */
        data class Event(
            override val key: MessageKey,
            val event: GroupEvent,
        ) : Message
    }

    /** Who wrote an incoming message: the run header shows the avatar initial and the nickname. */
    data class Sender(
        val member: MemberKey,
        val nickname: String,
        val initial: String,
        val colorIndex: Int,
    )

    /** The quoted block of a reply. [from] null = you. */
    data class Quote(
        val message: MessageKey,
        val from: String?,
        val text: String,
    )

    /**
     * Delivery of an own group message (Group Outbox, per-member acks). The bubble note: [Status.Queued] with
     * [delivered] 0 = "Waiting for [members] members", more = "Delivered to [delivered] of [members]";
     * [Status.Failed] = "Not delivered to N members" + Send again. [members]: the other members when it was sent.
     */
    data class Delivery(
        val status: Status,
        val delivered: Int,
        val members: Int,
    ) {
        /** Icons: schedule, check, outbox, done_all, error (13-ui-coverage status icon map). */
        enum class Status { Sending, Sent, Queued, Delivered, Failed }
    }

    /** One photo of an album. [index]: its place in the album, passed back by the tile intents. */
    data class Tile(
        val index: Int,
        val state: State,
        val picture: Picture,
    ) {
        sealed interface State {
            /** Downloaded (or yours): the photo. */
            data object Done : State

            /** Not downloaded: blurred preview with the download icon and the size (decision 2.5). */
            data class Preview(val bytes: Long) : State

            /** Downloading: "1.1 of 3.8 MB" and a progress ring. */
            data class Loading(val doneBytes: Long, val totalBytes: Long) : State

            data object Failed : State

            /** Own photo waiting in the Outbox. */
            data object Queued : State
        }
    }

    /**
     * What a tile shows. [file]: the local file once downloaded (or yours); [blurhash]: the offer's preview
     * (ADR-014); [aspectRatio]: width / height, used for a single photo (height clamped 120-320 dp);
     * [placeholderColor]: identity palette index (0-7) the UI fills before the image loads, and in previews
     * ("coloured tiles stand in for photos").
     */
    data class Picture(
        val file: String?,
        val blurhash: String?,
        val aspectRatio: Float,
        val placeholderColor: Int,
    )

    /** System lines. [by] null = you ("You removed Levan. New key sent"). */
    sealed interface GroupEvent {
        /** link_off: "Giorgi and 4 others went out of range" ([others] 0: "Giorgi went out of range"). */
        data class WentOutOfRange(val first: String, val others: Int) : GroupEvent

        /** link_off: "You left the area at 14:40". */
        data class YouLeftArea(val time: String) : GroupEvent

        /** person_add: "Ana added Dato". */
        data class MemberAdded(val by: String?, val member: String) : GroupEvent

        /** logout: "Giorgi left the group". */
        data class MemberLeft(val member: String) : GroupEvent

        /** person_remove: "You removed Levan. New key sent" / "Ana removed Levan". */
        data class MemberRemoved(val by: String?, val member: String) : GroupEvent

        /** edit: "You renamed the group to Camp B east". */
        data class Renamed(val by: String?, val name: String) : GroupEvent
    }

    /**
     * The composer: attach, the field ("Message to Camp B"), the mic (always disabled: voice notes after the beta,
     * ADR-017) and Send. [counter]: characters left from 80 % of 4 096 bytes (negative = over, Send off, hint).
     * [canAttach] false while no member is in range: Attach is disabled and the pill shows "Text messages wait
     * for members. Photos need members in range." above the field. Sending text is allowed out of range (it waits).
     */
    data class Composer(
        val text: String,
        val replyTo: Quote?,
        val counter: Int?,
        val canSend: Boolean,
        val canAttach: Boolean,
        val canRecordVoice: Boolean,
    )

    sealed interface Menu {
        class Options(val component: GroupMenuComponent) : Menu

        class MessageActions(val component: MessageMenuComponent) : Menu
    }

    sealed interface Dialog {
        class Leave(val component: LeaveGroupComponent) : Dialog
    }

    sealed interface Page {
        class Members(val component: MembersComponent) : Page
    }

    sealed interface Output {
        data object Back : Output

        /** After Leave group: the chat is gone from the lists. */
        data object Left : Output

        /** A member's private chat (member list, Message privately). */
        data class OpenChat(val chat: ChatId) : Output

        /** A member's profile (member list, View profile). */
        data class OpenProfile(val chat: ChatId) : Output

        /** Invite peers in this area (member list): the people picker of C8. */
        data class InvitePeers(val group: ChatId) : Output

        /** A downloaded photo of an album, in the media viewer (C12). */
        data class OpenMedia(val chat: ChatId, val message: MessageKey, val index: Int) : Output
    }

    fun interface Factory {
        /** [group]: the group's chat. */
        operator fun invoke(
            componentContext: ComponentContext,
            group: ChatId,
            onOutput: (Output) -> Unit,
        ): GroupComponent
    }
}
