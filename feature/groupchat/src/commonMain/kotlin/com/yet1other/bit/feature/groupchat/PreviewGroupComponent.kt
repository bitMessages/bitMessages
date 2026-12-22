package com.yet1other.bit.feature.groupchat

import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.feature.groupchat.GroupComponent.Banner
import com.yet1other.bit.feature.groupchat.GroupComponent.Composer
import com.yet1other.bit.feature.groupchat.GroupComponent.Delivery
import com.yet1other.bit.feature.groupchat.GroupComponent.Dialog
import com.yet1other.bit.feature.groupchat.GroupComponent.GroupEvent
import com.yet1other.bit.feature.groupchat.GroupComponent.Menu
import com.yet1other.bit.feature.groupchat.GroupComponent.Message
import com.yet1other.bit.feature.groupchat.GroupComponent.Output
import com.yet1other.bit.feature.groupchat.GroupComponent.Page
import com.yet1other.bit.feature.groupchat.GroupComponent.Picture
import com.yet1other.bit.feature.groupchat.GroupComponent.Quote
import com.yet1other.bit.feature.groupchat.GroupComponent.Reach
import com.yet1other.bit.feature.groupchat.GroupComponent.Sender
import com.yet1other.bit.feature.groupchat.GroupComponent.Tile
import com.yet1other.bit.feature.groupchat.dialog.leave.LeaveGroupComponent
import com.yet1other.bit.feature.groupchat.dialog.leave.PreviewLeaveGroupComponent
import com.yet1other.bit.feature.groupchat.menu.group.GroupMenuComponent
import com.yet1other.bit.feature.groupchat.menu.group.PreviewGroupMenuComponent
import com.yet1other.bit.feature.groupchat.menu.message.MessageMenuComponent
import com.yet1other.bit.feature.groupchat.menu.message.PreviewMessageMenuComponent
import com.yet1other.bit.feature.groupchat.page.members.MembersComponent
import com.yet1other.bit.feature.groupchat.page.members.PreviewMembersComponent

/**
 * For Compose previews and UI tests: Camp B from the design. [state] picks a frame of Group.dc.html (the C4 and
 * Groupmgmt boards); every intent updates the model or opens the child it opens in the app.
 */
class PreviewGroupComponent(
    state: State = State.Normal,
    private val onOutput: (Output) -> Unit = {},
) : GroupComponent {
    /** For tests: a `BackDispatcher`, which can play a gesture. */
    override val backHandler: BackDispatcher = BackDispatcher()

    /** The design's states (Group.dc.html `state`). */
    enum class State {
        Normal, Album, MessageMenu, Menu, MutedMenu, Members, Rename, MemberSheet, RemoveMember, MostAway,
        OutOfRange, Empty, History, Leave,
    }

    private var nextKey = 100
    private val current = MutableValue(modelOf(state))
    override val model: Value<GroupComponent.Model> = current

    private val menus = MutableValue<ChildSlot<Any, Menu>>(ChildSlot())
    override val menuSlot: Value<ChildSlot<*, Menu>> = menus

    private val dialogs = MutableValue<ChildSlot<Any, Dialog>>(ChildSlot())
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = dialogs

    private val pages = MutableValue<ChildSlot<Any, Page>>(ChildSlot())
    override val pageSlot: Value<ChildSlot<*, Page>> = pages

    init {
        when (state) {
            State.MessageMenu -> onMessageLongPressed(MessageKey("g1"))
            State.Menu, State.MutedMenu -> onMenuClicked()
            State.Members -> openMembers(PreviewMembersComponent.State.Members)
            State.Rename -> openMembers(PreviewMembersComponent.State.Rename)
            State.MemberSheet -> openMembers(PreviewMembersComponent.State.MemberSheet)
            State.RemoveMember -> openMembers(PreviewMembersComponent.State.RemoveMember)
            State.Leave -> openLeave()
            else -> Unit
        }
    }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onHeaderClicked() = openMembers(PreviewMembersComponent.State.Members)

    override fun onMenuClicked() {
        val model = current.value
        val items = listOfNotNull(
            GroupMenuComponent.Item.Members,
            if (model.muted) GroupMenuComponent.Item.Unmute else GroupMenuComponent.Item.Mute,
            GroupMenuComponent.Item.Archive.takeUnless { model.archived },
            GroupMenuComponent.Item.Leave,
        )
        menus.value = previewSlot(Menu.Options(PreviewGroupMenuComponent(items = items, onOutput = ::onGroupMenuOutput)))
    }

    override fun onMessageLongPressed(key: MessageKey) {
        val message = current.value.messages.firstOrNull { it.key == key } ?: return
        val menu = when (message) {
            is Message.Text -> MessageMenuComponent.Model(
                message = key,
                from = message.sender?.nickname,
                text = message.text,
                photos = 0,
                time = message.time,
                actions = MessageMenuComponent.Action.entries,
            )
            is Message.Album -> MessageMenuComponent.Model(
                message = key,
                from = message.sender?.nickname,
                text = null,
                photos = message.tiles.size,
                time = message.time,
                actions = MessageMenuComponent.Action.entries,
            )
            is Message.Event -> return
        }
        menus.value = previewSlot(Menu.MessageActions(PreviewMessageMenuComponent(menu, onOutput = ::onMessageMenuOutput)))
    }

    override fun onSwipedToReply(key: MessageKey) {
        val message = current.value.messages.firstOrNull { it.key == key } as? Message.Text ?: return
        updateComposer { it.copy(replyTo = Quote(key, message.sender?.nickname, message.text)) }
    }

    override fun onReplyCancelled() = updateComposer { it.copy(replyTo = null) }

    override fun onTextChanged(text: String) = updateComposer { composerWith(it, text) }

    override fun onSendClicked() {
        val model = current.value
        val composer = model.composer
        if (!composer.canSend) return
        val others = model.memberCount - 1
        val status = if (model.reach == Reach.OutOfRange) Delivery.Status.Queued else Delivery.Status.Sending
        val sent = Message.Text(
            key = MessageKey("g${nextKey++}"),
            sender = null,
            text = composer.text.trim(),
            time = "14:50",
            quote = composer.replyTo,
            delivery = Delivery(status, delivered = 0, members = others),
            joinPrevious = false,
            joinNext = false,
        )
        current.value = model.copy(
            messages = joinRuns(model.messages + sent),
            composer = composerWith(composer, "").copy(replyTo = null),
        )
    }

    override fun onAttachClicked() = Unit

    override fun onSendAgainClicked(key: MessageKey) = updateMessages { message ->
        val delivery = (message as? Message.Text)?.delivery
        if (message is Message.Text && message.key == key && delivery != null && delivery.status == Delivery.Status.Failed) {
            message.copy(delivery = delivery.copy(status = Delivery.Status.Queued))
        } else {
            message
        }
    }

    override fun onPhotoClicked(key: MessageKey, index: Int) = onOutput(Output.OpenMedia(GROUP, key, index))

    override fun onPhotoDownloadClicked(key: MessageKey, index: Int) = updateTile(key, index) { tile, perTile ->
        val bytes = (tile.state as? Tile.State.Preview)?.bytes ?: perTile
        Tile.State.Loading(doneBytes = bytes * 3 / 10, totalBytes = bytes)
    }

    override fun onPhotoRetryClicked(key: MessageKey, index: Int) = updateTile(key, index) { _, perTile ->
        Tile.State.Loading(doneBytes = 0, totalBytes = perTile)
    }

    override fun onPhotoCancelClicked(key: MessageKey, index: Int) = updateTile(key, index) { tile, perTile ->
        Tile.State.Preview((tile.state as? Tile.State.Loading)?.totalBytes ?: perTile)
    }

    override fun onMuteClicked() {
        current.value = current.value.copy(muted = !current.value.muted)
    }

    override fun onArchiveClicked() {
        current.value = current.value.copy(archived = true)
    }

    private fun onGroupMenuOutput(output: GroupMenuComponent.Output) {
        menus.value = ChildSlot()
        if (output !is GroupMenuComponent.Output.Picked) return
        when (output.item) {
            GroupMenuComponent.Item.Members -> openMembers(PreviewMembersComponent.State.Members)
            GroupMenuComponent.Item.Mute, GroupMenuComponent.Item.Unmute -> onMuteClicked()
            GroupMenuComponent.Item.Archive -> onArchiveClicked()
            GroupMenuComponent.Item.Leave -> openLeave()
        }
    }

    private fun onMessageMenuOutput(output: MessageMenuComponent.Output) {
        menus.value = ChildSlot()
        if (output !is MessageMenuComponent.Output.Picked) return
        when (output.action) {
            MessageMenuComponent.Action.Reply -> onSwipedToReply(output.message)
            // Copy: the UI already put the text on the clipboard. Forward, Info and Delete on this phone are not
            // designed for groups yet (the prototype shows "Not in prototype").
            MessageMenuComponent.Action.Copy,
            MessageMenuComponent.Action.Forward,
            MessageMenuComponent.Action.Info,
            MessageMenuComponent.Action.DeleteOnThisPhone,
            -> Unit
        }
    }

    private fun openLeave() {
        dialogs.value = previewSlot(
            Dialog.Leave(PreviewLeaveGroupComponent(groupName = current.value.name, onOutput = ::onLeaveOutput)),
        )
    }

    private fun onLeaveOutput(output: LeaveGroupComponent.Output) {
        dialogs.value = ChildSlot()
        if (output == LeaveGroupComponent.Output.Confirmed) onOutput(Output.Left)
    }

    private fun openMembers(state: PreviewMembersComponent.State) {
        pages.value = previewSlot(
            Page.Members(
                PreviewMembersComponent(
                    state = state,
                    name = current.value.name,
                    onRenamed = ::onRenamed,
                    onOutput = ::onMembersOutput,
                ),
            ),
        )
    }

    private fun onMembersOutput(output: MembersComponent.Output) {
        when (output) {
            MembersComponent.Output.Back -> pages.value = ChildSlot()
            is MembersComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.chat))
            is MembersComponent.Output.OpenProfile -> onOutput(Output.OpenProfile(output.chat))
            MembersComponent.Output.InvitePeers -> onOutput(Output.InvitePeers(GROUP))
        }
    }

    private fun onRenamed(name: String) {
        val model = current.value
        val line = Message.Event(MessageKey("g${nextKey++}"), GroupEvent.Renamed(by = null, name = name))
        current.value = model.copy(name = name, messages = joinRuns(model.messages + line))
    }

    private fun updateComposer(change: (Composer) -> Composer) {
        current.value = current.value.copy(composer = change(current.value.composer))
    }

    private fun updateMessages(change: (Message) -> Message) {
        current.value = current.value.copy(messages = current.value.messages.map(change))
    }

    private fun updateTile(key: MessageKey, index: Int, change: (Tile, Long) -> Tile.State) = updateMessages { message ->
        if (message !is Message.Album || message.key != key) return@updateMessages message
        val perTile = message.totalBytes / message.tiles.size.coerceAtLeast(1)
        message.copy(tiles = message.tiles.map { if (it.index == index) it.copy(state = change(it, perTile)) else it })
    }

    private fun composerWith(composer: Composer, text: String): Composer {
        val counter = ByteLimit.charsLeft(text, GroupLimits.MESSAGE_MAX_BYTES)
        return composer.copy(
            text = text,
            counter = counter,
            canSend = text.isNotBlank() && (counter == null || counter >= 0),
        )
    }

    private companion object {
        val GROUP = ChatId(7)

        fun modelOf(state: State): GroupComponent.Model {
            val outOfRange = state == State.OutOfRange
            val messages = when (state) {
                State.MostAway -> base() + listOf(
                    event("g5", GroupEvent.WentOutOfRange("Giorgi", others = 4)),
                    mine("g6", "Fire moved to 19:30", "14:42", Delivery(Delivery.Status.Queued, delivered = 1, members = 7)),
                )
                State.OutOfRange -> base() + listOf(
                    event("g5", GroupEvent.YouLeftArea("14:40")),
                    mine("g6", "I am back at 18:00", "14:45", waiting()),
                    mine("g7", "Keep a seat at the fire", "14:46", waiting()),
                )
                State.Empty -> emptyList()
                State.Album -> listOf(
                    text("g1", PreviewGroupSamples.ana, "14:20", "Water point moved to the east side"),
                    album("g2", sender(PreviewGroupSamples.ana), listOf(3, 5, 2), 2_400_000, "14:22", delivery = null),
                    album("g3", sender = null, listOf(6, 0, 4, 7, 1, 2, 3), 5_600_000, "14:25", delivered()),
                )
                State.History -> listOf(
                    event("g1", GroupEvent.MemberAdded(by = "Ana", member = "Dato")),
                    text("g2", PreviewGroupSamples.ana, "14:20", "Water point moved to the east side"),
                    text("g3", PreviewGroupSamples.ana, "14:20", "It is behind the blue tent"),
                    text("g4", PreviewGroupSamples.ana, "14:21", "Open until 22:00"),
                    event("g5", GroupEvent.MemberLeft("Giorgi")),
                    event("g6", GroupEvent.MemberRemoved(by = null, member = "Levan")),
                    event("g7", GroupEvent.Renamed(by = null, name = "Camp B east")),
                    mine("g8", "Fire at 19:00 as usual", "14:30", delivered()),
                )
                else -> base()
            }
            return GroupComponent.Model(
                name = if (state == State.History) "Camp B east" else PreviewGroupSamples.NAME,
                initials = PreviewGroupSamples.INITIALS,
                colorIndex = PreviewGroupSamples.COLOR,
                memberCount = PreviewGroupSamples.members.size,
                reach = when (state) {
                    State.MostAway -> Reach.InArea(1)
                    State.OutOfRange -> Reach.OutOfRange
                    State.Empty -> Reach.InArea(3)
                    else -> Reach.InArea(4)
                },
                muted = state == State.MutedMenu,
                archived = false,
                createdByYou = true,
                banner = when (state) {
                    State.MostAway -> Banner.MostAway(away = 6, others = 7)
                    State.OutOfRange -> Banner.OutOfRange(historyDays = 7)
                    else -> null
                },
                messages = joinRuns(messages),
                composer = Composer(
                    text = "",
                    replyTo = null,
                    counter = null,
                    canSend = false,
                    canAttach = !outOfRange,
                    canRecordVoice = false,
                ),
            )
        }

        private fun base() = listOf(
            text("g1", PreviewGroupSamples.ana, "14:20", "Water point moved to the east side"),
            text("g2", PreviewGroupSamples.giorgi, "14:22", "Thanks. Is it open at night?"),
            mine("g3", "Until 22:00, I asked", "14:24", delivered()),
            text("g4", PreviewGroupSamples.ana, "14:28", "We meet at the fire at 19:00"),
        )

        private fun delivered() = Delivery(Delivery.Status.Delivered, delivered = 7, members = 7)

        private fun waiting() = Delivery(Delivery.Status.Queued, delivered = 0, members = 7)

        private fun sender(member: MembersComponent.Member) =
            Sender(member.key, member.name, member.initial, member.colorIndex)

        private fun text(key: String, from: MembersComponent.Member, time: String, text: String) = Message.Text(
            key = MessageKey(key),
            sender = sender(from),
            text = text,
            time = time,
            quote = null,
            delivery = null,
            joinPrevious = false,
            joinNext = false,
        )

        private fun mine(key: String, text: String, time: String, delivery: Delivery) = Message.Text(
            key = MessageKey(key),
            sender = null,
            text = text,
            time = time,
            quote = null,
            delivery = delivery,
            joinPrevious = false,
            joinNext = false,
        )

        private fun album(
            key: String,
            sender: Sender?,
            colors: List<Int>,
            bytes: Long,
            time: String,
            delivery: Delivery?,
        ) = Message.Album(
            key = MessageKey(key),
            sender = sender,
            tiles = colors.mapIndexed { index, color ->
                Tile(index, Tile.State.Done, Picture(file = null, blurhash = null, aspectRatio = 1f, placeholderColor = color))
            },
            totalBytes = bytes,
            time = time,
            delivery = delivery,
        )

        private fun event(key: String, event: GroupEvent) = Message.Event(MessageKey(key), event)

        /**
         * Runs from one sender (pass 4): consecutive text bubbles from the same sender join, unless the earlier one
         * shows a note (Queued, Failed) or the later one quotes a message.
         */
        fun joinRuns(messages: List<Message>): List<Message> = messages.mapIndexed { index, message ->
            if (message !is Message.Text) return@mapIndexed message
            val previous = messages.getOrNull(index - 1) as? Message.Text
            val next = messages.getOrNull(index + 1) as? Message.Text
            message.copy(
                joinPrevious = previous != null && joins(previous, message),
                joinNext = next != null && joins(message, next),
            )
        }

        private fun joins(first: Message.Text, second: Message.Text): Boolean =
            first.sender?.member == second.sender?.member && !first.hasNote() && second.quote == null

        private fun Message.Text.hasNote(): Boolean =
            delivery?.status == Delivery.Status.Queued || delivery?.status == Delivery.Status.Failed
    }
}
