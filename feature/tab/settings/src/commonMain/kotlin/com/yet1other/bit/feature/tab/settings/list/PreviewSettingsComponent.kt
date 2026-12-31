package com.yet1other.bit.feature.tab.settings.list

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent.FullPage
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent.Me
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent.Model
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent.Near
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent.Notifying
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent.Row
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent.Sheet
import com.yet1other.bit.feature.tab.settings.page.OwnPage
import com.yet1other.bit.feature.tab.settings.page.profile.PreviewEditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.qr.PreviewQrCodeComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests. The sheet and the pages about you open and close. */
class PreviewSettingsComponent(
    name: String = "Alex",
    near: Near? = Near.People(4),
    notifying: Notifying = Notifying.On,
    sheet: Boolean = false,
) : SettingsComponent {

    override val model: Value<Model> =
        MutableValue(
            Model(
                me = Me(PeerName(name, "3F2A"), Avatar.Shape(index = 19, color = 15)),
                near = near,
                groups =
                    listOf(
                        listOf(Row.Saved, Row.Archived(2)),
                        listOf(
                            Row.Notifications(notifying),
                            Row.Privacy(blocked = 1),
                            Row.DataStorage,
                            Row.Appearance(ThemeMode.System),
                        ),
                        listOf(Row.Network(near.takeIf { it !is Near.People }), Row.Language),
                        listOf(Row.About("1.0")),
                        listOf(Row.EmergencyWipe),
                    ),
            ),
        )
    override val notSaved: Flow<Unit> = emptyFlow()

    private val sheets = MutableValue(if (sheet) avatarSheet() else ChildSlot<Any, Sheet>())
    override val sheetSlot: Value<ChildSlot<*, Sheet>> = sheets

    private val pages = MutableValue(ChildSlot<Any, FullPage>())
    override val pageSlot: Value<ChildSlot<*, FullPage>> = pages
    override val backHandler: BackHandler = BackDispatcher()

    override fun onAvatarClicked() {
        sheets.value = avatarSheet()
    }

    override fun onMyQrCodeClicked() = show(FullPage.QrCode(PreviewQrCodeComponent { pages.value = ChildSlot() }))

    override fun onScanClicked() = onMyQrCodeClicked()

    override fun onEditProfileClicked() = show(FullPage.EditProfile(PreviewEditProfileComponent()))

    override fun onRowClicked(row: Row) = Unit

    override fun close(page: OwnPage) = Unit

    private fun show(page: FullPage) {
        pages.value = ChildSlot(Child.Created(configuration = page, instance = page))
    }

    private fun avatarSheet(): ChildSlot<Any, Sheet> =
        ChildSlot(
            Child.Created(configuration = "avatar", instance = Sheet.AvatarPicker(PreviewAvatarPickerComponent())),
        )
}
