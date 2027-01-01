package com.yet1other.bit.feature.tab.chats.main

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.PastCall
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Empty
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Model
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Page
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Preview
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Reach
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Row
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Sheet
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Snackbar
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Status
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Time
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.page.archive.PreviewArchiveComponent
import com.yet1other.bit.feature.tab.chats.sheet.network.PreviewNetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.PreviewNewChatComponent
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.DayOfWeek

/**
 * For Compose previews and UI tests: every Home state of the design. Interactive: search filters the rows, long press
 * selects, the chip opens the network sheet, Archived opens the page. The swipe offsets of [State.Swipe] are UI state;
 * the Model only says which swipes exist ([Model.actions]). [network] takes the place of what the state says about the
 * radio.
 */
class PreviewChatsComponent(
    state: State = State.Normal,
    network: ChatsComponent.NetworkChip? = null,
) : ChatsComponent {
    /** For tests: a `BackDispatcher`, which can play a gesture. */
    override val backHandler: BackDispatcher = BackDispatcher()

    enum class State {
        Normal,
        Network,
        Swipe,
        Select,
        Deleted,

        /** No chats yet, 3 peers in the area. */
        Empty,

        /** You left the area: everything out of range, "No peers", the snackbar. */
        NoPeers,

        /** Bluetooth is off: the card, the error chip, a failed message. */
        Error,

        /** Nobody is near and a clock is why: the card above the list. */
        ClockDiffers,

        /** The preview line shows a reaction to an own message. */
        Reaction,

        /** Two chats whose last line is a call. */
        Calls,

        /** A muted group with its neutral badge and the Archived row. */
        MutedArchive,

        /** The Archived page over the list. */
        Archived,

        /** The countdown to the wipe, 4 seconds left. */
        WipeCountdown,
    }

    /** Every row, found or not: a search works on these. */
    private var all: List<Row> = rows(state)

    /** What Undo brings back. */
    private var beforeDelete: List<Row>? = if (state == State.Deleted) rows(State.Normal) else null
    private val initialEmpty: Empty? = if (state == State.Empty) Empty.NoChats else null

    private val mutableModel =
        MutableValue(
            Model(
                query = "",
                network =
                    network
                        ?: when (state) {
                            State.Empty -> ChatsComponent.NetworkChip(Bluetooth.On, inArea = 3)
                            State.NoPeers,
                            State.ClockDiffers -> ChatsComponent.NetworkChip(Bluetooth.On, inArea = 0)
                            State.Error -> ChatsComponent.NetworkChip(Bluetooth.Off, inArea = null)
                            else -> ChatsComponent.NetworkChip(Bluetooth.On, inArea = 12)
                        },
                checkClock = state == State.ClockDiffers,
                liveArea =
                    when (state) {
                        State.Empty -> ChatsComponent.LiveArea(inArea = 3)
                        State.NoPeers,
                        State.ClockDiffers,
                        State.Error -> ChatsComponent.LiveArea(inArea = 0)
                        else -> ChatsComponent.LiveArea(inArea = 12)
                    },
                rows = shown(""),
                archived = if (state == State.MutedArchive || state == State.Archived) 2 else null,
                archivedUnread = if (state == State.MutedArchive) 3 else 0,
                empty = initialEmpty,
                selection = if (state == State.Select) ChatsComponent.Selection(setOf(SAM, CAMP_B)) else null,
                actions = ChatAction.entries.toSet(),
                snackbar =
                    when (state) {
                        State.Deleted -> Snackbar.Deleted(count = 2)
                        State.NoPeers -> Snackbar.LeftArea(groups = 2)
                        else -> null
                    },
            ),
        )
    override val model: Value<Model> = mutableModel
    override val notSaved: Flow<Unit> = emptyFlow()

    private val mutableSheetSlot =
        MutableValue(
            if (state == State.Network) networkSheet() else ChildSlot<Any, Sheet>(),
        )
    override val sheetSlot: Value<ChildSlot<*, Sheet>> = mutableSheetSlot

    private val mutablePageSlot =
        MutableValue(
            if (state == State.Archived) archivePage() else ChildSlot<Any, Page>(),
        )
    override val pageSlot: Value<ChildSlot<*, Page>> = mutablePageSlot

    /** For tests: they play the countdown, as `WipeService` does in the app. */
    val countdown =
        MutableValue<ChatsComponent.WipeCountdown>(
            if (state == State.WipeCountdown) {
                ChatsComponent.WipeCountdown.Running(secondsLeft = 4, seconds = 5, keepsSaved = false)
            } else {
                ChatsComponent.WipeCountdown.Hidden
            },
        )
    override val wipeCountdown: Value<ChatsComponent.WipeCountdown> = countdown

    override fun onTitleLongPressed() {
        countdown.value = ChatsComponent.WipeCountdown.Running(secondsLeft = 5, seconds = 5, keepsSaved = false)
    }

    override fun onWipeCancelled() {
        if (countdown.value !is ChatsComponent.WipeCountdown.Running) return
        countdown.value = ChatsComponent.WipeCountdown.Stopped(leftScreen = false)
    }

    override fun onWindowFocusLost() {
        if (countdown.value !is ChatsComponent.WipeCountdown.Running) return
        countdown.value = ChatsComponent.WipeCountdown.Stopped(leftScreen = true)
    }

    override fun onWipeNoticeDismissed() {
        countdown.value = ChatsComponent.WipeCountdown.Hidden
    }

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

    override fun onNetworkClicked() {
        mutableSheetSlot.value = networkSheet()
    }

    override fun onBluetoothActionClicked() = Unit

    override fun onLiveAreaClicked() = Unit

    override fun onArchivedClicked() {
        mutablePageSlot.value = archivePage()
    }

    override fun onCreateClicked() {
        val sheet = PreviewNewChatComponent { mutableSheetSlot.value = ChildSlot() }
        mutableSheetSlot.value = ChildSlot(Child.Created(configuration = "new chat", instance = Sheet.NewChat(sheet)))
    }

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

    override fun onInvitationNotSaved() = Unit

    override fun onSheetDismissed() {
        mutableSheetSlot.value = ChildSlot()
    }

    private fun act(ids: Set<ChatId>, action: ChatAction) {
        when (action) {
            ChatAction.Delete,
            ChatAction.Archive -> {
                if (action == ChatAction.Delete) beforeDelete = all
                all = all.filterNot { it.id in ids }
                update {
                    copy(
                        archived = if (action == ChatAction.Archive) (archived ?: 0) + ids.size else archived,
                        snackbar = if (action == ChatAction.Delete) Snackbar.Deleted(ids.size) else snackbar,
                    )
                }
            }
            ChatAction.Pin -> all = all.mapRows(ids) { it.copy(pinned = !it.pinned) }
            ChatAction.Mute -> all = all.mapRows(ids) { it.copy(muted = !it.muted) }
            ChatAction.Leave -> Unit
        }
        refresh()
    }

    private fun refresh(query: String = mutableModel.value.query) {
        val rows = shown(query)
        update {
            copy(
                query = query,
                rows = rows,
                empty = if (query.isNotBlank() && rows.isEmpty()) Empty.NoResults else initialEmpty,
            )
        }
    }

    /** The pinned rows stay at the top; [all] is newest first. */
    private fun shown(query: String): List<Row> {
        val needle = query.trim()
        return all.filter { needle.isEmpty() || it.matches(needle) }.sortedByDescending { it.pinned }
    }

    private fun update(transform: Model.() -> Model) {
        mutableModel.value = mutableModel.value.transform()
    }

    private fun networkSheet(): ChildSlot<Any, Sheet> =
        ChildSlot(Child.Created(configuration = "network", instance = Sheet.Network(PreviewNetworkSheetComponent())))

    private fun archivePage(): ChildSlot<Any, Page> =
        ChildSlot(
            Child.Created(
                configuration = "archive",
                instance = Page.Archive(PreviewArchiveComponent(onOutput = ::onArchiveOutput)),
            ),
        )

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
        val CODES = mapOf(MARIAM to "C7E1", SAM to "7C41", LEVAN to "0D44", NINO to "62A4")
        val AVATARS =
            mapOf(
                MARIAM to Avatar.Shape(index = 17, color = 0),
                SAM to Avatar.Emoji(index = 5, color = 13),
                LEVAN to Avatar.Letter(color = 11),
                NINO to Avatar.Shape(index = 43, color = 22),
            )

        fun Row.matches(needle: String): Boolean =
            name.contains(needle, ignoreCase = true) ||
                (preview as? Preview.Message)?.text?.contains(needle, ignoreCase = true) == true

        fun List<Row>.mapRows(ids: Set<ChatId>, transform: (Row) -> Row): List<Row> = map {
            if (it.id in ids) transform(it) else it
        }

        fun message(text: String, mine: Boolean = false, sender: String? = null, status: Status? = null) =
            Preview.Message(text, mine, sender, status)

        fun call(outgoing: Boolean, outcome: CallOutcome, talked: Duration = Duration.ZERO) =
            Preview.Call(PastCall(Instant.parse("2026-12-01T14:32:00Z"), outgoing, outcome, talked))

        fun row(
            id: ChatId,
            name: String,
            initials: String,
            colorIndex: Int,
            reach: Reach,
            time: Time,
            preview: Preview,
            kind: ChatKind = ChatKind.Private(CODES[id].orEmpty()),
            pinned: Boolean = false,
            muted: Boolean = false,
            unread: Int = 0,
        ) =
            Row(
                id,
                name,
                initials,
                colorIndex,
                kind,
                reach,
                pinned,
                muted,
                unread,
                preview,
                time,
                peer = CODES[id]?.let { PeerName(name, it) },
                avatar = AVATARS[id],
            )

        /** Nobody is near in these: everything is out of range. */
        private val OFF = setOf(State.NoPeers, State.ClockDiffers, State.Error)

        /** In the order of the list: Saved messages and the pinned chat, then the others newest first. */
        fun rows(state: State): List<Row> {
            val off = state in OFF
            val near = if (off) Reach.OutOfRange else Reach.Nearby
            val pinned =
                row(
                    MARIAM,
                    "Mariam Beridze",
                    "M",
                    0,
                    near,
                    Time.Today("14:32"),
                    message(
                        "See you at the north gate at 18:00",
                        mine = true,
                        status = if (off) Status.Queued else Status.Read,
                    ),
                    pinned = true,
                )
            val sam =
                if (state == State.Reaction) {
                    row(
                        SAM,
                        "Sam K.",
                        "S",
                        5,
                        Reach.ViaHops(2),
                        Time.Today("14:31"),
                        Preview.Reaction(reactor = "Sam", emoji = "👍", quote = "Bring the power bank"),
                    )
                } else {
                    row(
                        SAM,
                        "Sam K.",
                        "S",
                        5,
                        if (off) Reach.OutOfRange else Reach.ViaHops(2),
                        Time.Today("14:20"),
                        message("Battery at 40%. I stay near the tent."),
                        unread = 2,
                    )
                }
            val levan =
                row(
                    LEVAN,
                    "Levan",
                    "L",
                    2,
                    Reach.OutOfRange,
                    Time.Today("13:05"),
                    message(
                        "Did you get the map photo?",
                        mine = true,
                        status = if (state == State.Error) Status.Failed else Status.Queued,
                    ),
                )
            val nino =
                row(NINO, "Nino", "N", 3, near, Time.ThisWeek(DayOfWeek.MONDAY), message("Thanks, got it"))
                    .copy(draft = "Can you bring the second map to the gate?")
            val campB =
                row(
                    CAMP_B,
                    "Camp B",
                    "CB",
                    6,
                    near,
                    Time.Today("14:28"),
                    message("Water point moved to the east side", sender = "Ana"),
                    kind = ChatKind.Group,
                    unread = 5,
                )
            val hikeCrew =
                row(
                    HIKE_CREW,
                    "Hike crew",
                    "HC",
                    1,
                    near,
                    Time.Today("12:40"),
                    message("We start at 07:00", mine = true, status = Status.Delivered),
                    kind = ChatKind.Group,
                )
            val marketSquare =
                row(
                    MARKET_SQUARE,
                    "Market square",
                    "MS",
                    7,
                    Reach.OutOfRange,
                    Time.ThisWeek(DayOfWeek.SATURDAY),
                    message("Closing in 10 minutes", sender = "Giorgi"),
                    kind = ChatKind.Group,
                )
            val saved =
                Row(
                    SAVED,
                    "",
                    "",
                    null,
                    ChatKind.Saved,
                    Reach.OnThisPhone,
                    true,
                    false,
                    0,
                    message("Gate code for the north camp", mine = true),
                    Time.Today("09:12"),
                )
            val normal = listOf(pinned, saved, sam, campB, levan, hikeCrew, nino, marketSquare)
            return when (state) {
                State.Empty -> listOf(saved)
                State.Archived -> emptyList()
                State.MutedArchive ->
                    listOf(
                        campB,
                        row(
                            HIKE_CREW,
                            "Hike crew",
                            "HC",
                            1,
                            Reach.Nearby,
                            Time.Today("14:26"),
                            message("Bring headlamps, we start before sunrise", sender = "Dato"),
                            kind = ChatKind.Group,
                            muted = true,
                            unread = 3,
                        ),
                        marketSquare,
                    )
                State.Deleted -> normal.filterNot { it.id == SAM || it.id == CAMP_B }
                // Sam's reaction (14:31) is newer than Camp B's message; in the other states Sam wrote at 14:20.
                State.Reaction -> normal
                State.Calls ->
                    listOf(
                        pinned,
                        saved,
                        sam.copy(preview = call(outgoing = false, CallOutcome.NoAnswer), unread = 0),
                        levan.copy(preview = call(outgoing = true, CallOutcome.NoAnswer)),
                        nino.copy(preview = call(outgoing = true, CallOutcome.Ended, 134.seconds), draft = null),
                        campB,
                    )
                else -> listOf(pinned, saved, campB, sam, levan, hikeCrew, nino, marketSquare)
            }
        }
    }
}
