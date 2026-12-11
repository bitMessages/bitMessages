package com.yet1other.bit.feature.live.menu.nickname

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.live.PeerKey

/**
 * The Live area nickname menu ("Tap nickname: message privately", Live-states): a popup anchored at the tapped
 * message, labelled with the nickname and suffix ("Alex #B71C"), with Message privately, View profile, Block.
 * [Model.actions] holds what you can do now; the parent handles a pick and closes the menu.
 *
 * No Default yet: **M3** with the Live area (Block needs `PeerRepository.block`, M5). No store.
 */
interface NicknameMenuComponent {
    val model: Value<Model>

    fun onActionClicked(action: Action)

    /** Scrim tap or back. */
    fun onDismissed()

    data class Model(
        val peer: PeerKey,
        val nickname: String,
        val fingerprintSuffix: String?,
        val verified: Boolean,
        val actions: List<Action>,
    )

    /** Icons: lock, person, block. */
    enum class Action { MessagePrivately, ViewProfile, Block }

    sealed interface Output {
        data class Picked(val peer: PeerKey, val action: Action) : Output

        data object Dismissed : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            peer: PeerKey,
            onOutput: (Output) -> Unit,
        ): NicknameMenuComponent
    }
}
