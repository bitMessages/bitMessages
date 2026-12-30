package com.yet1other.bit.feature.media.dialog.connect

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/**
 * "Connect to Sam's phone?" (Media-states, iOS row: "iPhone ↔ Android fast transfer: app text first"): icon
 * wifi_tethering, body "Your iPhone leaves its Wi-Fi network for a moment and joins it again after the transfer.",
 * Cancel / Continue. After Continue, iOS shows its own "Join Wi-Fi network?" alert (system, not drawn by the app).
 * iPhone only: Android hosts the LocalOnlyHotspot and asks nothing.
 *
 * No Default yet: **M10** (`LocalLinkTransport` hotspot between Android and iPhone, `NEHotspotConfiguration`, ADR-015).
 * No store.
 */
interface ConnectPhoneComponent {
    val model: Value<Model>

    fun onContinueClicked()

    fun onCancelClicked()

    data class Model(val peerName: String)

    sealed interface Output {
        data object Confirmed : Output

        data object Cancelled : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            peerName: String,
            onOutput: (Output) -> Unit,
        ): ConnectPhoneComponent
    }
}
