package com.yet1other.bit.feature.tab.settings.page.notifications

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent
import kotlinx.coroutines.flow.Flow

/**
 * C10 Notifications (Settings7 board): what notifies, what never does with the page Muted chats, the notification
 * settings of the system, and the text on the lock screen. Every notification is made on this phone (ADR-058).
 */
interface NotificationsComponent : BackHandlerOwner {
    val model: Value<Model>

    /** A choice the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    /** Muted chats, over the whole page. */
    val pageSlot: Value<ChildSlot<*, MutedChatsComponent>>

    /**
     * Asks for the permission, or opens the system settings once the system no longer asks. Only when not
     * [Model.allowed].
     */
    fun onAllowClicked()

    fun onMessagesToggled()

    fun onMutedChatsClicked()

    /** Only when [Model.textOnLockScreen] is not null. */
    fun onTextOnLockScreenToggled()

    /** Opens the notification settings of the system for this app. */
    fun onSystemSettingsClicked()

    fun onBackClicked()

    data class Model(
        /** The system lets the app show notifications. */
        val allowed: Boolean,
        /** Of private chats and groups. */
        val messages: Boolean,
        /** How many chats are muted; null until it is known. */
        val muted: Int?,
        /** Null where the system decides (iPhone). */
        val textOnLockScreen: Boolean?,
    )

    sealed interface Output {
        data object Back : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): NotificationsComponent
    }
}
