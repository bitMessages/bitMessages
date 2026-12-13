package com.yet1other.bit.feature.live.dialog.block

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.live.PeerKey

/**
 * "Block Alex?" confirmation from the Live area menus: icon block, body "Alex cannot send you messages. You can
 * unblock Alex in Settings, Privacy.", Cancel / Block. Not drawn for the Live area itself: it reuses the C7
 * profile's block confirmation (Profile-states), so Block is never a one-tap action.
 *
 * No Default yet: **M3** with the Live area; blocking itself is `PeerRepository.block` (**M5**). No store.
 */
interface BlockPeerComponent {
    val model: Value<Model>

    fun onBlockClicked()

    fun onCancelClicked()

    /** [nickname] with the suffix when the menu showed one ("Alex #B71C"). */
    data class Model(
        val nickname: String,
        val fingerprintSuffix: String?,
    )

    sealed interface Output {
        data class Confirmed(val peer: PeerKey) : Output

        data object Cancelled : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            peer: PeerKey,
            onOutput: (Output) -> Unit,
        ): BlockPeerComponent
    }
}
