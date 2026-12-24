package com.yet1other.bit.feature.tab.settings.page.chats

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.settings.LiveHistory
import com.yet1other.bit.feature.tab.settings.dialog.choice.ChoiceComponent
import kotlinx.coroutines.flow.Flow

/**
 * C10 Chats and media: History (Group history, Live area history) and Delivery (Outbox period, Auto-download
 * media); each row opens a choice dialog and shows its value as the summary.
 *
 * The Default has only the Live area history ([LiveHistory], stored and applied in core:data). Group history comes
 * with groups (M6), the Outbox period with M4, auto-download with media (M7): until then their Model fields are null
 * and the page shows no row for them. [PreviewChatsAndMediaComponent] draws the whole design.
 */
interface ChatsAndMediaComponent {
    val model: Value<Model>

    /** A choice the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    fun onGroupHistoryClicked()

    fun onLiveHistoryClicked()

    fun onOutboxPeriodClicked()

    fun onAutoDownloadClicked()

    fun onBackClicked()

    fun onDialogDismissed()

    /** A null field has no row: its feature does not exist yet. */
    data class Model(
        val groupHistory: GroupHistory?,
        val liveHistory: LiveHistory,
        val outboxPeriod: OutboxPeriod?,
        val autoDownload: AutoDownload?,
    )

    /** "Keep for 7 days": older group messages are deleted from this phone. */
    enum class GroupHistory(val days: Int) { OneDay(1), SevenDays(7), ThirtyDays(30) }

    /** "72 h, then Failed". */
    enum class OutboxPeriod(val hours: Int) { Hours24(24), Hours48(48), Hours72(72) }

    /** Only from Favorite and Verified peers, never over Bluetooth, stops when storage is low. */
    enum class AutoDownload { PhotosAndFiles, PhotosOnly, Never }

    sealed interface Dialog {
        class GroupHistoryChoice(val component: ChoiceComponent<GroupHistory>) : Dialog
        class LiveHistoryChoice(val component: ChoiceComponent<LiveHistory>) : Dialog
        class OutboxPeriodChoice(val component: ChoiceComponent<OutboxPeriod>) : Dialog
        class AutoDownloadChoice(val component: ChoiceComponent<AutoDownload>) : Dialog
    }

    sealed interface Output {
        data object Back : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): ChatsAndMediaComponent
    }
}
