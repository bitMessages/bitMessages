package com.yet1other.bit.feature.tab.settings.page.data.mapper

import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.storage.mapper.low
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStore

internal fun DataStorageStore.State.toModel() =
    DataStorageComponent.Model(
        usage = usage,
        low = usage?.low == true,
        fileDownloads = fileDownloads,
        keeping = keeping,
        liveHistory = liveHistory,
        passedOn = passedOn,
    )
