package com.yet1other.bit.feature.media.main

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.media.dialog.connect.ConnectPhoneComponent
import com.yet1other.bit.feature.media.dialog.connect.PreviewConnectPhoneComponent
import com.yet1other.bit.feature.media.main.MediaViewerComponent.Bearer
import com.yet1other.bit.feature.media.main.MediaViewerComponent.Dialog
import com.yet1other.bit.feature.media.main.MediaViewerComponent.Output
import com.yet1other.bit.feature.media.main.MediaViewerComponent.Picture
import com.yet1other.bit.feature.media.main.MediaViewerComponent.WaitReason

/**
 * For Compose previews and UI tests: IMG_2041.jpg, 18 MB, original quality. [state] picks a frame of Media-states;
 * [hotspot] makes Accept take the iPhone-with-Android path (the Connect dialog first). Every intent moves the model the
 * way the transfer would.
 */
class PreviewMediaViewerComponent(
    state: State = State.Viewer,
    private val hotspot: Boolean = false,
    private val onOutput: (Output) -> Unit = {},
) : MediaViewerComponent {

    /**
     * The drawn frames: viewer; request from a verified peer over Bluetooth (pair offered); request from an unknown
     * peer (no pair); transfer progress; paused; the iPhone "Connect to Sam's phone?" step; failed tile.
     */
    enum class State {
        Viewer,
        Request,
        RequestUnknown,
        Transfer,
        Paused,
        ConnectPhone,
        Failed,
    }

    private val offer: MediaViewerComponent.State.Offered =
        MediaViewerComponent.State.Offered(needsFastTransfer = true, canPair = state != State.RequestUnknown)

    private val current =
        MutableValue(
            MediaViewerComponent.Model(
                sender = if (state == State.RequestUnknown) "Giorgi" else "Sam K.",
                time = "Today 14:10",
                fileName = "IMG_2041.jpg",
                bytes = BYTES,
                originalQuality = true,
                picture = Picture(file = null, blurhash = null, aspectRatio = 0.75f, placeholderColor = 5),
                state =
                    when (state) {
                        State.Viewer -> MediaViewerComponent.State.Ready
                        State.Request,
                        State.RequestUnknown -> offer
                        State.Transfer ->
                            MediaViewerComponent.State.Transferring(doneBytes = BYTES * 42 / 100, Bearer.FastTransfer)
                        State.Paused -> MediaViewerComponent.State.Paused
                        State.ConnectPhone -> MediaViewerComponent.State.Waiting(WaitReason.Connecting)
                        State.Failed -> MediaViewerComponent.State.Failed
                    },
            ),
        )
    override val model: Value<MediaViewerComponent.Model> = current

    private val dialogs = MutableValue<ChildSlot<Any, Dialog>>(ChildSlot())
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = dialogs

    init {
        if (state == State.ConnectPhone) openConnect()
    }

    override fun onCloseClicked() = onOutput(Output.Close)

    /** The system share sheet is drawn by the OS; nothing to show in a preview. */
    override fun onShareClicked() = Unit

    override fun onAcceptClicked() {
        if (current.value.state !is MediaViewerComponent.State.Offered) return
        when {
            hotspot -> {
                moveTo(MediaViewerComponent.State.Waiting(WaitReason.Connecting))
                openConnect()
            }
            offer.needsFastTransfer -> moveTo(MediaViewerComponent.State.Waiting(WaitReason.FastTransfer))
            else -> moveTo(MediaViewerComponent.State.Transferring(doneBytes = 0, Bearer.Bluetooth))
        }
    }

    override fun onDeclineClicked() = onOutput(Output.Close)

    override fun onPairClicked() = onOutput(Output.OpenPairing(SENDER_CHAT))

    override fun onCancelClicked() = moveTo(offer)

    override fun onRetryClicked() = moveTo(MediaViewerComponent.State.Transferring(doneBytes = 0, Bearer.FastTransfer))

    private fun openConnect() {
        val name = current.value.sender ?: return
        dialogs.value =
            ChildSlot(
                Child.Created(
                    configuration = CONNECT,
                    instance =
                        Dialog.ConnectPhone(PreviewConnectPhoneComponent(name.substringBefore(' '), ::onConnectOutput)),
                ),
            )
    }

    private fun onConnectOutput(output: ConnectPhoneComponent.Output) {
        dialogs.value = ChildSlot()
        when (output) {
            // iOS shows its "Join Wi-Fi network?" alert here; once joined, the transfer runs.
            ConnectPhoneComponent.Output.Confirmed ->
                moveTo(MediaViewerComponent.State.Transferring(doneBytes = BYTES * 42 / 100, Bearer.FastTransfer))
            ConnectPhoneComponent.Output.Cancelled -> moveTo(offer)
        }
    }

    private fun moveTo(state: MediaViewerComponent.State) {
        current.value = current.value.copy(state = state)
    }

    private companion object {
        const val BYTES = 18_000_000L
        const val CONNECT = "connect"
        val SENDER_CHAT = ChatId(1)
    }
}
