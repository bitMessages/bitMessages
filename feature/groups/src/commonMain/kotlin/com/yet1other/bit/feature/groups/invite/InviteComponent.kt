package com.yet1other.bit.feature.groups.invite

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import kotlinx.coroutines.flow.Flow

/**
 * People for a group (ADR-061, C8): "New group" with its name, or "Add members" to a group of yours ([Model.name] null). A full page: Close,
 * the title, Create or Add, a search field and the people with a check box each, those in reach first. A new group may start with nobody.
 */
interface InviteComponent {
    val model: Value<Model>

    /** Shown once each; dropped when nobody collects them. */
    val notices: Flow<Notice>

    /** What does not fit the name any more is not taken. */
    fun onNameChanged(text: String)

    fun onQueryChanged(query: String)

    fun onPersonClicked(id: PeerId)

    /** Create or Add. */
    fun onDoneClicked()

    fun onCloseClicked()

    data class Model(
        /** Null: people for a group that is there. */
        val name: Name?,
        val query: String,
        /** Those that [query] finds. */
        val people: List<Person>,
        /** There is nobody to choose from, whatever the query. */
        val nobody: Boolean,
        val selected: Int,
        /** How many can be selected at most. */
        val max: Int,
        val canFinish: Boolean,
    )

    /** [left]: characters that still fit, from 80 % of the limit on. */
    data class Name(val text: String, val left: Int?)

    data class Person(
        val id: PeerId,
        val name: PeerName,
        val avatar: Avatar,
        val verified: Boolean,
        val reachable: Boolean,
        val selected: Boolean,
        /** Why they cannot be chosen; null when they can. */
        val obstacle: GroupCandidate.Obstacle?,
        /** False with an [obstacle], and for the rest once [Model.max] are selected. */
        val enabled: Boolean,
    )

    enum class Notice {
        /** The phone could not store it; the page stays as it is. */
        NotSaved,

        /** Somebody chosen cannot be in the group any more, or the group is not yours. */
        NotPossible,
    }

    sealed interface Output {
        data object Closed : Output

        /** The new group, or the one that was added to. */
        data class Done(val chat: ChatId) : Output
    }

    fun interface Factory {
        /** [group]: to add members to it; null for a new group. */
        operator fun invoke(componentContext: ComponentContext, group: ChatId?, onOutput: (Output) -> Unit): InviteComponent
    }
}
