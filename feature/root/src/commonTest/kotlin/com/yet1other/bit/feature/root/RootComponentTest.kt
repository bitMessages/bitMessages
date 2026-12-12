package com.yet1other.bit.feature.root

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.identity.IdentityKeysView
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.settings.AboutInfo
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.settings.ThemeMode
import com.yet1other.bit.feature.onboarding.PreviewOnboardingComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.feature.tab.outbox.PreviewOutboxComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class RootComponentTest {

    private val identityState = MutableStateFlow<IdentityState>(IdentityState.Loading)
    private val themeFlow = MutableStateFlow(ThemeMode.System)

    private val identity = object : IdentityRepository {
        override val state = identityState
        override suspend fun prepare(): IdentityKeysView? = null
        override suspend fun finish(nickname: String) = true
        override suspend fun rename(nickname: String) = true
    }

    private val settings = object : SettingsRepository {
        override val theme: Flow<ThemeMode> = themeFlow
        override suspend fun setTheme(mode: ThemeMode) {
            themeFlow.value = mode
        }
        override val readReceipts = MutableStateFlow(true)
        override suspend fun setReadReceipts(on: Boolean) {
            readReceipts.value = on
        }
        override val typingIndicator = MutableStateFlow(true)
        override suspend fun setTypingIndicator(on: Boolean) {
            typingIndicator.value = on
        }
        override val about = AboutInfo("1.0", 1)
    }

    private var tabsCreated = 0

    private fun root() = DefaultRootComponentFactory(
        factories = RootFactories(
            onboarding = { PreviewOnboardingComponent() },
            tab = { tabsCreated++; FakeTabComponent() },
        ),
        identity = identity,
        settings = settings,
    )(DefaultComponentContext(LifecycleRegistry()))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun onboardingUntilTheIdentityIsReadyThenTheTabs() {
        val root = root()
        assertEquals(RootComponent.Child.Waiting(blocked = false), root.stack.value.active.instance)

        identityState.value = IdentityState.NeedsOnboarding
        assertIs<RootComponent.Child.Onboarding>(root.stack.value.active.instance)

        identityState.value = IdentityState.Ready(MyIdentity("Ruslan", IdentityKeysView("3F2A", 4, "qr")))
        assertIs<RootComponent.Child.Tab>(root.stack.value.active.instance)
        assertEquals(1, root.stack.value.items.size, "no way back into onboarding")
    }

    @Test
    fun aLockedPhoneWaits() {
        val root = root()
        identityState.value = IdentityState.Locked
        assertEquals(RootComponent.Child.Waiting(blocked = true), root.stack.value.active.instance)
    }

    @Test
    fun aReadyIdentityKeepsTheTabs() {
        identityState.value = IdentityState.Ready(MyIdentity("Ruslan", IdentityKeysView("3F2A", 4, "qr")))
        val root = root()
        assertIs<RootComponent.Child.Tab>(root.stack.value.active.instance)

        identityState.value = IdentityState.Ready(MyIdentity("Sam", IdentityKeysView("3F2A", 4, "qr")))
        assertIs<RootComponent.Child.Tab>(root.stack.value.active.instance)
        assertEquals(1, tabsCreated, "a rename does not rebuild the tabs")
    }

    @Test
    fun theThemeFollowsTheSetting() {
        val root = root()
        themeFlow.value = ThemeMode.Dark
        assertEquals(ThemeMode.Dark, root.theme.value)
    }

    private class FakeTabComponent : TabComponent {
        override val childStack = MutableValue(
            ChildStack(configuration = Unit, instance = TabComponent.MainChild.OutboxChild(PreviewOutboxComponent())),
        )
        override val barSearch = MutableValue(TabComponent.BarSearch(null))
        override fun openChats() = Unit
        override fun openPeople() = Unit
        override fun openOutbox() = Unit
        override fun openSettings() = Unit
        override fun openChat(id: ChatId) = Unit
        override fun setPanelsMode(mode: ChildPanelsMode) = Unit
        override val model = MutableValue(TabComponent.Model(outboxFailed = 0))
    }
}
