package com.yet1other.bit

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.ExperimentalDecomposeApi
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.yet1other.bit.di.TestAppGraph
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.tab.main.panel.settings.SettingsPanelComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import dev.zacsweers.metro.createGraphFactory
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * On a wide window the list of Settings and its page are both there. Of the QR page and of Edit profile there is still
 * only one (ADR-013).
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalDecomposeApi::class)
class OneCodeOnTwoPanesTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val lifecycle = LifecycleRegistry()

    private object NoRadio : BleRadio {
        override val events: Flow<RadioEvent> = emptyFlow()

        override fun startScan() = Unit

        override fun stopScan() = Unit

        override fun startAdvertising() = Unit

        override fun stopAdvertising() = Unit

        override fun connect(ref: RadioDeviceRef.Remote) = Unit

        override fun disconnect(ref: RadioDeviceRef) = Unit

        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray) = WriteResult.Disconnected
    }

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun tearDown() {
        runBlocking { withContext(Dispatchers.Main) { lifecycle.destroy() } }
        // Not reset: see ChatOutOfSightTest.
        Dispatchers.setMain(Dispatchers.Unconfined)
        isAssertOnMainThreadEnabled = true
        main.close()
    }

    private fun withTwoPanes(test: (list: SettingsComponent, privacy: PrivacyComponent) -> Unit) = runBlocking {
        val graph = createGraphFactory<TestAppGraph.Factory>().create(NoRadio)
        graph.identityRepository.state.first { it == IdentityState.NeedsOnboarding }
        graph.identityRepository.prepare()
        check(graph.identityRepository.finish("Alex", avatar = null))
        withContext(Dispatchers.Main) {
            val root = graph.rootComponentFactory(DefaultComponentContext(lifecycle), startLink = null)
            lifecycle.resume()
            val tabs =
                withTimeout(30_000) {
                    while (root.stack.value.active.instance !is RootComponent.Child.Tab) delay(20)
                    assertIs<RootComponent.Child.Tab>(root.stack.value.active.instance).component
                }
            tabs.openSettings()
            tabs.setPanelsMode(ChildPanelsMode.DUAL)
            val panel = assertIs<TabComponent.MainChild.SettingsChild>(tabs.childStack.value.active.instance).component
            val list = panel.panels.value.main.instance
            list.onRowClicked(SettingsComponent.Row.Privacy(blocked = 0))
            test(list, assertIs<SettingsPanelComponent.Details.Privacy>(panel.panels.value.details?.instance).component)
        }
    }

    private val SettingsComponent.qrCode: QrCodeComponent?
        get() =
            when (val page = pageSlot.value.child?.instance) {
                is SettingsComponent.FullPage.QrCode -> page.component
                is SettingsComponent.FullPage.EditProfile -> page.component.qrCode
                null -> null
            }

    private val PrivacyComponent.qrCode: QrCodeComponent?
        get() =
            when (val page = pageSlot.value.child?.instance) {
                is PrivacyComponent.FullPage.EditProfile -> page.component.qrCode
                is PrivacyComponent.FullPage.Verified -> page.component.pageSlot.value.child?.instance
                is PrivacyComponent.FullPage.Blocked,
                null -> null
            }

    private val EditProfileComponent.qrCode: QrCodeComponent?
        get() =
            when (val page = pageSlot.value.child?.instance) {
                is EditProfileComponent.FullPage.QrCode -> page.component
                null -> null
            }

    private fun PrivacyComponent.openScan() {
        onVerifiedClicked()
        assertIs<PrivacyComponent.FullPage.Verified>(pageSlot.value.child?.instance).component.onVerifySomebodyClicked()
    }

    @Test
    fun theQrPageOfTheListClosesTheOneOfPrivacyAndTheOtherWayRound() = withTwoPanes { list, privacy ->
        privacy.openScan()
        assertNotNull(privacy.qrCode)

        list.onMyQrCodeClicked()
        assertNotNull(list.qrCode)
        assertNull(privacy.qrCode, "two QR pages at once")
        assertIs<PrivacyComponent.FullPage.Verified>(privacy.pageSlot.value.child?.instance, "the page under it stays")

        assertIs<PrivacyComponent.FullPage.Verified>(privacy.pageSlot.value.child?.instance)
            .component
            .onVerifySomebodyClicked()
        assertNotNull(privacy.qrCode)
        assertNull(list.qrCode)
    }

    @Test
    fun theQrPageOverEditProfileCountsToo() = withTwoPanes { list, privacy ->
        list.onMyQrCodeClicked()
        privacy.onEditProfileClicked()
        assertNotNull(list.qrCode)

        assertIs<PrivacyComponent.FullPage.EditProfile>(privacy.pageSlot.value.child?.instance)
            .component
            .onMyQrCodeClicked()
        assertNotNull(privacy.qrCode)
        assertNull(list.qrCode)

        list.onScanClicked()
        assertNull(privacy.qrCode)
        assertIs<PrivacyComponent.FullPage.EditProfile>(privacy.pageSlot.value.child?.instance)
    }

    @Test
    fun thereIsOneDraftOfYourProfile() = withTwoPanes { list, privacy ->
        privacy.onEditProfileClicked()
        list.onEditProfileClicked()
        assertIs<SettingsComponent.FullPage.EditProfile>(list.pageSlot.value.child?.instance)
        assertNull(privacy.pageSlot.value.child)

        privacy.onEditProfileClicked()
        assertIs<PrivacyComponent.FullPage.EditProfile>(privacy.pageSlot.value.child?.instance)
        assertNull(list.pageSlot.value.child)
    }
}
