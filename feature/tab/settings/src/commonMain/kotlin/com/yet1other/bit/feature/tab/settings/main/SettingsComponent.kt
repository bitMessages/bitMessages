package com.yet1other.bit.feature.tab.settings.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.tab.settings.page.OwnPage
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * C10 Settings list (Settings-new board): you at the top, three tiles about you, then [Model.groups] of rows, each with
 * a short value.
 *
 * A subpage ([Page]) leaves through [Output.OpenPage]; the parent shows it over the list on a phone and beside it on a
 * wide window. The pages about you are in [pageSlot] and the avatar picker in [sheetSlot]. Emergency wipe opens C11
 * (feature:wipe).
 */
interface SettingsComponent : BackHandlerOwner {
    val model: Value<Model>

    /** A choice the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    val sheetSlot: Value<ChildSlot<*, Sheet>>

    /** A page over the whole list. */
    val pageSlot: Value<ChildSlot<*, FullPage>>

    fun onAvatarClicked()

    fun onMyQrCodeClicked()

    fun onScanClicked()

    fun onEditProfileClicked()

    fun onRowClicked(row: Row)

    /** The other pane opens [page]: it goes here. */
    fun close(page: OwnPage)

    /** The settings subpages. */
    @Serializable
    enum class Page {
        Privacy,
        Notifications,
        Network,
        DataStorage,
        Appearance,
        About,
    }

    data class Model(
        /** Null until the identity is read. */
        val me: Me?,
        /** Null: not known, as while the mesh does not run. */
        val near: Near?,
        val groups: List<List<Row>>,
    )

    data class Me(val name: PeerName, val avatar: Avatar)

    /** Who is around, or why that is not known. */
    sealed interface Near {
        /**
         * [count]: those with a direct link. Never added to the people over other phones: the two can disagree for a
         * moment.
         */
        data class People(val count: Int) : Near

        /** The switch of the phone. */
        data object BluetoothOff : Near

        /** The app may not use Bluetooth. */
        data object NoBluetooth : Near

        /** Nobody can be reached: a phone nearby has another time. */
        data object ClockDiffers : Near

        /** Android 10 and 11 find nobody then. */
        data object LocationOff : Near
    }

    /** A row with its value. */
    sealed interface Row {
        data object Saved : Row

        data class Archived(val count: Int) : Row

        /** [state]: null until it is known. */
        data class Notifications(val state: Notifying?) : Row

        data class Privacy(val blocked: Int) : Row

        data object DataStorage : Row

        data class Appearance(val theme: ThemeMode) : Row

        /** [problem]: null when Bluetooth works, or nothing is known. */
        data class Network(val problem: Near?) : Row

        /** The system's page of this app; only where there is one. */
        data object Language : Row

        data class About(val version: String) : Row

        data object EmergencyWipe : Row
    }

    enum class Notifying {
        On,
        Off,
        OffInSystem,
    }

    sealed interface Sheet {
        class AvatarPicker(val component: AvatarPickerComponent) : Sheet
    }

    sealed interface FullPage {
        class QrCode(val component: QrCodeComponent) : FullPage

        class EditProfile(val component: EditProfileComponent) : FullPage
    }

    sealed interface Output {
        data class OpenPage(val page: Page) : Output

        data class OpenChat(val chat: ChatId) : Output

        /** [page] opens here, so it must not stay in the other pane. */
        data class Opening(val page: OwnPage) : Output

        /** The page Archived of Chats. */
        data object OpenArchived : Output

        /** Emergency wipe: the root opens C11 over everything (M9). */
        data object EmergencyWipe : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): SettingsComponent
    }
}
