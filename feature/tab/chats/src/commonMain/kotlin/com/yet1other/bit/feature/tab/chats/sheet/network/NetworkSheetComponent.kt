package com.yet1other.bit.feature.tab.chats.sheet.network

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent

/**
 * The network details sheet that the Home network chip opens: In this area, Nearby (1 hop), Via hops (up to 7),
 * Bluetooth mesh, Fast transfer, Battery mode, and the Network settings button.
 *
 * Every value is nullable: a row shows only when the domain knows its value. Today the Default knows the area count (in
 * M2 every peer in the area is 1 hop away) and the Bluetooth state; the hop counts come with routing (M3), Fast
 * transfer and Battery mode with the network settings (M3, M8).
 */
interface NetworkSheetComponent {
    val model: Value<Model>

    /** Opens Settings > Network. Shown only when [Model.canOpenNetworkSettings]. */
    fun onNetworkSettingsClicked()

    fun onCloseClicked()

    data class Model(
        /** "In this area · 12 peers". */
        val inArea: Int?,
        /** "Nearby (1 hop) · 5 peers". */
        val nearby: Int?,
        /** "Via hops (up to 7) · 7 peers". */
        val viaHops: Int?,
        /** "Bluetooth mesh · On / Off". */
        val bluetooth: ChatsComponent.Bluetooth,
        /** "Fast transfer · On / Off"; null while there is no such setting. */
        val fastTransfer: Boolean?,
        /** "Battery mode · Balanced"; null while there is no such setting. */
        val battery: BatteryMode?,
        val canOpenNetworkSettings: Boolean,
    )

    enum class BatteryMode {
        Balanced,
        BatterySaver,
        AlwaysOn,
    }

    sealed interface Output {
        data object Close : Output

        data object OpenNetworkSettings : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            model: Value<Model>,
            onOutput: (Output) -> Unit,
        ): NetworkSheetComponent
    }
}
