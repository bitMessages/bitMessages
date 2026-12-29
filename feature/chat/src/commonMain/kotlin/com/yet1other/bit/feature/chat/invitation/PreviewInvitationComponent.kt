package com.yet1other.bit.feature.chat.invitation

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.chat.invitation.InvitationComponent.Model
import com.yet1other.bit.feature.chat.invitation.InvitationComponent.Person
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests: Sam invites you to "Camp B". */
class PreviewInvitationComponent(gone: Boolean = false, private val onClosed: () -> Unit = {}) : InvitationComponent {
    override val model: Value<Model> = MutableValue(
        Model(
            name = "Camp B",
            avatar = Avatar.Shape(index = 24, color = 3),
            inviter = person("Sam", 0x7C41, verified = true),
            others = listOf(person("Alex", 0xB71C), person("Nino", 0x3F2A, joined = false)),
            members = 3,
            gone = gone,
        ),
    )
    override val notSaved: Flow<Unit> = emptyFlow()

    override fun onJoinClicked() = Unit
    override fun onDeclineClicked() = onClosed()
    override fun onBlockClicked() = Unit
    override fun onCloseClicked() = onClosed()

    private fun person(nickname: String, code: Long, verified: Boolean = false, joined: Boolean = true): Person {
        val id = PeerId(code shl 48)
        return Person(id, PeerName(nickname, id.code), Avatar.Shape(index = (code % 50).toInt(), color = id.colorIndex), verified, joined)
    }
}
