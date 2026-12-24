package com.yet1other.bit.feature.tab.settings.page.chats

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.settings.LiveHistory
import com.yet1other.bit.feature.tab.settings.dialog.choice.PreviewChoiceComponent
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent.AutoDownload
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent.GroupHistory
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent.OutboxPeriod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * For Compose previews and UI tests: [model] starts on the design's defaults; [LiveOnly] is what the Default shows.
 * [dialog] opens one of the four choice dialogs.
 */
class PreviewChatsAndMediaComponent(
    model: ChatsAndMediaComponent.Model = Design,
    dialog: DialogKind? = null,
) : ChatsAndMediaComponent {

    enum class DialogKind { GroupHistory, LiveHistory, OutboxPeriod, AutoDownload }

    private val state = MutableValue(model)
    override val model: Value<ChatsAndMediaComponent.Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    private val dialogs = MutableValue(dialog?.let(::slot) ?: ChildSlot<Any, Dialog>())
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = dialogs

    override fun onGroupHistoryClicked() = open(DialogKind.GroupHistory)
    override fun onLiveHistoryClicked() = open(DialogKind.LiveHistory)
    override fun onOutboxPeriodClicked() = open(DialogKind.OutboxPeriod)
    override fun onAutoDownloadClicked() = open(DialogKind.AutoDownload)
    override fun onBackClicked() = Unit

    override fun onDialogDismissed() {
        dialogs.value = ChildSlot()
    }

    private fun open(kind: DialogKind) {
        dialogs.value = slot(kind)
    }

    private fun slot(kind: DialogKind): ChildSlot<Any, Dialog> {
        val model = state.value
        val dialog = when (kind) {
            DialogKind.GroupHistory ->
                Dialog.GroupHistoryChoice(
                    PreviewChoiceComponent(GroupHistory.entries, model.groupHistory ?: GroupHistory.SevenDays),
                )
            DialogKind.LiveHistory ->
                Dialog.LiveHistoryChoice(PreviewChoiceComponent(LiveHistory.entries, model.liveHistory))
            DialogKind.OutboxPeriod ->
                Dialog.OutboxPeriodChoice(
                    PreviewChoiceComponent(OutboxPeriod.entries, model.outboxPeriod ?: OutboxPeriod.Hours72),
                )
            DialogKind.AutoDownload ->
                Dialog.AutoDownloadChoice(
                    PreviewChoiceComponent(AutoDownload.entries, model.autoDownload ?: AutoDownload.PhotosAndFiles),
                )
        }
        return ChildSlot(Child.Created(configuration = kind, instance = dialog))
    }

    companion object {
        val Design = ChatsAndMediaComponent.Model(
            groupHistory = GroupHistory.SevenDays,
            liveHistory = LiveHistory.ClearOnLeave,
            outboxPeriod = OutboxPeriod.Hours72,
            autoDownload = AutoDownload.PhotosAndFiles,
        )

        val LiveOnly = ChatsAndMediaComponent.Model(
            groupHistory = null,
            liveHistory = LiveHistory.ClearOnLeave,
            outboxPeriod = null,
            autoDownload = null,
        )
    }
}
