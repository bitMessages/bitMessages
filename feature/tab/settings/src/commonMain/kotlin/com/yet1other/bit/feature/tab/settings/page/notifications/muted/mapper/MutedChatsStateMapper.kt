package com.yet1other.bit.feature.tab.settings.page.notifications.muted.mapper

import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.settings.ChatTitle
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStore

internal fun MutedChatsStore.State.toModel() =
    MutedChatsComponent.Model(
        chats =
            muted?.map { chat ->
                MutedChatsComponent.Item(chat.id, chat.title, chat.group?.avatar ?: chat.peer?.avatar)
            },
    )

internal val ChatSummary.title: ChatTitle
    get() =
        group?.let { ChatTitle.Group(it.name) }
            ?: ChatTitle.Person(peer?.name ?: PeerName(nickname = null, code = peerCode))
