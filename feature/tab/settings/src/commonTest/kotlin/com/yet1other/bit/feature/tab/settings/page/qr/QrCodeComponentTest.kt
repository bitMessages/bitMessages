package com.yet1other.bit.feature.tab.settings.page.qr

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.device.AppPresence
import com.yet1other.bit.feature.tab.settings.FakeIdentity
import com.yet1other.bit.feature.tab.settings.FakeVerified
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Half
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Output
import com.yet1other.bit.feature.tab.settings.page.qr.mine.DefaultMyQrCodeComponentFactory
import com.yet1other.bit.feature.tab.settings.page.qr.mine.store.MyQrCodeStoreFactory
import com.yet1other.bit.feature.verify.scan.PreviewScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class QrCodeComponentTest {

    private val verification = FakeVerified()
    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()

    /** The lifecycle of each Scan half, and what it says to the page. */
    private val scans = mutableListOf<Lifecycle>()
    private var scanSays: (ScanCodeComponent.Output) -> Unit = {}

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun page(start: Half): QrCodeComponent =
        DefaultQrCodeComponentFactory(
            DefaultMyQrCodeComponentFactory(
                MyQrCodeStoreFactory(
                    DefaultStoreFactory(),
                    verification,
                    object : AppPresence {
                        override val onScreen = MutableStateFlow(true)
                    },
                    FakeIdentity("Alex"),
                ),
                { _, _, _ -> error("Nobody scans") },
                { _, _, _, _ -> error("Nobody to block") },
                verification,
            ),
            { context, after, onOutput ->
                assertEquals(ScanCodeComponent.AfterVerified.ShowResult, after)
                scans += context.lifecycle
                scanSays = onOutput
                PreviewScanCodeComponent()
            },
        )(DefaultComponentContext(lifecycle), start) {
            outputs += it
        }

    /** The code is good once, so it must not be there while the camera is; the camera ends with its half (ADR-013). */
    @Test
    fun onlyTheHalfThatShowsExists() {
        val page = page(Half.MyCode)
        assertEquals(1, verification.showing)
        assertEquals(0, scans.size)

        page.onHalfClicked(Half.Scan)
        assertEquals(Half.Scan, page.stack.value.active.instance.half)
        assertEquals(emptyList(), page.stack.value.backStack)
        assertEquals(0, verification.showing)
        assertEquals(Lifecycle.State.RESUMED, scans.single().state)

        page.onHalfClicked(Half.MyCode)
        assertEquals(1, verification.showing)
        assertEquals(Lifecycle.State.DESTROYED, scans.single().state)
    }

    @Test
    fun aTapOnTheHalfThatShowsChangesNothing() {
        val page = page(Half.Scan)
        page.onHalfClicked(Half.Scan)
        assertEquals(1, scans.size)
        assertEquals(0, verification.showing)
    }

    @Test
    fun backAndMessageGoToThePageThatOpenedIt() {
        val page = page(Half.Scan)
        scanSays(ScanCodeComponent.Output.Back)
        scanSays(ScanCodeComponent.Output.OpenChat(ChatId(7)))
        page.onBackClicked()
        assertEquals(listOf(Output.Back, Output.OpenChat(ChatId(7)), Output.Back), outputs)
    }
}
