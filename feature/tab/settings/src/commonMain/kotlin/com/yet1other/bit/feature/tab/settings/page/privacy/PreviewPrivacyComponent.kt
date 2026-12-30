package com.yet1other.bit.feature.tab.settings.page.privacy

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.feature.tab.settings.page.OwnPage
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent.FullPage
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent.Model
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.PreviewBlockedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.PreviewVerifiedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.profile.PreviewEditProfileComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests: read receipts on, 1 blocked, 2 verified. The switches flip and the pages open. */
class PreviewPrivacyComponent : PrivacyComponent {
    private val state =
        MutableValue(Model(readReceipts = true, typingIndicator = true, eraseSaved = true, blocked = 1, verified = 2))
    override val model: Value<Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    private val pages = MutableValue(ChildSlot<Any, FullPage>())
    override val pageSlot: Value<ChildSlot<*, FullPage>> = pages
    override val backHandler: BackHandler = BackDispatcher()

    override fun onReadReceiptsToggled() {
        state.value = state.value.copy(readReceipts = !state.value.readReceipts)
    }

    override fun onTypingIndicatorToggled() {
        state.value = state.value.copy(typingIndicator = !state.value.typingIndicator)
    }

    override fun onEraseSavedToggled() {
        state.value = state.value.copy(eraseSaved = !state.value.eraseSaved)
    }

    override fun onBlockedClicked() = show(FullPage.Blocked(PreviewBlockedPeersComponent(count = 1) { close() }))

    override fun onVerifiedClicked() = show(FullPage.Verified(PreviewVerifiedPeersComponent { close() }))

    override fun onEditProfileClicked() = show(FullPage.EditProfile(PreviewEditProfileComponent()))

    override fun onBackClicked() = Unit

    override fun close(page: OwnPage) = Unit

    private fun show(page: FullPage) {
        pages.value = ChildSlot(Child.Created(configuration = page, instance = page))
    }

    private fun close() {
        pages.value = ChildSlot()
    }
}
