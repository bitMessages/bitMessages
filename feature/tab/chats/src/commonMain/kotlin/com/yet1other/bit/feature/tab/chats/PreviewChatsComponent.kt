package com.yet1other.bit.feature.tab.chats

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Empty
import com.yet1other.bit.feature.tab.chats.ChatsComponent.FabAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Model
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Page
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Preview
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Reach
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Row
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Section
import com.yet1other.bit.feature.tab.chats.ChatsComponent.SectionKind
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Sheet
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Snackbar
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Status
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Time
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.page.archive.PreviewArchiveComponent
import com.yet1other.bit.feature.tab.chats.sheet.network.PreviewNetworkSheetComponent
import kotlinx.datetime.DayOfWeek

/**
 * For Compose previews and UI tests: every Home state of the design. Interactive: search filters the rows, the
 * Recent section opens and closes, long press selects, the chip opens the network sheet, Archived opens the page.
 * The swipe offsets of [State.Swipe] are UI state; the Model only says which swipes exist ([Model.actions]).
 */
class PreviewChatsComponent(state: State = State.Normal) : ChatsComponent {
    /** For tests: a `BackDispatcher`, which can play a gesture. */
    override val backHandler: BackDispatcher = BackDispatcher()

    enum class State {
        Normal, Network, Swipe, Select, Deleted,

        /** No chats yet, 3 peers in the area. */
        Empty,

        /** You left the area: everything out of range, "No peers", the snackbar. */
        NoPeers,

        /** Bluetooth is off: the card, the error chip, a failed message. */
        Error,

        /** The preview line shows a reaction to an own message. */
        Reaction,

        /** A muted group with its neutral badge and the Archived row. */
        MutedArchive,

        /** The Archived page over the list. */
        Archived,
    }

    /** Every row of every section, collapsed or not; search and the section toggle work on these. */
    private var all: List<Section> = sections(state)
    private var collapsed: Set<SectionKind> = all.filterNot { it.expanded }.map { it.kind }.toSet()

    /** What Undo brings back. */
    private var beforeDelete: List<Section>? = if (state == State.Deleted) sections(State.Normal) else null
    private val initialEmpty: Empty? = if (state == State.Empty) Empty.NoChats else null

    private val mutableModel = MutableValue(
        Model(
            query = "",
            network = when (state) {
                State.Empty -> ChatsComponent.NetworkChip(Bluetooth.On, inArea = 3)
                State.NoPeers -> ChatsComponent.NetworkChip(Bluetooth.On, inArea = 0)
                State.Error -> ChatsComponent.NetworkChip(Bluetooth.Off, inArea = null)
                else -> ChatsComponent.NetworkChip(Bluetooth.On, inArea = 12)
            },
            liveArea = when (state) {
                State.Normal, State.Network, State.Swipe, State.Select, State.Deleted, State.Reaction ->
                    ChatsComponent.LiveArea(inArea = 12)
                State.Empty -> ChatsComponent.LiveArea(inArea = 3)
                State.NoPeers, State.Error, State.MutedArchive, State.Archived -> null
            },
            sections = shown(""),
            archived = if (state == State.MutedArchive || state == State.Archived) 2 else null,
            archivedUnread = if (state == State.MutedArchive) 3 else 0,
            empty = initialEmpty,
            selection = if (state == State.Select) ChatsComponent.Selection(setOf(SAM, CAMP_B)) else null,
            actions = ChatAction.entries.toSet(),
            fab = FabAction.entries,
            snackbar = when (state) {
                State.Deleted -> Snackbar.Deleted(count = 2)
                State.NoPeers -> Snackbar.LeftArea(groupsMoved = 2)
                else -> null
            },
        ),
    )
    override val model: Value<Model> = mutableModel

    private val mutableSheetSlot = MutableValue(
        if (state == State.Network) networkSheet() else ChildSlot<Any, Sheet>(),
    )
    override val sheetSlot: Value<ChildSlot<*, Sheet>> = mutableSheetSlot

    private val mutablePageSlot = MutableValue(
        if (state == State.Archived) archivePage() else ChildSlot<Any, Page>(),
    )
    override val pageSlot: Value<ChildSlot<*, Page>> = mutablePageSlot

    override fun onSearchChanged(query: String) = refresh(query)

    override fun onChatClicked(id: ChatId) {
        val selection = mutableModel.value.selection ?: return
        val ids = if (id in selection.ids) selection.ids - id else selection.ids + id
        update { copy(selection = if (ids.isEmpty()) null else ChatsComponent.Selection(ids)) }
    }

    override fun onChatLongClicked(id: ChatId) {
        if (mutableModel.value.selection == null) update { copy(selection = ChatsComponent.Selection(setOf(id))) }
    }

    override fun onChatAction(id: ChatId, action: ChatAction) = act(setOf(id), action)

    override fun onSelectionAction(action: ChatAction) {
        val ids = mutableModel.value.selection?.ids ?: return
        update { copy(selection = null) }
        act(ids, action)
    }

    override fun onSelectionCancelled() = update { copy(selection = null) }

    override fun onSectionClicked(kind: SectionKind) {
        collapsed = if (kind in collapsed) collapsed - kind else collapsed + kind
        refresh()
    }

    override fun onNetworkClicked() {
        mutableSheetSlot.value = networkSheet()
    }

    override fun onBluetoothActionClicked() = Unit

    override fun onLiveAreaClicked() = Unit

    override fun onArchivedClicked() {
        mutablePageSlot.value = archivePage()
    }

    override fun onFabActionClicked(action: FabAction) = Unit

    override fun onSnackbarActionClicked() {
        beforeDelete?.let { all = it }
        beforeDelete = null
        update { copy(snackbar = null) }
        refresh()
    }

    override fun onSnackbarDismissed() {
        beforeDelete = null
        update { copy(snackbar = null) }
    }

    override fun onSheetDismissed() {
        mutableSheetSlot.value = ChildSlot()
    }

    private fun act(ids: Set<ChatId>, action: ChatAction) {
        when (action) {
            ChatAction.Delete, ChatAction.Archive -> {
                if (action == ChatAction.Delete) beforeDelete = all
                all = all.map { section -> section.copy(rows = section.rows.filterNot { it.id in ids }) }
                update {
                    copy(
                        archived = if (action == ChatAction.Archive) (archived ?: 0) + ids.size else archived,
                        snackbar = if (action == ChatAction.Delete) Snackbar.Deleted(ids.size) else snackbar,
                    )
                }
            }
            ChatAction.Pin -> all = all.mapRows(ids) { it.copy(pinned = !it.pinned) }
            ChatAction.Mute -> all = all.mapRows(ids) { it.copy(muted = !it.muted) }
        }
        refresh()
    }

    private fun refresh(query: String = mutableModel.value.query) {
        val sections = shown(query)
        update {
            copy(
                query = query,
                sections = sections,
                empty = if (query.isNotBlank() && sections.isEmpty()) Empty.NoResults else initialEmpty,
            )
        }
    }

    /** Empty sections are left out; a search opens every section and counts only what it found. */
    private fun shown(query: String): List<Section> {
        val needle = query.trim()
        return all.mapNotNull { section ->
            val rows = if (needle.isEmpty()) section.rows else section.rows.filter { it.matches(needle) }
            when {
                rows.isEmpty() -> null
                needle.isEmpty() && section.kind in collapsed ->
                    section.copy(rows = emptyList(), count = rows.size, expanded = false)
                else -> section.copy(rows = rows, count = rows.size, expanded = true)
            }
        }
    }

    private fun update(transform: Model.() -> Model) {
        mutableModel.value = mutableModel.value.transform()
    }

    private fun networkSheet(): ChildSlot<Any, Sheet> =
        ChildSlot(Child.Created(configuration = "network", instance = Sheet.Network(PreviewNetworkSheetComponent())))

    private fun archivePage(): ChildSlot<Any, Page> =
        ChildSlot(Child.Created(configuration = "archive", instance = Page.Archive(PreviewArchiveComponent(onOutput = ::onArchiveOutput))))

    private fun onArchiveOutput(output: ArchiveComponent.Output) {
        if (output == ArchiveComponent.Output.Back) mutablePageSlot.value = ChildSlot()
    }

    private companion object {
        val MARIAM = ChatId(1)
        val SAM = ChatId(2)
        val LEVAN = ChatId(3)
        val NINO = ChatId(4)
        val CAMP_B = ChatId(5)
        val HIKE_CREW = ChatId(6)
        val MARKET_SQUARE = ChatId(7)
        val SAVED = ChatId(8)

        fun Row.matches(needle: String): Boolean =
            name.contains(needle, ignoreCase = true) ||
                (preview as? Preview.Message)?.text?.contains(needle, ignoreCase = true) == true

        fun List<Section>.mapRows(ids: Set<ChatId>, transform: (Row) -> Row): List<Section> =
            map { section -> section.copy(rows = section.rows.map { if (it.id in ids) transform(it) else it }) }

        fun message(text: String, mine: Boolean = false, sender: String? = null, status: Status? = null) =
            Preview.Message(text, mine, sender, status)

        fun row(
            id: ChatId,
            name: String,
            initials: String,
            colorIndex: Int,
            reach: Reach,
            time: Time,
            preview: Preview,
            kind: ChatKind = ChatKind.Private(peerCode = name),
            pinned: Boolean = false,
            muted: Boolean = false,
            unread: Int = 0,
        ) = Row(id, name, initials, colorIndex, kind, reach, pinned, muted, unread, preview, time)

        /** All rows, even when collapsed: [shown] empties a collapsed section. */
        fun section(kind: SectionKind, rows: List<Row>, collapsible: Boolean = false, expanded: Boolean = true) =
            Section(kind, rows, rows.size, collapsible, expanded)

        fun sections(state: State): List<Section> {
            val off = state == State.NoPeers || state == State.Error
            val near = if (off) Reach.OutOfRange else Reach.Nearby
            val pinned = row(
                MARIAM, "Mariam Beridze", "M", 0, near, Time.Today("14:32"),
                message(
                    "See you at the north gate at 18:00",
                    mine = true,
                    status = if (off) Status.Queued else Status.Read,
                ),
                pinned = true,
            )
            val sam = if (state == State.Reaction) {
                row(SAM, "Sam K.", "S", 5, Reach.ViaHops(2), Time.Today("14:31"),
                    Preview.Reaction(reactor = "Sam", emoji = "👍", quote = "Bring the power bank"))
            } else {
                row(SAM, "Sam K.", "S", 5, if (off) Reach.OutOfRange else Reach.ViaHops(2), Time.Today("14:20"),
                    message("Battery at 40%. I stay near the tent."), unread = 2)
            }
            val direct = listOf(
                sam,
                row(LEVAN, "Levan", "L", 2, Reach.OutOfRange, Time.Today("13:05"),
                    message("Did you get the map photo?", mine = true,
                        status = if (state == State.Error) Status.Failed else Status.Queued)),
                row(NINO, "Nino", "N", 3, near, Time.ThisWeek(DayOfWeek.MONDAY), message("Thanks, got it")),
            )
            val campB = row(CAMP_B, "Camp B", "CB", 6, near, Time.Today("14:28"),
                message("Water point moved to the east side", sender = "Ana"), kind = ChatKind.Group, unread = 5)
            val groups = listOf(
                campB,
                row(HIKE_CREW, "Hike crew", "HC", 1, near, Time.Today("12:40"),
                    message("We start at 07:00", mine = true, status = Status.Delivered), kind = ChatKind.Group),
            )
            val saved = section(
                SectionKind.OnThisPhone,
                listOf(
                    Row(SAVED, "", "", null, ChatKind.Saved, Reach.OnThisPhone, false, false, 0,
                        message("Gate code for the north camp", mine = true), Time.Today("09:12")),
                ),
            )
            val recent = listOf(
                row(MARKET_SQUARE, "Market square", "MS", 7, Reach.OutOfRange, Time.ThisWeek(DayOfWeek.SATURDAY),
                    message("Closing in 10 minutes", sender = "Giorgi"), kind = ChatKind.Group),
            )
            return when (state) {
                State.Empty -> listOf(saved)
                State.Archived -> emptyList()
                State.NoPeers, State.Error -> listOf(
                    saved,
                    section(SectionKind.Pinned, listOf(pinned)),
                    section(SectionKind.Private, direct),
                    section(SectionKind.Recent, groups + recent, collapsible = true, expanded = true),
                )
                State.MutedArchive -> listOf(
                    section(SectionKind.LocalGroups, listOf(
                        campB,
                        row(HIKE_CREW, "Hike crew", "HC", 1, Reach.Nearby, Time.Today("14:26"),
                            message("Bring headlamps, we start before sunrise", sender = "Dato"),
                            kind = ChatKind.Group, muted = true, unread = 3),
                    )),
                    section(SectionKind.Recent, recent, collapsible = true, expanded = false),
                )
                State.Deleted -> listOf(
                    saved,
                    section(SectionKind.Pinned, listOf(pinned)),
                    section(SectionKind.Private, direct.filterNot { it.id == SAM }),
                    section(SectionKind.LocalGroups, groups.filterNot { it.id == CAMP_B }),
                    section(SectionKind.Recent, recent, collapsible = true, expanded = false),
                )
                else -> listOf(
                    saved,
                    section(SectionKind.Pinned, listOf(pinned)),
                    section(SectionKind.Private, direct),
                    section(SectionKind.LocalGroups, groups),
                    section(SectionKind.Recent, recent, collapsible = true, expanded = false),
                )
            }
        }
    }
}
