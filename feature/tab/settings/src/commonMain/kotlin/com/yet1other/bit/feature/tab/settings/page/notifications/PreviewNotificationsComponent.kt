package com.yet1other.bit.feature.tab.settings.page.notifications

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent.Model
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.PreviewMutedChatsComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * For Compose previews and UI tests: allowed, 2 muted chats, the lock screen text off. [textOnLockScreen]: null draws
 * the iPhone. The switches flip and Muted chats opens.
 */
class PreviewNotificationsComponent(textOnLockScreen: Boolean? = false, allowed: Boolean = true) :
    NotificationsComponent {
    private val state =
        MutableValue(Model(allowed = allowed, messages = true, muted = 2, textOnLockScreen = textOnLockScreen))
    override val model: Value<Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    private val pages = MutableValue(ChildSlot<Any, MutedChatsComponent>())
    override val pageSlot: Value<ChildSlot<*, MutedChatsComponent>> = pages
    override val backHandler: BackHandler = BackDispatcher()

    override fun onAllowClicked() = update { copy(allowed = true) }

    override fun onMessagesToggled() = update { copy(messages = !messages) }

    override fun onMutedChatsClicked() {
        pages.value =
            ChildSlot(
                Child.Created(
                    configuration = "muted",
                    instance = PreviewMutedChatsComponent { pages.value = ChildSlot() },
                ),
            )
    }

    override fun onTextOnLockScreenToggled() = update { copy(textOnLockScreen = textOnLockScreen?.not()) }

    override fun onSystemSettingsClicked() = Unit

    override fun onBackClicked() = Unit

    private fun update(transform: Model.() -> Model) {
        state.value = state.value.transform()
    }
}
