package com.yet1other.bit.feature.tab.people.page.newchat

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.tab.people.PreviewPeopleComponent
import com.yet1other.bit.feature.tab.people.PreviewPeopleComponent.Companion.contains

/** For Compose previews and UI tests. [noPeers]: nobody in the area. Search filters by name. */
class PreviewNewChatComponent(noPeers: Boolean = false) : NewChatComponent {
    private val all = if (noPeers) emptyList() else PreviewPeopleComponent.inArea

    private val mutableModel = MutableValue(
        NewChatComponent.Model(query = "", people = all, canCreateGroup = true, canScanQrCode = true),
    )
    override val model: Value<NewChatComponent.Model> = mutableModel

    override fun onSearchChanged(query: String) {
        val needle = query.trim()
        mutableModel.value = mutableModel.value.copy(
            query = query,
            people = all.filter { needle.isEmpty() || it.name.contains(needle) },
        )
    }

    override fun onPersonClicked(chat: ChatId) = Unit
    override fun onNewGroupClicked() = Unit
    override fun onScanQrCodeClicked() = Unit
    override fun onCloseClicked() = Unit
}
