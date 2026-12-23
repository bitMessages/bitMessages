package com.yet1other.bit.feature.tab.chats

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/**
 * C2 Home: the search bar with the network chip, the Live area row, the chats in sections, the Archived row, the
 * FAB menu and the snackbars. The network details are a sheet in [sheetSlot]; the archive is a page over the list
 * in [pageSlot].
 *
 * The Model carries capabilities: [Model.actions] (swipe, long-press selection and the rows' custom actions),
 * [Model.fab], [Model.liveArea] and [Model.archived] hold only what the domain supports. The Default shows the
 * private chats, search, the network chip, the Live area row, and pin, mute and archive with the Archived page;
 * Delete chat, groups (M6) and the FAB items (New chat M3, New group M6, Scan QR code M5) come later.
 * [PreviewChatsComponent] draws every state of the design.
 */
interface ChatsComponent : BackHandlerOwner {
    val model: Value<Model>

    val sheetSlot: Value<ChildSlot<*, Sheet>>

    val pageSlot: Value<ChildSlot<*, Page>>

    fun onSearchChanged(query: String)

    /** Opens the chat; in selection mode it selects or unselects the row instead. */
    fun onChatClicked(id: ChatId)

    /** Starts the selection when [Model.actions] is not empty. */
    fun onChatLongClicked(id: ChatId)

    /** A swipe (right = Pin, left = Archive) or a screen-reader custom action on one row. */
    fun onChatAction(id: ChatId, action: ChatAction)

    /** An action of the selection bar, on every selected row. */
    fun onSelectionAction(action: ChatAction)

    fun onSelectionCancelled()

    /** Expands or collapses a collapsible section ("Recent / Out of range"). */
    fun onSectionClicked(kind: SectionKind)

    /** The network chip: opens the network details sheet. */
    fun onNetworkClicked()

    /** The button on the Bluetooth card: turn Bluetooth on, or allow it when it is not allowed. */
    fun onBluetoothActionClicked()

    fun onLiveAreaClicked()

    fun onArchivedClicked()

    fun onFabActionClicked(action: FabAction)

    /** Undo on the snackbar. */
    fun onSnackbarActionClicked()

    fun onSnackbarDismissed()

    /** Scrim tap or swipe down on the sheet. */
    fun onSheetDismissed()

    data class Model(
        val query: String,
        val network: NetworkChip,
        /** The Live area row; null until the Live area reports its count. */
        val liveArea: LiveArea?,
        /**
         * In this order: On this phone (Saved messages, C16), Pinned, Private, Local groups, Recent / Out of range.
         * Empty sections are left out.
         */
        val sections: List<Section>,
        /** The Archived row at the bottom with its count; null when nothing is archived. */
        val archived: Int?,
        /**
         * Unread messages in the archived chats, shown on the Archived row as a neutral badge (Ruslan, 2026-12-16).
         * Only muted chats stay archived when their peer writes, so these are always muted chats' messages.
         */
        val archivedUnread: Int = 0,
        /** Why the list is empty; null when it has rows. */
        val empty: Empty?,
        /** Long-press selection; null when not selecting. */
        val selection: Selection?,
        /** What a row can do: swipe (right = Pin, left = Archive, each only when present), bulk and custom actions. */
        val actions: Set<ChatAction>,
        /** The FAB menu items; no FAB when empty. */
        val fab: List<FabAction>,
        val snackbar: Snackbar?,
    )

    /** The chip in the search bar: radar and the area count, or bluetooth_disabled in the error colour. */
    data class NetworkChip(
        val bluetooth: Bluetooth,
        /** Peers reachable now; null while unknown. */
        val inArea: Int?,
    )

    /**
     * [On]: the mesh can run. [Off]: the Bluetooth adapter is off (the design's error state; the domain cannot tell
     * this yet). [NotAllowed]: the Bluetooth permission is refused. [LocationOff]: Android 10 and 11 with location
     * services off, so scans find nothing.
     */
    enum class Bluetooth { On, Off, NotAllowed, LocationOff }

    /** "Live area · 12 in this area · Public". */
    data class LiveArea(val inArea: Int)

    enum class SectionKind { OnThisPhone, Pinned, Private, LocalGroups, Recent }

    data class Section(
        val kind: SectionKind,
        /** Empty while the section is collapsed; [count] still counts its chats. */
        val rows: List<Row>,
        val count: Int,
        val collapsible: Boolean,
        val expanded: Boolean,
    )

    data class Row(
        val id: ChatId,
        /** The peer's or the group's name ("3F2A" until nicknames arrive with M3). */
        val name: String,
        /** One letter for a person, two for a group ("CB"). */
        val initials: String,
        /** Identity colour 0..7; null when unknown. */
        val colorIndex: Int?,
        /**
         * What kind of chat this row is. [ChatKind.Saved] (C16): the bookmark avatar and its own name; never
         * selected, pinned or archived. [ChatKind.Group]: the group icon. [ChatKind.Private]: a peer by [name].
         */
        val kind: ChatKind,
        val reach: Reach,
        val pinned: Boolean,
        val muted: Boolean,
        /** Unread messages; the badge is neutral when [muted]. */
        val unread: Int,
        /** Null when the chat has no message yet. */
        val preview: Preview?,
        val time: Time,
    )

    /** Read in the row's label; the avatar has the radar badge for [Nearby] and [ViaHops]. */
    sealed interface Reach {
        data object Nearby : Reach
        data class ViaHops(val hops: Int) : Reach
        data object OutOfRange : Reach

        /** Saved messages: smartphone "Only on this phone". */
        data object OnThisPhone : Reach
    }

    sealed interface Preview {
        /**
         * [sender]: the group member who wrote it ("Ana: …"); [status]: own messages only. [voice]: the length of a voice
         * note ("0:12", "Voice message, 0:12"); [text] is empty then. [needsUpdate]: content this build cannot open
         * ("Update BitMessage to open this"); [text] is empty and [voice] null then.
         */
        data class Message(
            val text: String,
            val mine: Boolean,
            val sender: String?,
            val status: Status?,
            val voice: String? = null,
            val needsUpdate: Boolean = false,
        ) : Preview

        /** "Sam reacted 👍 to “Bring the power bank”": stays until the next message (pass 4). */
        data class Reaction(val reactor: String, val emoji: String, val quote: String) : Preview
    }

    /** The own last message. Read and Delivered share the done_all icon; the label tells them apart. */
    enum class Status { Queued, Sending, Sent, Delivered, Read, Failed }

    /** The row time: the clock today, the weekday this week, else the date. */
    sealed interface Time {
        /** "14:32". */
        data class Today(val clock: String) : Time
        data class ThisWeek(val day: DayOfWeek) : Time
        data class Earlier(val date: LocalDate) : Time
    }

    enum class Empty {
        /** "No chats yet": the peers in the area from [NetworkChip.inArea], "Open live area" when [Model.liveArea]. */
        NoChats,

        /** The search found nothing. */
        NoResults,
    }

    data class Selection(val ids: Set<ChatId>)

    enum class ChatAction { Pin, Mute, Archive, Delete }

    enum class FabAction { NewChat, NewGroup, ScanQrCode }

    sealed interface Snackbar {
        /** "2 chats deleted" with Undo. */
        data class Deleted(val count: Int) : Snackbar

        /** "You left the area. 2 groups moved to Recent." Shown once. */
        data class LeftArea(val groupsMoved: Int) : Snackbar
    }

    sealed interface Sheet {
        class Network(val component: NetworkSheetComponent) : Sheet
    }

    sealed interface Page {
        class Archive(val component: ArchiveComponent) : Page
    }

    sealed interface Output {
        data class OpenChat(val id: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): ChatsComponent
    }
}
