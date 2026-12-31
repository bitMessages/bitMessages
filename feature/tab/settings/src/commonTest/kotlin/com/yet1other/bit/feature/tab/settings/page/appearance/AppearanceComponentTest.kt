package com.yet1other.bit.feature.tab.settings.page.appearance

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ChatBackground
import com.yet1other.bit.domain.settings.model.ColorPalette
import com.yet1other.bit.domain.settings.model.MessageTextSize
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.feature.tab.settings.page.appearance.store.AppearanceStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class AppearanceComponentTest {

    private val settings = FakeAppearanceSettings()
    private val outputs = mutableListOf<AppearanceComponent.Output>()

    private fun page(): AppearanceComponent {
        val lifecycle = LifecycleRegistry().apply { resume() }
        val stores = AppearanceStoreFactory(DefaultStoreFactory(), settings, settings)
        return DefaultAppearanceComponentFactory(stores)(DefaultComponentContext(lifecycle)) { outputs += it }
    }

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
    fun thePageShowsTheStoredChoices() {
        settings.theme.value = ThemeMode.Dark
        settings.appearance.value =
            Appearance(
                palette = ColorPalette.Teal,
                pureBlack = true,
                messageTextSize = MessageTextSize.Larger,
                chatBackground = ChatBackground.Flow,
            )

        val model = page().model.value

        assertEquals(ThemeMode.Dark, model.theme)
        assertEquals(ColorPalette.Teal, model.palette)
        assertEquals(true, model.pureBlack)
        assertEquals(false, model.wallpaperColors)
        assertEquals(MessageTextSize.Larger, model.messageTextSize)
        assertEquals(ChatBackground.Flow, model.chatBackground)
    }

    @Test
    fun everyChoiceIsWrittenAtOnce() {
        val page = page()

        page.onThemeSelected(ThemeMode.Light)
        page.onPureBlackToggled(true)
        page.onPaletteSelected(ColorPalette.Amber)
        page.onTextSizeSelected(MessageTextSize.Largest)
        page.onBackgroundSelected(ChatBackground.Signals)

        assertEquals(
            listOf<Any>(
                ThemeMode.Light,
                "black true",
                ColorPalette.Amber,
                MessageTextSize.Largest,
                ChatBackground.Signals,
            ),
            settings.writes,
        )
        with(page.model.value) {
            assertEquals(ThemeMode.Light, theme)
            assertEquals(true, pureBlack)
            assertEquals(ColorPalette.Amber, palette)
            assertEquals(MessageTextSize.Largest, messageTextSize)
            assertEquals(ChatBackground.Signals, chatBackground)
        }
    }

    @Test
    fun aPaletteIsIgnoredWhileWallpaperColoursAreOn() {
        val page = page()

        page.onWallpaperColorsToggled(true)
        page.onPaletteSelected(ColorPalette.Red)

        assertEquals(listOf<Any>("wallpaper true"), settings.writes)
        assertEquals(ColorPalette.BitMessages, page.model.value.palette)

        page.onWallpaperColorsToggled(false)
        page.onPaletteSelected(ColorPalette.Red)
        assertEquals(ColorPalette.Red, page.model.value.palette)
    }

    @Test
    fun moreBackgroundsAndBackLeaveThePage() {
        val page = page()

        page.onMoreBackgroundsClicked()
        page.onBackClicked()

        assertEquals(listOf(AppearanceComponent.Output.OpenBackgrounds, AppearanceComponent.Output.Back), outputs)
    }

    @Test
    fun aChoiceThePhoneCannotStoreSaysNotSavedAndThePageShowsTheStoredOne() {
        settings.full = true
        val page = page()
        val before = page.model.value
        var told = 0
        page.notSaved.onEach { told++ }.launchIn(TestScope(UnconfinedTestDispatcher()))

        page.onThemeSelected(ThemeMode.Dark)
        page.onPureBlackToggled(true)
        page.onWallpaperColorsToggled(true)
        page.onPaletteSelected(ColorPalette.Amber)
        page.onTextSizeSelected(MessageTextSize.Largest)
        page.onBackgroundSelected(ChatBackground.Signals)

        assertEquals(6, told)
        assertEquals(before, page.model.value)
    }
}
