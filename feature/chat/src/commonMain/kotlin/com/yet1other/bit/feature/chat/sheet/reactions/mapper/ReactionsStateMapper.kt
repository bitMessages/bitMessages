package com.yet1other.bit.feature.chat.sheet.reactions.mapper

import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.domain.peer.avatarInitial
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.mapper.identityColorOf
import com.yet1other.bit.feature.chat.sheet.reactions.ReactionsComponent
import com.yet1other.bit.feature.chat.sheet.reactions.store.ReactionsStore

/** You first, then the peer; a person with no reaction has no row. The peer is named by its code (M2 has no nicknames). */
internal fun ReactionsStore.State.toModel(): ReactionsComponent.Model {
    val reactions = message?.reactions
    val mine = reactions?.mine.orEmpty()
    val peer = reactions?.peer.orEmpty()
    return ReactionsComponent.Model(
        count = mine.size + peer.size,
        body = ChatComponent.Body.Text(message?.text.orEmpty()),
        rows = listOfNotNull(
            ReactionsComponent.Row(
                mine = true,
                name = null,
                initial = avatarInitial(myNickname.orEmpty()),
                colorIndex = myColorIndex,
                emoji = mine,
            ).takeIf { mine.isNotEmpty() },
            ReactionsComponent.Row(
                mine = false,
                name = PeerName(nickname = null, code = peerCode),
                initial = avatarInitial(peerCode),
                colorIndex = identityColorOf(peerCode),
                emoji = peer,
            ).takeIf { peer.isNotEmpty() },
        ),
    )
}
