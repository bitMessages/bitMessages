package com.yet1other.bit.feature.tab.chats.sheet.network

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent

/** For Compose previews and UI tests. The default is the design's sheet: 12 in the area, 5 nearby, 7 via hops. */
class PreviewNetworkSheetComponent(
    model: NetworkSheetComponent.Model =
        NetworkSheetComponent.Model(
            inArea = 12,
            nearby = 5,
            viaHops = 7,
            bluetooth = ChatsComponent.Bluetooth.On,
            fastTransfer = true,
            battery = NetworkSheetComponent.BatteryMode.Balanced,
            canOpenNetworkSettings = true,
        ),
) : NetworkSheetComponent {
    override val model: Value<NetworkSheetComponent.Model> = MutableValue(model)

    override fun onNetworkSettingsClicked() = Unit

    override fun onCloseClicked() = Unit
}
