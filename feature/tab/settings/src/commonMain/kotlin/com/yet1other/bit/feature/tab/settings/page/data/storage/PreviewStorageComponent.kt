package com.yet1other.bit.feature.tab.settings.page.data.storage

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.feature.tab.settings.ChatTitle
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Kind
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.LargeChat
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Model
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Notice
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Usage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * For Compose previews and UI tests: the numbers of the board. A tap ticks a kind, and Clear takes the ticked ones
 * away.
 */
class PreviewStorageComponent(
    usage: Usage? = Full,
    dialog: Boolean = false,
    unreadable: Boolean = false,
    private val onBack: () -> Unit = {},
) : StorageComponent {
    private val state = MutableValue(Model(usage, unreadable, clearing = false))
    override val model: Value<Model> = state

    private val events = MutableSharedFlow<Notice>(extraBufferCapacity = 1)
    override val notices: Flow<Notice> = events

    private val dialogs = MutableValue(ChildSlot<Any, Dialog>())
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = dialogs

    init {
        if (dialog) onClearClicked()
    }

    override fun onKindClicked(kind: StoredKind) = change { kinds ->
        kinds.map { if (it.kind == kind) it.copy(ticked = !it.ticked) else it }
    }

    override fun onClearClicked() {
        val usage = state.value.usage ?: return
        val ask = Dialog.Clear(usage.clearable, usage.kinds.filter { it.ticked }.mapTo(HashSet()) { it.kind })
        dialogs.value = ChildSlot(Child.Created(configuration = ask, instance = ask))
    }

    override fun onClearConfirmed() {
        val gone = state.value.usage?.clearable ?: return
        onDialogDismissed()
        change { kinds ->
            kinds
                .map { if (it.ticked) it.copy(bytes = it.bytes - it.clearable, clearable = 0, ticked = false) else it }
                .filter { it.bytes > 0 }
        }
        events.tryEmit(Notice.Cleared(gone))
    }

    override fun onDialogDismissed() {
        dialogs.value = ChildSlot()
    }

    override fun onChatClicked(chat: ChatId) = Unit

    override fun onBackClicked() = onBack()

    private fun change(kinds: (List<Kind>) -> List<Kind>) {
        val usage = state.value.usage ?: return
        state.value = state.value.copy(usage = usageOf(kinds(usage.kinds), usage.free, usage.low, usage.chats))
    }

    companion object {
        private fun usageOf(
            kinds: List<Kind>,
            free: Long?,
            low: Boolean = false,
            chats: List<LargeChat> = emptyList(),
        ) =
            Usage(
                total = OTHER + kinds.sumOf { it.bytes },
                free,
                low,
                kinds,
                OTHER,
                clearable = kinds.filter { it.ticked }.sumOf { it.clearable },
                chats,
            )

        private const val OTHER = 2_100_000L

        private val kinds =
            listOf(
                Kind(StoredKind.Photos, bytes = 20_100_000, clearable = 18_900_000, ticked = true),
                Kind(StoredKind.Voice, bytes = 17_400_000, clearable = 17_400_000, ticked = true),
                Kind(StoredKind.Files, bytes = 3_900_000, clearable = 3_900_000, ticked = true),
                Kind(StoredKind.Saved, bytes = 4_700_000, clearable = 4_700_000, ticked = false),
            )

        val Full =
            usageOf(
                kinds,
                free = 21_000_000_000,
                chats =
                    listOf(
                        LargeChat(
                            ChatId(1),
                            ChatTitle.Group("Camp B"),
                            Avatar.Emoji(index = 5, color = 27),
                            18_600_000,
                            photos = 61,
                            voice = 40,
                            files = 0,
                        ),
                        LargeChat(
                            ChatId(2),
                            ChatTitle.Person(PeerName("Mia", "7C42")),
                            Avatar.Shape(index = 3, color = 9),
                            9_800_000,
                            photos = 38,
                            voice = 12,
                            files = 0,
                        ),
                        LargeChat(
                            ChatId(3),
                            ChatTitle.Person(PeerName(null, "2208")),
                            Avatar.Shape(index = 7, color = 4),
                            7_000_000,
                            photos = 22,
                            voice = 0,
                            files = 3,
                        ),
                        LargeChat(
                            ChatId(4),
                            ChatTitle.Person(PeerName("Sam", "371D")),
                            Avatar.Shape(index = 1, color = 2),
                            4_100_000,
                            photos = 0,
                            voice = 17,
                            files = 0,
                        ),
                    ),
            )

        val WithSaved = Full.let { full ->
            usageOf(full.kinds.map { it.copy(ticked = true) }, full.free, chats = full.chats)
        }

        val Low = usageOf(kinds, free = 180_000_000, low = true, Full.chats)

        /** Everything waits to be sent. */
        val Waiting =
            usageOf(listOf(Kind(StoredKind.Photos, bytes = 1_200_000, clearable = 0, ticked = false)), Full.free)

        val Empty = usageOf(emptyList(), Full.free)
    }
}
