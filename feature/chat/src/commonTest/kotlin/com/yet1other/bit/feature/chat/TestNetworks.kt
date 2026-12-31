package com.yet1other.bit.feature.chat

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.live.LiveAreaRepository
import com.yet1other.bit.feature.chat.main.store.LiveNetwork
import com.yet1other.bit.feature.chat.main.store.LiveNetworks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Follows [now]. */
internal fun testNetworks(
    now: MutableStateFlow<LiveNetwork> = MutableStateFlow(LiveNetwork(BluetoothPermission.Granted, bluetoothOn = true)),
) =
    LiveNetworks(
        live =
            object : LiveAreaRepository {
                override val area: Flow<LiveArea> = now.map { LiveArea(inArea = 0, bluetoothOn = it.bluetoothOn) }

                override suspend fun chat() = ChatId(77)
            },
        bluetooth =
            object : BluetoothAccess {
                override val permission: StateFlow<BluetoothPermission> =
                    now.map { it.permission!! }
                        .stateIn(CoroutineScope(Dispatchers.Unconfined), SharingStarted.Eagerly, now.value.permission!!)

                override suspend fun request() = permission.value

                override fun openSettings() = Unit
            },
    )
