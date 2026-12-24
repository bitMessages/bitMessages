package com.yet1other.bit.feature.tab.settings.page.notifications

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * For Compose previews and UI tests: all on, the lock screen text off. [textOnLockScreen]: null draws the iPhone
 * note; [allowed]: false draws the row that offers to allow notifications. Interactive: the switches flip.
 */
class PreviewNotificationsComponent(
    textOnLockScreen: Boolean? = false,
    allowed: Boolean = true,
) : NotificationsComponent {
    private val state = MutableValue(
        NotificationsComponent.Model(
            allowed = allowed,
            messages = true,
            groups = true,
            reactions = true,
            textOnLockScreen = textOnLockScreen,
            canOpenSystemSettings = true,
        ),
    )
    override val model: Value<NotificationsComponent.Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    override fun onAllowClicked() = update { copy(allowed = true) }
    override fun onMessagesToggled() = update { copy(messages = !messages) }
    override fun onGroupsToggled() = update { copy(groups = groups?.not()) }
    override fun onReactionsToggled() = update { copy(reactions = reactions?.not()) }
    override fun onTextOnLockScreenToggled() = update { copy(textOnLockScreen = textOnLockScreen?.not()) }
    override fun onSystemSettingsClicked() = Unit
    override fun onBackClicked() = Unit

    private fun update(transform: NotificationsComponent.Model.() -> NotificationsComponent.Model) {
        state.value = state.value.transform()
    }
}
