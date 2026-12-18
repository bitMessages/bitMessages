package com.yet1other.bit.feature.chat.sheet.reactions.mapper

import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.PeerName
import com.yet1other.bit.feature.chat.mapper.identityColorOf
import com.yet1other.bit.feature.chat.mapper.initialOf
import com.yet1other.bit.feature.chat.sheet.reactions.ReactionsComponent
import com.yet1other.bit.feature.chat.sheet.reactions.store.ReactionsStore

/** You first, then the peer; a person with no reaction has no row. The peer: its nickname, else its code. */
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
                initial = initialOf(myNickname.orEmpty()),
                colorIndex = myColorIndex,
                emoji = mine,
            ).takeIf { mine.isNotEmpty() },
            ReactionsComponent.Row(
                mine = false,
                name = PeerName(nickname = peerNickname, code = peerCode),
                initial = initialOf(peerNickname ?: peerCode),
                colorIndex = identityColorOf(peerCode),
                emoji = peer,
            ).takeIf { peer.isNotEmpty() },
        ),
    )
}
