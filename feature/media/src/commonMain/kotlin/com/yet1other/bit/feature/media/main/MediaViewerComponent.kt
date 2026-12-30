package com.yet1other.bit.feature.media.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.media.dialog.connect.ConnectPhoneComponent

/**
 * C12 media viewer (design: Media, Media-states): one photo of a message, opened from a bubble or an album tile. Always
 * dark. Top bar: Close, sender and "Today 14:10 · 18 MB", Share (the system share sheet gets the photo file only: no
 * text, no link). The photo is full width, pinch to zoom.
 *
 * The photo may not be here yet, so the Model also covers the C12 request and transfer states: the request ("Sam wants
 * to send a photo", "IMG_2041.jpg · Original quality · 18 MB", Decline / Accept, the Bluetooth 1 MB note and "Pair for
 * fast transfer" for Favorite and Verified peers only), the transfer ("7.6 of 18 MB · Fast transfer", Cancel), paused
 * ("Paused: Sam is out of range. Resumes when Sam is back."), failed (Retry). Between an iPhone and an Android phone,
 * fast transfer uses a local hotspot: the app asks first ([dialogSlot], "Connect to Sam's phone?"), then iOS shows its
 * own "Join Wi-Fi network?" alert. The UI never says "Wi-Fi Aware", only "Fast transfer".
 *
 * The sender-side "Needs fast transfer" dialog (a file over 1 MB while only Bluetooth reaches the peer) belongs to the
 * chat's attachment flow, not to the viewer.
 *
 * No Default yet: files and media come with **M7** (direct link only, up to 1 MB over Bluetooth, ADR-023), fast
 * transfer and the hotspot dialog with **M10**. The Default needs, in `core:domain`: the photo of a message (file,
 * blurhash, size, name, sender, time) and its transfer state from `FileTransfer.progress` (§4.5: Offered, Accepted /
 * WaitingNearby, Transferring with bytes and bearer, Paused, Failed, Completed); `accept`, `decline`, `cancel`, retry;
 * the peer's trust and the `wifiAwareNeedsPairing` capability (PEER_STATE, ADR-015) for "Pair for fast transfer";
 * `FastTransferAvailability` (`LocalLinkTransport.availability`) and whether the bearer is the hotspot (iPhone with
 * Android); a platform share service that passes the file only.
 */
interface MediaViewerComponent {
    val model: Value<Model>

    /** The "Connect to Sam's phone?" dialog (iPhone with an Android phone). */
    val dialogSlot: Value<ChildSlot<*, Dialog>>

    fun onCloseClicked()

    /** Only in [State.Ready]: the system share sheet with the photo file. */
    fun onShareClicked()

    /** [State.Offered]. */
    fun onAcceptClicked()

    /** [State.Offered]: declines and closes the viewer. */
    fun onDeclineClicked()

    /** [State.Offered] with [State.Offered.canPair]: opens C13 pairing. */
    fun onPairClicked()

    /** [State.Waiting] or [State.Transferring]: stops the transfer; the photo is offered again. */
    fun onCancelClicked()

    /** [State.Failed]. */
    fun onRetryClicked()

    data class Model(
        /** Who sent the photo ("Sam K."); null = you. */
        val sender: String?,
        /** "Today 14:10", formatted by the mapper. */
        val time: String,
        /** "IMG_2041.jpg". */
        val fileName: String,
        /** File size; the UI writes "18 MB". */
        val bytes: Long,
        /** "Original quality" (sent by fast transfer at source size; ADR-014). */
        val originalQuality: Boolean,
        val picture: Picture,
        val state: State,
    )

    /**
     * What the viewer shows. [file]: the local file once downloaded (or yours); [blurhash]: the offer's preview
     * (ADR-014), shown blurred until the file is here; [aspectRatio]: width / height; [placeholderColor]: identity
     * palette index (0-7) the UI fills before the image loads, and in previews ("coloured tiles stand in for photos").
     */
    data class Picture(
        val file: String?,
        val blurhash: String?,
        val aspectRatio: Float,
        val placeholderColor: Int,
    )

    sealed interface State {
        /** The photo is here: full width, pinch to zoom, Share. */
        data object Ready : State

        /**
         * The request ("Sam wants to send a photo"): Decline / Accept. [needsFastTransfer]: the file is over 1 MB and
         * only Bluetooth reaches the sender now, so the card says "Bluetooth sends files up to 1 MB." and, with
         * [canPair], "Pair for fast transfer to get this photo." plus the Pair button (Favorite and Verified peers
         * whose phone needs pairing); without it, "This photo comes by fast transfer when it reaches Giorgi."
         */
        data class Offered(val needsFastTransfer: Boolean, val canPair: Boolean) : State

        /** Accepted, nothing moves yet. Cancel. */
        data class Waiting(val reason: WaitReason) : State

        /** "7.6 of 18 MB · Fast transfer", progress bar, Cancel. */
        data class Transferring(val doneBytes: Long, val bearer: Bearer) : State

        /** "Paused: Sam is out of range. Resumes when Sam is back." */
        data object Paused : State

        /** The transfer failed: Retry. */
        data object Failed : State
    }

    enum class WaitReason {
        /** "Waiting to connect": the fast transfer link is being set up (with the hotspot: after the dialog). */
        Connecting,

        /** "Waiting · Fast transfer": over 1 MB, it comes when fast transfer reaches the sender. */
        FastTransfer,
    }

    /** "Bluetooth mesh" (up to 1 MB, direct link only) or "Fast transfer". */
    enum class Bearer {
        Bluetooth,
        FastTransfer,
    }

    sealed interface Dialog {
        class ConnectPhone(val component: ConnectPhoneComponent) : Dialog
    }

    sealed interface Output {
        data object Close : Output

        /** "Pair for fast transfer": C13 pairing with the sender ([chat] is the sender's private chat). */
        data class OpenPairing(val chat: ChatId) : Output
    }

    fun interface Factory {
        /** The [index]-th photo of [message] in [chat] (a private chat or a group). */
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            message: MessageKey,
            index: Int,
            onOutput: (Output) -> Unit,
        ): MediaViewerComponent
    }
}
