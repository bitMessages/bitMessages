package com.yet1other.bit.feature.chat.panel.attach

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import kotlinx.serialization.Serializable

/**
 * The attach section of the composer: what can be sent besides text, in the keyboard's place under the text field, as
 * the emoji section.
 *
 * The system's screens (the photo picker, the camera, the file picker) belong to the UI, which opens them from here;
 * what comes back goes to [com.yet1other.bit.feature.chat.main.ChatComponent.onPhotosPicked] or onFilePicked, and only
 * that closes the section: after a cancelled one it is still open. It lives in
 * [com.yet1other.bit.feature.chat.main.ChatComponent.panelSlot]; the chat owns whether it is open.
 */
interface AttachPanelComponent {
    val model: Value<Model>

    /** The clipboard may have changed while the app was away. */
    fun onItemsChanged(items: List<Item>)

    /** Escape on a keyboard. */
    fun onCloseClicked()

    data class Model(val items: List<Item>)

    /** In the order they are shown. */
    @Serializable
    enum class Item {
        Photos,
        Camera,
        File,
        Paste,
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            items: List<Item>,
            onClosed: () -> Unit,
        ): AttachPanelComponent
    }
}
