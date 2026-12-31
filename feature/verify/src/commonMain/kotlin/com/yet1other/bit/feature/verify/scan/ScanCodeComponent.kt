package com.yet1other.bit.feature.verify.scan

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.verify.PersonToVerify
import kotlinx.coroutines.flow.Flow

/**
 * Scan the QR code of anybody who is near (ADR-013), when the user has not said who it is: the camera, waiting for the
 * other person with the check code, and how it ended. When both are verified the chat with them opens, or the result
 * stays with Message on it ([AfterVerified]). A part of the sheet or the page of another component, which owns Back.
 *
 * Leaving ends the wait. A new process starts at the camera: no old code comes back.
 */
interface ScanCodeComponent {
    val model: Value<Model>

    /** The chat of [onMessageClicked] could not be opened: the phone could not store it. */
    val notSaved: Flow<Unit>

    fun onBackClicked()

    /** The camera found a QR code; [text] is what it holds, unchanged. Only [Step.Scan] takes it, and only one. */
    fun onCodeScanned(text: String)

    /** What the system says about the camera: at first, after its question, and again when the app comes back. */
    fun onCameraChanged(camera: Camera)

    /** From a [Step.Result] to the camera. */
    fun onTryAgainClicked()

    /** The chat with the person of a [ScanResult.Verified]. */
    fun onMessageClicked()

    data class Model(
        /** Whose code it was; null until that is known. */
        val peer: PersonToVerify?,
        val step: Step,
    )

    sealed interface Step {
        data class Scan(val camera: Camera) : Step

        /** [checkCode], 2 groups of 4 hex, is null while it is computed; so may be [Model.peer]. */
        data class Waiting(val checkCode: List<String>?) : Step

        data class Result(val result: ScanResult) : Step
    }

    enum class Camera {
        /** Not known yet, or the question of the system is up. */
        Asking,
        Allowed,

        /** Refused: the system settings are the way (the UI opens them). */
        Refused,

        /** The phone has none. */
        Missing,

        /** Allowed, but it does not open. Try again says [Allowed]. */
        Failed,
    }

    enum class ScanResult {
        /** You verified each other. */
        Verified,

        /** They saw a different code: maybe not their phone. */
        TheySawDifferentCode,

        /** Not a code of this app, or of a newer version. */
        NotACode,

        /** Your own code. */
        Yours,

        /** No direct connection to that phone. */
        NotNear,

        /** The code was too old for that phone. */
        TooOld,

        /** They did not answer in a minute, or left. */
        NoAnswer,

        /** This phone could not store it. */
        NotStored,

        /** The code of somebody you blocked. */
        Blocked,
    }

    sealed interface Output {
        data object Back : Output

        /** The chat with somebody you verified. */
        data class OpenChat(val id: ChatId) : Output
    }

    /** What follows when both are verified. */
    enum class AfterVerified {
        OpenChat,
        ShowResult,
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            after: AfterVerified,
            onOutput: (Output) -> Unit,
        ): ScanCodeComponent
    }
}
