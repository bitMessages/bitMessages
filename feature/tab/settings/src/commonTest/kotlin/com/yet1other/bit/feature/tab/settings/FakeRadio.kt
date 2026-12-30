package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.live.LiveAreaRepository
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeBluetooth(initial: BluetoothPermission = BluetoothPermission.Granted) : BluetoothAccess {
    override val permission = MutableStateFlow(initial)

    var settingsOpened = 0
        private set

    var locationOpened = 0
        private set

    override suspend fun request(): BluetoothPermission = permission.value

    override fun openSettings() {
        settingsOpened++
    }

    override fun openLocationSettings() {
        locationOpened++
    }
}

internal class FakeLiveArea(inArea: Int = 0, overOthers: Int = 0) : LiveAreaRepository {
    override val area = MutableStateFlow(LiveArea(inArea, overOthers, bluetoothOn = true))

    override suspend fun chat(): ChatId = ChatId(1)
}
