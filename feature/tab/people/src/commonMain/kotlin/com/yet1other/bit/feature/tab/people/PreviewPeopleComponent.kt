package com.yet1other.bit.feature.tab.people

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.tab.people.PeopleComponent.Model
import com.yet1other.bit.feature.tab.people.PeopleComponent.Person
import com.yet1other.bit.feature.tab.people.PeopleComponent.Reach
import com.yet1other.bit.feature.tab.people.PeopleComponent.Section
import com.yet1other.bit.feature.tab.people.PeopleComponent.SectionKind
import com.yet1other.bit.feature.tab.people.PeopleComponent.Time
import kotlinx.datetime.DayOfWeek

/** For Compose previews and UI tests: the design's People states. Interactive: search filters by name. */
class PreviewPeopleComponent(state: State = State.People) : PeopleComponent {

    enum class State {
        People,

        /** "sa": Sam K. and Sandro. */
        Search,

        /** Nobody in the area: the note in the first section, everyone else as "Seen". */
        NoPeers,

        /** "No people yet". */
        Empty,
    }

    private val all: List<Section> = sections(state)

    private val mutableModel = MutableValue(
        Model(
            query = "",
            sections = all,
            empty = state == State.Empty,
            canShowMyQrCode = true,
            canScanQrCode = true,
            canRefresh = true,
            refreshing = false,
        ),
    )
    override val model: Value<Model> = mutableModel

    init {
        if (state == State.Search) onSearchChanged("sa")
    }

    override fun onSearchChanged(query: String) {
        val needle = query.trim()
        val sections = if (needle.isEmpty()) {
            all
        } else {
            val found = all.flatMap { it.people }.filter { it.name.contains(needle) }.distinct()
            listOf(Section(SectionKind.Results, found))
        }
        mutableModel.value = mutableModel.value.copy(query = query, sections = sections)
    }

    override fun onPersonClicked(chat: ChatId) = Unit

    override fun onMyQrCodeClicked() = Unit

    override fun onScanQrCodeClicked() = Unit

    override fun onRefresh() = Unit

    internal companion object {
        private val CODES = listOf("91C0", "3F2A", "7C41", "77B1", "C7E1", "0D44", "5D08", "12AB")

        fun PeerName.contains(needle: String): Boolean =
            nickname.orEmpty().contains(needle, ignoreCase = true) || code.contains(needle, ignoreCase = true)

        val ana = person(1, "Ana", 1, Reach.Nearby, verified = true)
        val nino = person(2, "Nino", 3, Reach.Nearby, verified = true)
        val sam = person(3, "Sam K.", 5, Reach.ViaHops(2), verified = true, favorite = true)
        val giorgi = person(4, "Giorgi", 7, Reach.ViaHops(3))
        val mariam = person(5, "Mariam Beridze", 0, Reach.Seen(Time.Today("14:32")), favorite = true)
        val levan = person(6, "Levan", 2, Reach.Seen(Time.Today("13:05")), favorite = true)
        val dato = person(7, "Dato", 6, Reach.Seen(Time.ThisWeek(DayOfWeek.MONDAY)), verified = true)
        val sandro = person(8, "Sandro", 4, Reach.Seen(Time.ThisWeek(DayOfWeek.SATURDAY)))

        /** The people in the area, for New chat and New group. */
        val inArea = listOf(ana, nino, sam, giorgi)

        fun person(
            chat: Long,
            name: String,
            colorIndex: Int,
            reach: Reach,
            verified: Boolean = false,
            favorite: Boolean = false,
        ) = Person(ChatId(chat), PeerName(name, CODES[(chat - 1).toInt()]), name.take(1), colorIndex, reach, verified, favorite)

        fun sections(state: State): List<Section> =
            when (state) {
                State.People, State.Search -> listOf(
                    Section(SectionKind.InArea, inArea),
                    Section(SectionKind.Favorites, listOf(mariam, levan)),
                    Section(SectionKind.Verified, listOf(dato)),
                    Section(SectionKind.RecentlySeen, listOf(sandro)),
                )
                State.NoPeers -> listOf(
                    Section(SectionKind.InArea, emptyList()),
                    Section(
                        SectionKind.Favorites,
                        listOf(sam.copy(reach = Reach.Seen(Time.Today("14:20"))), mariam, levan),
                    ),
                    Section(SectionKind.Verified, listOf(ana.copy(reach = Reach.Seen(Time.Today("14:40"))), dato)),
                )
                State.Empty -> emptyList()
            }
    }
}
