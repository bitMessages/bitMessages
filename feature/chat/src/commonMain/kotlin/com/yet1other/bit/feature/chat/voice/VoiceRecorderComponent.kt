package com.yet1other.bit.feature.chat.voice

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId

/**
 * The voice recorder that replaces the composer row while the mic is held (Voice-recorder.dc.html, phases 2-6).
 * Hold to record and release to send; slide left past 120 dp to cancel; slide up 80 dp to lock (Delete, Pause,
 * Send); Pause or 60 s stops into review (play, Delete, record more, Send). Never sends by itself. Screen readers
 * start straight in [Phase.Locked].
 *
 * The chat opens it in private chats (ChatCapabilities.sendsVoice); the note goes as parts inside the encrypted private
 * message (ADR-040 amendment), Opus at 12 kbps. The finger tracking, the level ring and the haptics are UI; the
 * component holds the phase and what the recording has.
 */
interface VoiceRecorderComponent {
    val model: Value<Model>

    /** The finger is up: sends while [Phase.Recording]; cancels while [Phase.SlideToCancel]. */
    fun onReleased()

    /**
     * The hold ended without the finger being lifted: the system took the touch away (a system gesture, a call,
     * another view taking the touch) or the gesture ended some other way (the bottom area left the screen). Nothing is
     * sent; a recording that was not locked is stopped and thrown away.
     */
    fun onHoldCancelled()

    /** The finger crossed 120 dp to the left ([armed]) or came back. */
    fun onCancelArmed(armed: Boolean)

    /** The finger went 80 dp up: hands free. */
    fun onLocked()

    /** Pause while locked: stops into [Phase.Review]. */
    fun onStopClicked()

    /** delete (locked or review): the recording is gone. */
    fun onDeleteClicked()

    /** play_arrow / pause in review. */
    fun onPlayClicked()

    /** A tap or drag on the review waveform: plays on from [position], the share 0..1 (paused stays paused). */
    fun onSeek(position: Float)

    /** The mic in review: records more onto the end. */
    fun onRecordMoreClicked()

    fun onSendClicked()

    data class Model(
        val phase: Phase,
        /** "0:07". */
        val elapsed: String,
        /** Bar heights 0..1, oldest first; one bar per 100 ms. */
        val levels: List<Float>,
        /** From 50 s: the timer in the error colour. */
        val nearLimit: Boolean,
        /** Review: playing. */
        val playing: Boolean,
        /** Review: the share played, 0..1. */
        val position: Float,
    )

    enum class Phase {
        /** "Hold to record…" while the mic grows to 64 dp (the first 200 ms; a tap is never a recording). */
        Holding,

        /** Red dot, timer, live waveform, "‹ Cancel" and the lock pill. */
        Recording,

        /** Past 120 dp: trash, timer and mic in the error colour; release cancels. */
        SlideToCancel,

        /** Hands free: two rows with Delete, Pause and Send. */
        Locked,

        /** The whole waveform with play, Delete, record more and Send. */
        Review,
    }

    sealed interface Output {
        /**
         * The parent adds the voice message ([com.yet1other.bit.feature.chat.ChatComponent.Body.Voice]). [file] is the
         * one finished recording in app-private storage; from here the parent owns it and deletes it when it is done
         * (the chat's store encodes and stores it, then deletes it). Never logged.
         */
        data class Sent(val duration: String, val levels: List<Float>, val file: String) : Output

        /** Cancelled or deleted; the composer comes back. */
        data object Cancelled : Output

        /**
         * A tap: the finger was up within the first 200 ms ([Phase.Holding]), or before the microphone answered.
         * Nothing is kept; the composer comes back and the parent says to hold the mic.
         */
        data object TooShort : Output

        /** Nothing was recorded; the composer comes back and shows [reason] (a snackbar, as for the reaction limit). */
        data class Unavailable(val reason: Reason) : Output
    }

    enum class Reason {
        /** The microphone permission was refused: the snackbar says where to allow it. */
        MicrophoneDenied,

        /** The recorder did not start or did not finish a playable file. */
        RecordingFailed,
    }

    fun interface Factory {
        /** [handsFree]: no finger holds the mic (a screen reader, a keyboard); the recorder starts in [Phase.Locked]. */
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            handsFree: Boolean,
            onOutput: (Output) -> Unit,
        ): VoiceRecorderComponent
    }
}
