package com.yet1other.bit.feature.tab.settings.page.notifications

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import kotlinx.coroutines.flow.Flow

/**
 * C10 Notifications: Messages, Groups and Reactions (switches); Privacy: Text on lock screen (Android) or "Previews
 * on lock screen · Set by iPhone"; the system notification settings; the notes on muted chats and background
 * delivery. Every notification is made on this phone (ADR-058).
 *
 * Beyond the code: Groups come with M6 and Reactions with their own notification, so the Default leaves both out.
 * [PreviewNotificationsComponent] draws the design.
 */
interface NotificationsComponent {
    val model: Value<Model>

    /** A choice the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    /** Asks for the permission, or opens the system settings once the system no longer asks. Only when not [Model.allowed]. */
    fun onAllowClicked()

    fun onMessagesToggled()

    /** Only when [Model.groups] is not null. */
    fun onGroupsToggled()

    /** Only when [Model.reactions] is not null. */
    fun onReactionsToggled()

    /** Only when [Model.textOnLockScreen] is not null. */
    fun onTextOnLockScreenToggled()

    /** Opens the platform's notification settings for this app. */
    fun onSystemSettingsClicked()

    fun onBackClicked()

    data class Model(
        /** The system lets the app show notifications. False: a row above the switches offers to allow them. */
        val allowed: Boolean,
        val messages: Boolean,
        /** Null: no row. */
        val groups: Boolean?,
        /** Null: no row. */
        val reactions: Boolean?,
        /** Null where the system decides (iPhone): the row is a note instead of a switch. */
        val textOnLockScreen: Boolean?,
        val canOpenSystemSettings: Boolean,
    )

    sealed interface Output {
        data object Back : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): NotificationsComponent
    }
}
