package com.yet1other.bit.audio

import com.yet1other.bit.audio.wav.wavDurationMs
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.audio.AudioPlayer
import kotlin.time.TimeSource
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.*
import platform.Foundation.NSURL
import platform.darwin.NSObject

/**
 * AVAudioPlayer for one file. The system pauses it on an interruption; it stays where it was. The audio session is
 * given back ([releaseAudioSession]) when the note is paused, stopped or played to its end, so music another app was
 * playing comes back; a play from another place (a seek) keeps it, so that music does not start for a moment between.
 */
@OptIn(ExperimentalForeignApi::class)
internal class NativeAudioPlayer(
    private val hold: AudioHold = AudioHold(onTake = ::takeAudioSession, onGiveBack = ::releaseAudioSession),
) : AudioPlayer {

    private var player: AVAudioPlayer? = null

    /** Held here: the player keeps its delegate weakly. */
    private val finished =
        object : NSObject(), AVAudioPlayerDelegateProtocol {
            override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
                if (player === this@NativeAudioPlayer.player) hold.giveBack()
            }
        }

    override fun play(path: String, fromMs: Long): Boolean {
        drop()
        if (!hold.take()) return false
        val prepareStart = TimeSource.Monotonic.markNow()
        val created = open(path)?.takeIf { it.prepareToPlay() }
        val prepared = prepareStart.elapsedNow()
        if (created == null) {
            hold.giveBack()
            return false
        }
        created.currentTime = fromMs / MS_PER_SECOND
        created.delegate = finished
        val start = TimeSource.Monotonic.markNow()
        if (!created.play()) {
            hold.giveBack()
            return false
        }
        Log.d(
            TAG,
            "voice play: prepare ${prepared.inWholeMilliseconds} ms, start ${start.elapsedNow().inWholeMilliseconds} ms",
        )
        player = created
        return true
    }

    override fun pause() {
        val current = player ?: return
        current.pause()
        hold.giveBack()
    }

    override fun stop() {
        drop()
        hold.giveBack()
    }

    /** Stops the note that plays without giving the session back. */
    private fun drop() {
        val current = player ?: return
        player = null
        current.delegate = null
        current.stop()
    }

    override fun isPlaying(): Boolean = player?.playing == true

    override fun positionMs(): Long = ((player?.currentTime ?: 0.0) * MS_PER_SECOND).toLong()

    override fun durationMs(path: String): Long? = wavDurationMs(path)

    private fun open(path: String): AVAudioPlayer? =
        AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(path), error = null)

    private companion object {
        const val MS_PER_SECOND = 1_000.0
        const val TAG = "Voice"
    }
}

/** Makes the audio session the note player's; false when the system refused. */
@OptIn(ExperimentalForeignApi::class)
private fun takeAudioSession(): Boolean {
    val session = AVAudioSession.sharedInstance()
    return session.setCategory(AVAudioSessionCategoryPlayback, error = null) && session.setActive(true, error = null)
}

/**
 * Gives the audio session back after a note was recorded or played, and lets another app's audio go on. A failure is
 * ignored: it means some other player of this app still holds the session, which then gives it back itself.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun releaseAudioSession() {
    AVAudioSession.sharedInstance()
        .setActive(
            false,
            withOptions = AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation,
            error = null,
        )
}
