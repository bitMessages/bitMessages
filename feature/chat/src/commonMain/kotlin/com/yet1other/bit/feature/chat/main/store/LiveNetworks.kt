package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.live.LiveAreaRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

@Inject
internal class LiveNetworks(live: LiveAreaRepository, bluetooth: BluetoothAccess) {
    val network: Flow<LiveNetwork> =
        combine(bluetooth.permission, live.area) { permission, area -> LiveNetwork(permission, area.bluetoothOn) }
            .distinctUntilChanged()
}
