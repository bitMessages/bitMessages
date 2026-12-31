package com.yet1other.bit.feature.tab.settings.main.mapper

import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Near
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Notifying
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Row
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStore
import com.yet1other.bit.feature.tab.settings.name

internal fun SettingsStore.State.toModel(version: String, choosesLanguage: Boolean): SettingsComponent.Model {
    val near =
        when (bluetooth) {
            BluetoothPermission.Granted ->
                when {
                    area.bluetoothOn == false -> Near.BluetoothOff
                    area.clockDiffers -> Near.ClockDiffers
                    // Only a radio that runs can say that nobody is there.
                    area.inArea > 0 || area.bluetoothOn == true -> Near.People(area.inArea)
                    else -> null
                }
            BluetoothPermission.LocationOff -> Near.LocationOff
            BluetoothPermission.NotAsked,
            BluetoothPermission.Denied -> Near.NoBluetooth
        }
    return SettingsComponent.Model(
        me = identity?.let { SettingsComponent.Me(it.name, it.avatar) },
        near = near,
        groups =
            listOf(
                listOf(Row.Saved, Row.Archived(archived)),
                listOf(Row.Notifications(notifying), Row.Privacy(blocked), Row.DataStorage, Row.Appearance(theme)),
                listOfNotNull(Row.Network(near.takeIf { it !is Near.People }), Row.Language.takeIf { choosesLanguage }),
                listOf(Row.About(version)),
                listOf(Row.EmergencyWipe),
            ),
    )
}

private val SettingsStore.State.notifying: Notifying?
    get() =
        when {
            !notificationsAllowed -> Notifying.OffInSystem
            else -> notifyMessages?.let { if (it) Notifying.On else Notifying.Off }
        }
