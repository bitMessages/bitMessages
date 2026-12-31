package com.yet1other.bit.feature.groups.people

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.person.PersonReach
import kotlinx.coroutines.flow.Flow

/**
 * People for a group (ADR-061, NewChat7 board): a step of New group, or "Add people" to a group of yours. Verified
 * people, those in reach first, then the others who are in the area now; whoever is chosen also stands as a chip. A tap
 * on somebody chosen takes them off again.
 */
interface GroupPeopleComponent {
    val model: Value<Model>

    /** Shown once each; dropped when nobody collects them. Only when people are added to a group. */
    val notices: Flow<Notice>

    fun onQueryChanged(query: String)

    fun onPersonClicked(id: PeerId)

    /** Next, or "Send invitations". */
    fun onDoneClicked()

    /**
     * Back to the step before, or Close. While people are being added it waits for that, and then [Output.Invited] or
     * [Output.NotInvited] ends it.
     */
    fun onCloseClicked()

    data class Model(
        /** False: people are added to a group that is there. */
        val isNew: Boolean,
        val query: String,
        val verified: List<Person>,
        /** Not verified, and in the area now. */
        val inArea: List<Person>,
        /** In the order they were chosen, whatever [query]. */
        val chosen: List<Chosen>,
        /** How many can be chosen at most. */
        val max: Int,
        /** Nobody to choose from, whatever [query]. False until they are read. */
        val nobody: Boolean,
        val canFinish: Boolean,
    ) {
        val full: Boolean
            get() = max > 0 && chosen.size >= max
    }

    data class Person(
        val id: PeerId,
        val name: PeerName,
        val avatar: Avatar,
        val verified: Boolean,
        val reach: PersonReach,
        val chosen: Boolean,
        /** "Needs a newer version of the app": shown, and cannot be chosen. */
        val needsUpdate: Boolean,
        /** False for the rest once [Model.full], and with [needsUpdate]. */
        val enabled: Boolean,
    )

    data class Chosen(val id: PeerId, val name: PeerName, val avatar: Avatar)

    enum class Notice {
        /** The phone could not store it; the step stays as it is. */
        NotSaved,

        /** Somebody chosen cannot be in the group any more, or the group is not yours. */
        NotPossible,
    }

    sealed interface Output {
        data object Closed : Output

        /** New group: who is chosen now, after every change. */
        data class ChosenChanged(val people: Set<PeerId>) : Output

        /** New group: on to its name. */
        data object Next : Output

        /** They are invited to the group that was there. */
        data class Invited(val people: List<PeerName>) : Output

        /** Closed meanwhile, so the step itself cannot say [why]. */
        data class NotInvited(val why: Notice) : Output
    }

    fun interface Factory {
        /** [group]: to add people to it; null for a new one, which starts with [chosen]. */
        operator fun invoke(
            componentContext: ComponentContext,
            group: ChatId?,
            chosen: Set<PeerId>,
            onOutput: (Output) -> Unit,
        ): GroupPeopleComponent
    }
}
