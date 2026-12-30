package com.yet1other.bit.feature.tab.settings.page.data.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.settings.model.LiveHistory
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StorageUsage

internal interface DataStorageStore : Store<DataStorageStore.Intent, DataStorageStore.State, DataStorageStore.Label> {

    sealed interface Intent {
        /** Reads the used space again. */
        data object ReadUsage : Intent

        data class SelectFileDownloads(val downloads: FileDownloads) : Intent

        data class SelectKeeping(val keeping: MediaKeeping) : Intent

        data class SelectLiveHistory(val history: LiveHistory) : Intent
    }

    data class State(
        val usage: StorageUsage? = null,
        val fileDownloads: FileDownloads = FileDownloads.AfterTap,
        val keeping: MediaKeeping = MediaKeeping.Forever,
        val liveHistory: LiveHistory = LiveHistory.ClearOnLeave,
        val passedOn: Long = 0,
    )

    sealed interface Label {
        /** The phone could not store the change; the state still shows what is stored. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        /** Null: the phone could not say. */
        data class UsageRead(val usage: StorageUsage?) : Msg

        data class FileDownloadsLoaded(val downloads: FileDownloads) : Msg

        data class KeepingLoaded(val keeping: MediaKeeping) : Msg

        data class LiveHistoryLoaded(val history: LiveHistory) : Msg

        data class PassedOnCounted(val packets: Long) : Msg
    }
}
