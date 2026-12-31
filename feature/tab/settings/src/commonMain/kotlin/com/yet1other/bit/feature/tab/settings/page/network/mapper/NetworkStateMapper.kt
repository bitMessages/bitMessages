package com.yet1other.bit.feature.tab.settings.page.network.mapper

import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent.Now
import com.yet1other.bit.feature.tab.settings.page.network.store.NetworkStore

internal fun NetworkStore.State.toModel(choosesBackground: Boolean) =
    NetworkComponent.Model(
        now =
            when (bluetooth) {
                BluetoothPermission.Granted ->
                    when {
                        area.bluetoothOn == false -> Now.BluetoothOff
                        area.clockDiffers -> Now.ClockDiffers
                        // Only a radio that runs can say that nobody is there.
                        area.bluetoothOn == true -> Now.People(area.inArea, area.overOthers)
                        area.inArea > 0 || area.overOthers > 0 ->
                            Now.People(area.inArea.takeIf { it > 0 }, area.overOthers)
                        else -> null
                    }
                BluetoothPermission.LocationOff -> Now.LocationOff
                BluetoothPermission.NotAsked,
                BluetoothPermission.Denied -> Now.NoBluetooth
            },
        background = background.takeIf { choosesBackground },
    )
