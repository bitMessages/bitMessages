package com.yet1other.bit.feature.tab.settings.page.chats.mapper

import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent
import com.yet1other.bit.feature.tab.settings.page.chats.store.ChatsAndMediaStore

/** Only the Live area history: group history (M6), the Outbox period (M4) and auto-download (M7) have no row yet. */
internal fun ChatsAndMediaStore.State.toModel() = ChatsAndMediaComponent.Model(
    groupHistory = null,
    liveHistory = liveHistory,
    outboxPeriod = null,
    autoDownload = null,
)
