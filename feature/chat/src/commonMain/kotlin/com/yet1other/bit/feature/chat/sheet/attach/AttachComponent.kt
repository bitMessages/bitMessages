package com.yet1other.bit.feature.chat.sheet.attach

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId

/**
 * Attach photos or files (Attach.dc.html, Attach-states): Recent photos as a grid with selection numbers, Gallery and
 * Files, the access notice, the Bluetooth-only notice, the Original quality switch, then "2 selected" and "Send 2 · 1.4
 * MB". Photos only in v1; files are sent as they are.
 *
 * Beyond the code (M7, FILE_OFFER and media, ADR-023): no Default. The photo library, the system pickers and the access
 * dialog are platform calls the UI makes for the intents below.
 */
interface AttachComponent {
    val model: Value<Model>

    /** A photo in the grid: selects it (next number) or unselects it. */
    fun onPhotoClicked(index: Int)

    /** Only when [Model.originalQuality] is not [OriginalQuality.NeedsFastTransfer]. */
    fun onOriginalQualityClicked()

    /** photo_library "Gallery" / "Choose from gallery": the system photo picker. */
    fun onGalleryClicked()

    /** folder "Files": the system file picker. */
    fun onFilesClicked()

    /** "Manage" in the partial access notice: the system access dialog. */
    fun onManageClicked()

    /** "Allow access" when there is no access: the system permission dialog. */
    fun onAllowAccessClicked()

    fun onSendClicked()

    fun onDismissed()

    data class Model(
        val access: Access,
        /** Recent photos, newest first; empty without access. */
        val photos: List<Photo>,
        /**
         * "Only Bluetooth reaches Sam now. Photos are compressed to under 1 MB each. Files over 1 MB need fast
         * transfer."
         */
        val bluetoothOnly: Boolean,
        val originalQuality: OriginalQuality,
        /** "2 selected"; 0: "Select photos". */
        val selected: Int,
        /** What Send sends: compressed, or original sizes with [OriginalQuality.On]. */
        val totalBytes: Long,
        val canSend: Boolean,
    )

    sealed interface Access {
        data object Full : Access

        /** "You allowed access to 3 photos. Manage". */
        data class Partial(val count: Int) : Access

        /** "Allow access to your photos" with Choose from gallery and Allow access. */
        data object None : Access
    }

    data class Photo(
        /** Index into the identity palette for the placeholder until images load (M7). */
        val placeholder: Int,
        /** The size it is sent at ("Photo, 800 KB"). */
        val bytes: Long,
        /** Its number in the selection, 1-based; null when not selected. */
        val number: Int?,
    )

    enum class OriginalQuality {
        /** "Off: photos are compressed to under 1 MB each." */
        Off,

        /** "Sends photos as they are. Larger and slower." */
        On,

        /** Disabled: "Needs fast transfer" (only Bluetooth reaches the peer). */
        NeedsFastTransfer,
    }

    sealed interface Output {
        data object Dismissed : Output

        /** The parent adds the album to the chat. */
        data class Sent(val count: Int, val bytes: Long) : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            onOutput: (Output) -> Unit,
        ): AttachComponent
    }
}
