package com.yet1other.bit.feature.tab.settings.page.backgrounds

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ChatBackground
import com.yet1other.bit.feature.tab.settings.page.appearance.FakeAppearanceSettings
import com.yet1other.bit.feature.tab.settings.page.backgrounds.store.ChatBackgroundsStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ChatBackgroundsComponentTest {

    private val settings = FakeAppearanceSettings()
    private val outputs = mutableListOf<ChatBackgroundsComponent.Output>()

    private fun gallery(): ChatBackgroundsComponent {
        val lifecycle = LifecycleRegistry().apply { resume() }
        val stores = ChatBackgroundsStoreFactory(DefaultStoreFactory(), settings)
        return DefaultChatBackgroundsComponentFactory(stores)(DefaultComponentContext(lifecycle)) { outputs += it }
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
    fun theGalleryListsEveryBackgroundWithNoneLastAndMarksTheOneInUse() {
        settings.appearance.value = Appearance(chatBackground = ChatBackground.Mesh)
        val model = gallery().model.value

        assertEquals(ChatBackground.Mesh, model.current)
        assertEquals(ChatBackground.entries.size, model.backgrounds.size)
        assertEquals(ChatBackground.None, model.backgrounds.last())
        assertEquals(ChatBackground.Gradient, model.backgrounds.first())
    }

    @Test
    fun aTileOpensItsPreviewAndCancelWritesNothing() {
        val gallery = gallery()

        gallery.onBackgroundClicked(ChatBackground.Aurora)
        val preview = assertNotNull(gallery.previewSlot.value.child?.instance)
        assertEquals(ChatBackground.Aurora, preview.background)

        preview.onCancelClicked()

        assertNull(gallery.previewSlot.value.child)
        assertEquals(emptyList(), settings.writes)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun setStoresTheBackgroundAndGoesBackToAppearance() {
        val gallery = gallery()

        gallery.onBackgroundClicked(ChatBackground.Doodles)
        gallery.previewSlot.value.child!!.instance.onSetClicked()

        assertEquals(listOf<Any>(ChatBackground.Doodles), settings.writes)
        assertEquals(ChatBackground.Doodles, gallery.model.value.current)
        assertNull(gallery.previewSlot.value.child)
        assertEquals(listOf<ChatBackgroundsComponent.Output>(ChatBackgroundsComponent.Output.BackgroundSet), outputs)
    }

    @Test
    fun dismissingThePreviewKeepsTheGallery() {
        val gallery = gallery()

        gallery.onBackgroundClicked(ChatBackground.Terrain)
        gallery.onPreviewDismissed()
        gallery.onBackClicked()

        assertNull(gallery.previewSlot.value.child)
        assertEquals(listOf<ChatBackgroundsComponent.Output>(ChatBackgroundsComponent.Output.Back), outputs)
    }

    @Test
    fun aBackgroundThePhoneCannotStoreKeepsTheGalleryAndSaysNotSaved() {
        settings.full = true
        val gallery = gallery()
        var told = 0
        gallery.notSaved.onEach { told++ }.launchIn(TestScope(UnconfinedTestDispatcher()))

        gallery.onBackgroundClicked(ChatBackground.Doodles)
        gallery.previewSlot.value.child!!.instance.onSetClicked()

        assertEquals(1, told)
        assertEquals(Appearance().chatBackground, gallery.model.value.current)
        assertNull(gallery.previewSlot.value.child)
        assertEquals(emptyList(), outputs, "the gallery stays")
    }
}
