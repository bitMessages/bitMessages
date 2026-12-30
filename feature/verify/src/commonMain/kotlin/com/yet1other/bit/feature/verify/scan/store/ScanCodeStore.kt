package com.yet1other.bit.feature.verify.scan.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.verify.model.CheckCode
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Camera
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.ScanResult

/** One scan after the other. Nothing of it is kept over a new process, and nothing is logged. */
internal interface ScanCodeStore : Store<ScanCodeStore.Intent, ScanCodeStore.State, ScanCodeStore.Label> {

    sealed interface Intent {
        data class CameraChanged(val camera: Camera) : Intent

        data class CodeScanned(val text: String) : Intent

        data object TryAgain : Intent

        data object Message : Intent
    }

    data class State(
        val step: Step = Step.Scan,
        val camera: Camera = Camera.Asking,
        /** Of the last code; null until it is known, and again at the camera. */
        val peer: Peer? = null,
    )

    sealed interface Step {
        data object Scan : Step

        data class Waiting(val checkCode: CheckCode? = null) : Step

        data class Result(val result: ScanResult) : Step
    }

    sealed interface Label {
        data class OpenChat(val id: ChatId) : Label

        /** The chat could not be stored. */
        data object NotSaved : Label
    }

    sealed interface Msg {
        data class CameraKnown(val camera: Camera) : Msg

        /** At the camera, or a code was read. */
        data class Started(val step: Step) : Msg

        data class Asked(val peer: Peer, val checkCode: CheckCode) : Msg

        data class Ended(val result: ScanResult, val peer: Peer? = null) : Msg
    }
}
