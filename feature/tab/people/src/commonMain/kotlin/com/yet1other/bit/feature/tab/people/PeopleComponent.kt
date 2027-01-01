package com.yet1other.bit.feature.tab.people

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.call.start.StartCallComponent
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/**
 * C6 People: the search bar, the My QR code / Scan QR code button group and the people in sections (In this area now,
 * Favorites, Verified, Recently seen; each peer in one section only, moved after a 10 s delay). A row opens the peer's
 * profile ([Output.OpenProfile]); "Message" there opens the chat.
 *
 * The Default has In this area now and Recently seen. Its search, the QR buttons, Favorites, Verified and hops come
 * later. [PreviewPeopleComponent] draws the design.
 */
interface PeopleComponent {
    val model: Value<Model>

    /** From a tap on a phone until it rings, with what is in the way. */
    val callSlot: Value<ChildSlot<*, StartCallComponent>>

    fun onSearchChanged(query: String)

    fun onPersonClicked(chat: ChatId)

    /** The phone of a row: only while [Person.call] is not [CallReach.Off]. */
    fun onCallClicked(chat: ChatId)

    fun onMyQrCodeClicked()

    fun onScanQrCodeClicked()

    /** Pull to refresh: scan the area again. Only when [Model.canRefresh]. */
    fun onRefresh()

    data class Model(
        val query: String,
        /** In this order: In this area now, Favorites, Verified, Recently seen; or the search results alone. */
        val sections: List<Section>,
        /** "No people yet": nobody at all, not only nobody in the area. False until the people are loaded. */
        val empty: Boolean,
        val canShowMyQrCode: Boolean,
        val canScanQrCode: Boolean,
        val canRefresh: Boolean,
        val refreshing: Boolean,
    )

    enum class SectionKind {
        /** "In this area now · 4"; shown even when empty, with the note "No one in this area now". */
        InArea,
        Favorites,
        Verified,
        RecentlySeen,

        /** "Results for “sa”". */
        Results,
    }

    data class Section(
        val kind: SectionKind,
        val people: List<Person>,
    )

    data class Person(
        /** The private chat with this peer: a chat exists for every proven peer. */
        val chat: ChatId,
        val name: PeerName,
        val initial: String,
        val avatar: Avatar,
        val reach: Reach,
        val verified: Boolean,
        val favorite: Boolean,
        /** Whether they can be called now. [CallReach.Off]: no phone in the row. */
        val call: CallReach = CallReach.Off,
    )

    /** "Nearby", "Via 2 hops", "Seen 14:32"; the avatar has the radar badge unless [Seen] or [Blocked]. */
    sealed interface Reach {
        data object Nearby : Reach

        data class ViaHops(val hops: Int) : Reach

        /** Not reachable now. [at] is null when the time is not known ("Not nearby"). */
        data class Seen(val at: Time?) : Reach

        /** "Blocked": never said to be nearby. */
        data object Blocked : Reach
    }

    /** The clock today, the weekday this week, else the date. */
    sealed interface Time {
        data class Today(val clock: String) : Time

        data class ThisWeek(val day: DayOfWeek) : Time

        data class Earlier(val date: LocalDate) : Time
    }

    sealed interface Output {
        data class OpenProfile(val chat: ChatId) : Output

        /** A voice message in place of a call: the chat with the recorder on. */
        data class RecordVoice(val chat: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): PeopleComponent
    }
}
