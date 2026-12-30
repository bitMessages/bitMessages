package com.yet1other.bit.feature.tab.main.panel

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.panels.Panels
import com.arkivanov.decompose.router.panels.PanelsNavigation
import com.arkivanov.decompose.router.panels.childPanels
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent
import com.yet1other.bit.feature.profile.main.ProfileComponent
import com.yet1other.bit.feature.tab.main.panel.settings.DefaultSettingsPanelComponentFactory
import com.yet1other.bit.feature.tab.main.panel.settings.SettingsPanelComponent
import com.yet1other.bit.feature.tab.settings.list.PreviewSettingsComponent
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent
import com.yet1other.bit.feature.tab.settings.page.OwnPage
import com.yet1other.bit.feature.tab.settings.page.about.AboutComponent
import com.yet1other.bit.feature.tab.settings.page.about.PreviewAboutComponent
import com.yet1other.bit.feature.tab.settings.page.appearance.AppearanceComponent
import com.yet1other.bit.feature.tab.settings.page.appearance.PreviewAppearanceComponent
import com.yet1other.bit.feature.tab.settings.page.backgrounds.ChatBackgroundsComponent
import com.yet1other.bit.feature.tab.settings.page.backgrounds.PreviewChatBackgroundsComponent
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.PreviewDataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.licenses.PreviewLicensesComponent
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent
import com.yet1other.bit.feature.tab.settings.page.network.PreviewNetworkComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.PreviewNotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PreviewPrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class SettingsPanelComponentTest {

    private val back = BackDispatcher()
    private var settingsOutput: ((SettingsComponent.Output) -> Unit)? = null
    private var aboutOutput: ((AboutComponent.Output) -> Unit)? = null
    private var licensesBack: (() -> Unit)? = null
    private var privacyContext: ComponentContext? = null
    private var privacyOutput: ((PrivacyComponent.Output) -> Unit)? = null
    private var notificationsOutput: ((NotificationsComponent.Output) -> Unit)? = null
    private var networkOutput: ((NetworkComponent.Output) -> Unit)? = null
    private var dataStorageOutput: ((DataStorageComponent.Output) -> Unit)? = null
    private var appearanceOutput: ((AppearanceComponent.Output) -> Unit)? = null
    private var backgroundsOutput: ((ChatBackgroundsComponent.Output) -> Unit)? = null
    private var openedProfile: ChatId? = null
    private var profileOutput: ((ProfileComponent.Output) -> Unit)? = null
    private val panelOutputs = mutableListOf<SettingsPanelComponent.Output>()

    /** Who was told to close which page. */
    private val closed = mutableListOf<String>()
    private val list =
        object : SettingsComponent by PreviewSettingsComponent() {
            override fun close(page: OwnPage) {
                closed += "list $page"
            }
        }
    private val privacy =
        object : PrivacyComponent by PreviewPrivacyComponent() {
            override fun close(page: OwnPage) {
                closed += "privacy $page"
            }
        }
    private val profile =
        object : ProfileComponent by PreviewProfileComponent() {
            override fun closeVerify() {
                closed += "verify"
            }
        }

    private fun panel(state: StateKeeperDispatcher = StateKeeperDispatcher()): SettingsPanelComponent =
        DefaultSettingsPanelComponentFactory(
            settings = { _, onOutput ->
                settingsOutput = onOutput
                list
            },
            privacy = { context, onOutput ->
                privacyContext = context
                privacyOutput = onOutput
                privacy
            },
            notifications = { _, onOutput ->
                notificationsOutput = onOutput
                PreviewNotificationsComponent()
            },
            network = { _, onOutput ->
                networkOutput = onOutput
                PreviewNetworkComponent()
            },
            dataStorage = { _, onOutput ->
                dataStorageOutput = onOutput
                PreviewDataStorageComponent()
            },
            appearance = { _, onOutput ->
                appearanceOutput = onOutput
                PreviewAppearanceComponent()
            },
            about = { _, onOutput ->
                aboutOutput = onOutput
                PreviewAboutComponent()
            },
            licenses = { _, onBack ->
                licensesBack = onBack
                PreviewLicensesComponent()
            },
            backgrounds = { _, onOutput ->
                backgroundsOutput = onOutput
                PreviewChatBackgroundsComponent()
            },
            profile = { _, chat, onOutput ->
                openedProfile = chat
                profileOutput = onOutput
                profile
            },
        )(DefaultComponentContext(LifecycleRegistry().apply { resume() }, stateKeeper = state, backHandler = back)) {
            panelOutputs += it
        }

    @Test
    fun aboutOpensAsTheDetailsAndClosesWithBack() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.About))

        val details = panel.panels.value.details?.instance
        assertIs<SettingsPanelComponent.Details.About>(details)
        assertEquals(SettingsComponent.Page.About, details.page)

        aboutOutput!!(AboutComponent.Output.Back)
        assertNull(panel.panels.value.details)

        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.About))
        assertTrue(back.back())
        assertNull(panel.panels.value.details)
    }

    @Test
    fun licensesOpenFromAboutInTheExtraPanelAndBackReturnsToAbout() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.About))
        aboutOutput!!(AboutComponent.Output.OpenLicenses)

        assertIs<SettingsPanelComponent.Extra.Licenses>(panel.panels.value.extra?.instance)
        assertIs<SettingsPanelComponent.Details.About>(panel.panels.value.details?.instance)

        licensesBack!!()
        assertNull(panel.panels.value.extra)
        assertIs<SettingsPanelComponent.Details.About>(panel.panels.value.details?.instance)

        aboutOutput!!(AboutComponent.Output.OpenLicenses)
        assertTrue(back.back())
        assertNull(panel.panels.value.extra)
        assertTrue(back.back())
        assertNull(panel.panels.value.details)
    }

    @Test
    fun anotherSubpageClosesTheLicenses() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.About))
        aboutOutput!!(AboutComponent.Output.OpenLicenses)

        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Privacy))

        assertNull(panel.panels.value.extra)
        assertIs<SettingsPanelComponent.Details.Privacy>(panel.panels.value.details?.instance)
    }

    @Test
    fun notificationsOpenAsTheDetailsAndTheirBackClosesThem() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Notifications))

        val details = panel.panels.value.details?.instance
        assertIs<SettingsPanelComponent.Details.Notifications>(details)
        assertEquals(SettingsComponent.Page.Notifications, details.page)

        notificationsOutput!!(NotificationsComponent.Output.Back)
        assertNull(panel.panels.value.details)
    }

    @Test
    fun networkOpensAsTheDetailsAndItsBackClosesIt() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Network))

        val details = panel.panels.value.details?.instance
        assertIs<SettingsPanelComponent.Details.Network>(details)
        assertEquals(SettingsComponent.Page.Network, details.page)

        networkOutput!!(NetworkComponent.Output.Back)
        assertNull(panel.panels.value.details)
    }

    @Test
    fun appearanceOpensAsTheDetailsAndItsBackClosesIt() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Appearance))

        val details = panel.panels.value.details?.instance
        assertIs<SettingsPanelComponent.Details.Appearance>(details)
        assertEquals(SettingsComponent.Page.Appearance, details.page)

        appearanceOutput!!(AppearanceComponent.Output.Back)
        assertNull(panel.panels.value.details)
    }

    @Test
    fun backgroundsOpenFromAppearanceAndSettingOneReturnsToAppearance() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Appearance))
        appearanceOutput!!(AppearanceComponent.Output.OpenBackgrounds)

        assertIs<SettingsPanelComponent.Extra.Backgrounds>(panel.panels.value.extra?.instance)
        assertIs<SettingsPanelComponent.Details.Appearance>(panel.panels.value.details?.instance)

        backgroundsOutput!!(ChatBackgroundsComponent.Output.BackgroundSet)
        assertNull(panel.panels.value.extra)
        assertIs<SettingsPanelComponent.Details.Appearance>(panel.panels.value.details?.instance)

        appearanceOutput!!(AppearanceComponent.Output.OpenBackgrounds)
        backgroundsOutput!!(ChatBackgroundsComponent.Output.Back)
        assertNull(panel.panels.value.extra)
        assertIs<SettingsPanelComponent.Details.Appearance>(panel.panels.value.details?.instance)
    }

    @Test
    fun privacyOpensAsTheDetailsAndItsBackClosesIt() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Privacy))

        val details = panel.panels.value.details?.instance
        assertIs<SettingsPanelComponent.Details.Privacy>(details)
        assertEquals(SettingsComponent.Page.Privacy, details.page)

        privacyOutput!!(PrivacyComponent.Output.Back)
        assertNull(panel.panels.value.details)
    }

    @Test
    fun dataStorageOpensAsTheDetailsAndItsBackClosesIt() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.DataStorage))

        val details = panel.panels.value.details?.instance
        assertIs<SettingsPanelComponent.Details.DataStorage>(details)
        assertEquals(SettingsComponent.Page.DataStorage, details.page)

        dataStorageOutput!!(DataStorageComponent.Output.OpenChat(ChatId(7)))
        assertEquals(
            listOf<SettingsPanelComponent.Output>(SettingsPanelComponent.Output.OpenChat(ChatId(7))),
            panelOutputs,
        )

        dataStorageOutput!!(DataStorageComponent.Output.Back)
        assertNull(panel.panels.value.details)
    }

    @Test
    fun aVerifiedPeerOpensItsProfileOverPrivacyAndMessageAndSearchGoToTheParent() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Privacy))
        privacyOutput!!(PrivacyComponent.Output.OpenProfile(ChatId(7)))
        assertIs<SettingsPanelComponent.Extra.Profile>(panel.panels.value.extra?.instance)
        assertEquals(ChatId(7), openedProfile)

        profileOutput!!(ProfileComponent.Output.OpenChat(ChatId(7)))
        profileOutput!!(ProfileComponent.Output.OpenSearch(ChatId(7)))
        assertEquals(
            listOf(
                SettingsPanelComponent.Output.OpenChat(ChatId(7)),
                SettingsPanelComponent.Output.OpenSearch(ChatId(7)),
            ),
            panelOutputs,
        )

        profileOutput!!(ProfileComponent.Output.Back)
        assertNull(panel.panels.value.extra)
        assertIs<SettingsPanelComponent.Details.Privacy>(panel.panels.value.details?.instance)
    }

    /** The page Verify of a profile shows your code too. OneCodeOnTwoPanesTest has the real components. */
    @Test
    fun aPageAboutYouThatOpensInOnePaneClosesInTheOther() {
        val panel = panel()
        panel.setMode(ChildPanelsMode.DUAL)
        settingsOutput!!(SettingsComponent.Output.Opening(OwnPage.QrCode))
        assertEquals(emptyList(), closed)

        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Privacy))
        privacyOutput!!(PrivacyComponent.Output.Opening(OwnPage.EditProfile))
        settingsOutput!!(SettingsComponent.Output.Opening(OwnPage.EditProfile))
        assertEquals(listOf("list EditProfile", "privacy EditProfile"), closed)

        closed.clear()
        privacyOutput!!(PrivacyComponent.Output.OpenProfile(ChatId(7)))
        profileOutput!!(ProfileComponent.Output.OpeningVerify)
        assertEquals(listOf("list QrCode"), closed)
        settingsOutput!!(SettingsComponent.Output.Opening(OwnPage.QrCode))
        assertEquals(listOf("list QrCode", "privacy QrCode", "verify"), closed)
    }

    @Test
    fun backClosesTheProfileBeforeTheListUnderIt() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Privacy))
        var closed = 0
        privacyContext!!.backHandler.register(BackCallback { closed++ }) // The page Verified people of Privacy.
        privacyOutput!!(PrivacyComponent.Output.OpenProfile(ChatId(7)))

        assertTrue(back.back())
        assertNull(panel.panels.value.extra)
        assertEquals(0, closed)

        assertTrue(back.back())
        assertEquals(1, closed)
        assertIs<SettingsPanelComponent.Details.Privacy>(panel.panels.value.details?.instance)
    }

    @Test
    fun savedAndArchivedAreScreensOfChats() {
        panel()

        settingsOutput!!(SettingsComponent.Output.OpenChat(ChatId(7)))
        settingsOutput!!(SettingsComponent.Output.OpenArchived)

        assertEquals(
            listOf(SettingsPanelComponent.Output.OpenChat(ChatId(7)), SettingsPanelComponent.Output.OpenArchived),
            panelOutputs,
        )
    }

    @Test
    fun theOpenPagesComeBackAndAStateOfAnOlderVersionOpensTheList() {
        val state = StateKeeperDispatcher()
        panel(state)
        settingsOutput!!(SettingsComponent.Output.OpenPage(SettingsComponent.Page.Privacy))
        privacyOutput!!(PrivacyComponent.Output.OpenProfile(ChatId(7)))
        assertIs<SettingsPanelComponent.Extra.Profile>(panel(written(state)).panels.value.extra?.instance)

        // The extra page was an enum until 2026-12-26.
        val old = StateKeeperDispatcher()
        DefaultComponentContext(LifecycleRegistry().apply { resume() }, stateKeeper = old)
            .childPanels(
                source = PanelsNavigation<Unit, SettingsComponent.Page, OldExtra>(),
                serializers = Triple(Unit.serializer(), SettingsComponent.Page.serializer(), OldExtra.serializer()),
                initialPanels = {
                    Panels(main = Unit, details = SettingsComponent.Page.About, extra = OldExtra.Licenses)
                },
                mainFactory = { _, _ -> },
                detailsFactory = { _, _ -> },
                extraFactory = { _, _ -> },
            )
        assertNull(panel(written(old)).panels.value.details)
    }

    /** As a new process reads it. */
    private fun written(state: StateKeeperDispatcher): StateKeeperDispatcher =
        StateKeeperDispatcher(
            Json.decodeFromString(
                SerializableContainer.serializer(),
                Json.encodeToString(SerializableContainer.serializer(), state.save()),
            ),
        )

    @Serializable
    private enum class OldExtra {
        Licenses,
    }

    @Test
    fun emergencyWipeGoesToTheParentAndOpensNoSubpage() {
        val panel = panel()
        settingsOutput!!(SettingsComponent.Output.EmergencyWipe)

        assertEquals(listOf<SettingsPanelComponent.Output>(SettingsPanelComponent.Output.EmergencyWipe), panelOutputs)
        assertNull(panel.panels.value.details)
    }
}
