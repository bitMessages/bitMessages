package com.yet1other.bit.feature.tab.settings.page.data

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.settings.model.LiveHistory
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.domain.storage.model.StoredAmount
import com.yet1other.bit.feature.tab.settings.dialog.choice.PreviewChoiceComponent
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent.Model
import com.yet1other.bit.feature.tab.settings.page.data.storage.PreviewStorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests: the numbers of the board. [dialog] opens one of the choices. */
class PreviewDataStorageComponent(model: Model = Full, dialog: DialogKind? = null) : DataStorageComponent {

    enum class DialogKind {
        FileDownloads,
        Keeping,
        LiveHistory,
    }

    override val backHandler: BackHandler = BackDispatcher()

    private val state = MutableValue(model)
    override val model: Value<Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    private val dialogs = MutableValue(dialog?.let(::slot) ?: ChildSlot<Any, Dialog>())
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = dialogs

    private val pages = MutableValue(ChildSlot<Any, StorageComponent>())
    override val pageSlot: Value<ChildSlot<*, StorageComponent>> = pages

    override fun onStorageClicked() {
        val page = PreviewStorageComponent(onBack = { pages.value = ChildSlot() })
        pages.value = ChildSlot(Child.Created(configuration = "storage", instance = page))
    }

    override fun onFileDownloadsClicked() = open(DialogKind.FileDownloads)

    override fun onKeepingClicked() = open(DialogKind.Keeping)

    override fun onLiveHistoryClicked() = open(DialogKind.LiveHistory)

    override fun onBackClicked() = Unit

    override fun onDialogDismissed() {
        dialogs.value = ChildSlot()
    }

    private fun open(kind: DialogKind) {
        dialogs.value = slot(kind)
    }

    private fun slot(kind: DialogKind): ChildSlot<Any, Dialog> {
        val model = state.value
        val dialog =
            when (kind) {
                DialogKind.FileDownloads ->
                    Dialog.FileDownloadsChoice(PreviewChoiceComponent(FileDownloads.entries, model.fileDownloads))
                DialogKind.Keeping -> Dialog.KeepingChoice(PreviewChoiceComponent(MediaKeeping.entries, model.keeping))
                DialogKind.LiveHistory ->
                    Dialog.LiveHistoryChoice(PreviewChoiceComponent(LiveHistory.entries, model.liveHistory))
            }
        return ChildSlot(Child.Created(configuration = kind, instance = dialog))
    }

    companion object {
        val Full =
            Model(
                usage =
                    StorageUsage(
                        kinds =
                            PreviewStorageComponent.Full.kinds.associate {
                                it.kind to StoredAmount(it.bytes, it.clearable)
                            },
                        other = PreviewStorageComponent.Full.other,
                        free = PreviewStorageComponent.Full.free,
                        largest = emptyList(),
                    ),
                low = false,
                fileDownloads = FileDownloads.AfterTap,
                keeping = MediaKeeping.Forever,
                liveHistory = LiveHistory.ClearOnLeave,
                passedOn = 312,
            )

        val Low = Full.copy(usage = Full.usage?.copy(free = PreviewStorageComponent.Low.free), low = true)
    }
}
