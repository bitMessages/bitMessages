package com.yet1other.bit.feature.tab.main.panel

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent
import com.yet1other.bit.feature.profile.main.ProfileComponent
import com.yet1other.bit.feature.tab.main.panel.people.DefaultPeoplePanelComponentFactory
import com.yet1other.bit.feature.tab.main.panel.people.PeoplePanelComponent
import com.yet1other.bit.feature.tab.main.search.FakeSearchComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.people.PeopleComponent
import com.yet1other.bit.feature.tab.people.PreviewPeopleComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeoplePanelComponentTest {

    private val back = BackDispatcher()
    private var peopleOutput: ((PeopleComponent.Output) -> Unit)? = null
    private var profileOutput: ((ProfileComponent.Output) -> Unit)? = null
    private val outputs = mutableListOf<PeoplePanelComponent.Output>()
    private val searches = FakeSearchComponent.Factory()

    private fun panel(): PeoplePanelComponent =
        DefaultPeoplePanelComponentFactory(
            people = { _, onOutput ->
                peopleOutput = onOutput
                PreviewPeopleComponent()
            },
            profile = { _, _, onOutput ->
                profileOutput = onOutput
                PreviewProfileComponent()
            },
            search = searches,
        )(DefaultComponentContext(LifecycleRegistry().apply { resume() }, backHandler = back)) {
            outputs += it
        }

    @Test
    fun aPersonOpensTheProfileAndItsBackClosesIt() {
        val panel = panel()
        assertNull(panel.panels.value.details)

        peopleOutput!!(PeopleComponent.Output.OpenProfile(ChatId(5)))
        assertEquals(ChatId(5), panel.panels.value.details?.instance?.chat)

        profileOutput!!(ProfileComponent.Output.Back)
        assertNull(panel.panels.value.details)

        peopleOutput!!(PeopleComponent.Output.OpenProfile(ChatId(5)))
        assertTrue(back.back())
        assertNull(panel.panels.value.details)
    }

    @Test
    fun messageAndSearchOnTheProfileLeaveTheTabForThatChat() {
        val panel = panel()
        peopleOutput!!(PeopleComponent.Output.OpenProfile(ChatId(5)))

        profileOutput!!(ProfileComponent.Output.OpenChat(ChatId(5)))
        profileOutput!!(ProfileComponent.Output.OpenSearch(ChatId(5)))

        assertEquals(
            listOf(PeoplePanelComponent.Output.OpenChat(ChatId(5)), PeoplePanelComponent.Output.OpenSearch(ChatId(5))),
            outputs,
        )
    }

    @Test
    fun aVoiceMessageInPlaceOfACallLeavesTheTabForTheRecorder() {
        panel()
        peopleOutput!!(PeopleComponent.Output.RecordVoice(ChatId(5)))

        assertEquals(listOf<PeoplePanelComponent.Output>(PeoplePanelComponent.Output.RecordVoice(ChatId(5))), outputs)
    }

    @Test
    fun theModeChangesKeepTheOpenProfile() {
        val panel = panel()
        peopleOutput!!(PeopleComponent.Output.OpenProfile(ChatId(5)))

        panel.setMode(ChildPanelsMode.DUAL)
        assertEquals(ChildPanelsMode.DUAL, panel.panels.value.mode)
        assertEquals(ChatId(5), panel.panels.value.details?.instance?.chat)
    }

    @Test
    fun aPersonFoundOnOnePaneClosesSearchAndOpensTheirProfile() {
        val panel = panel()
        assertEquals(SearchComponent.Origin.People, panel.search.origin)
        panel.search.onOpen()

        panel.search.onResultClicked(ChatId(6))

        assertEquals(ChatId(6), panel.panels.value.details?.instance?.chat)
        assertFalse(panel.search.model.value.active)
    }
}
