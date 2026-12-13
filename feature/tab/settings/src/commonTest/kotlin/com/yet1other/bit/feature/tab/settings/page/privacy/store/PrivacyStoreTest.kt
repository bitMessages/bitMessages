package com.yet1other.bit.feature.tab.settings.page.privacy.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.settings.AboutInfo
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.settings.ThemeMode
import com.yet1other.bit.feature.tab.settings.page.privacy.mapper.toModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PrivacyStoreTest {

    private val settings = object : SettingsRepository {
        override val theme = MutableStateFlow(ThemeMode.System)
        override suspend fun setTheme(mode: ThemeMode) = Unit
        override val readReceipts = MutableStateFlow(true)
        override suspend fun setReadReceipts(on: Boolean) {
            readReceipts.value = on
        }
        override val typingIndicator = MutableStateFlow(true)
        override suspend fun setTypingIndicator(on: Boolean) {
            typingIndicator.value = on
        }
        override val about = AboutInfo(version = "1.0", protocolVersion = 1)
    }

    private fun store() = PrivacyStoreFactory(DefaultStoreFactory(), settings).create()

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun bothSwitchesStartOnAndToggleTheStoredSetting() {
        val store = store()
        assertTrue(store.state.readReceipts)
        assertTrue(store.state.typingIndicator)

        store.accept(PrivacyStore.Intent.ToggleReadReceipts)
        store.accept(PrivacyStore.Intent.ToggleTypingIndicator)

        assertEquals(false, settings.readReceipts.value)
        assertEquals(false, settings.typingIndicator.value)
        assertEquals(PrivacyStore.State(readReceipts = false, typingIndicator = false), store.state)

        store.accept(PrivacyStore.Intent.ToggleReadReceipts)
        assertEquals(true, settings.readReceipts.value)
    }

    @Test
    fun thePageShowsNoBlockedRowAndNoVerifiedPeersYet() {
        val model = store().state.toModel()

        assertNull(model.blocked)
        assertTrue(model.verified.isEmpty())
    }
}
