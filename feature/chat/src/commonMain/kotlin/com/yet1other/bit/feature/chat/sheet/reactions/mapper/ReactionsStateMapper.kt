package com.yet1other.bit.feature.chat.sheet.reactions.mapper

import com.yet1other.bit.domain.peer.avatarInitial
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.mapper.quotedBody
import com.yet1other.bit.feature.chat.mapper.identityColorOf
import com.yet1other.bit.feature.chat.sheet.reactions.ReactionsComponent
import com.yet1other.bit.feature.chat.sheet.reactions.store.ReactionsStore

/** You first, then the peer; a person with no reaction has no row. */
internal fun ReactionsStore.State.toModel(): ReactionsComponent.Model {
    val reactions = message?.reactions
    val mine = reactions?.mine.orEmpty()
    val theirs = reactions?.peer.orEmpty()
    val name = peer?.name ?: PeerName(nickname = null, code = peerCode)
    return ReactionsComponent.Model(
        count = mine.size + theirs.size,
        body = message?.quotedBody() ?: ChatComponent.Body.Text(""),
        rows =
            listOfNotNull(
                ReactionsComponent.Row(
                        mine = true,
                        name = null,
                        initial = avatarInitial(me?.nickname.orEmpty()),
                        colorIndex = me?.keys?.colorIndex,
                        avatar = me?.avatar,
                        emoji = mine,
                    )
                    .takeIf { mine.isNotEmpty() },
                ReactionsComponent.Row(
                        mine = false,
                        name = name,
                        initial = name.initial,
                        colorIndex = identityColorOf(name.code),
                        avatar = peer?.avatar,
                        emoji = theirs,
                    )
                    .takeIf { theirs.isNotEmpty() },
            ),
    )
}
