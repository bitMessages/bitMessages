package com.yet1other.bit.feature.tab.settings.page.data

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.settings.model.LiveHistory
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.feature.tab.settings.dialog.choice.ChoiceComponent
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent
import kotlinx.coroutines.flow.Flow

/**
 * C10 Data and storage (Data-new board, ADR-063): the used space, which files come by themselves, how long photos,
 * voice notes, files and the Live area stay on this phone, and how much was passed on for others. Each choice opens a
 * dialog; the used space opens [StorageComponent].
 */
interface DataStorageComponent : BackHandlerOwner {
    val model: Value<Model>

    /** A choice the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    /** A page over this one. */
    val pageSlot: Value<ChildSlot<*, StorageComponent>>

    fun onStorageClicked()

    fun onFileDownloadsClicked()

    fun onKeepingClicked()

    fun onLiveHistoryClicked()

    fun onBackClicked()

    fun onDialogDismissed()

    data class Model(
        /** Null until it is read. */
        val usage: StorageUsage?,
        /** Too little is free for anything new. */
        val low: Boolean,
        val fileDownloads: FileDownloads,
        val keeping: MediaKeeping,
        val liveHistory: LiveHistory,
        /** Packets since the app started. */
        val passedOn: Long,
    )

    sealed interface Dialog {
        class FileDownloadsChoice(val component: ChoiceComponent<FileDownloads>) : Dialog

        class KeepingChoice(val component: ChoiceComponent<MediaKeeping>) : Dialog

        class LiveHistoryChoice(val component: ChoiceComponent<LiveHistory>) : Dialog
    }

    sealed interface Output {
        data object Back : Output

        data class OpenChat(val chat: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): DataStorageComponent
    }
}
