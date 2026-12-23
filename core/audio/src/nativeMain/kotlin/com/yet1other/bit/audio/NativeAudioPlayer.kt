package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.AudioPlayer
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.*
import platform.Foundation.NSURL
import platform.darwin.NSObject

/**
 * AVAudioPlayer for one file. The system pauses it on an interruption; it stays where it was. The audio session is
 * given back ([releaseAudioSession]) when the note is paused, stopped or played to its end, so music another app was
 * playing comes back.
 */
@OptIn(ExperimentalForeignApi::class)
internal class NativeAudioPlayer : AudioPlayer {

    private var player: AVAudioPlayer? = null

    /** Held here: the player keeps its delegate weakly. */
    private val finished = object : NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
            if (player === this@NativeAudioPlayer.player) releaseAudioSession()
        }
    }

    override fun play(path: String, fromMs: Long): Boolean {
        stop()
        val session = AVAudioSession.sharedInstance()
        if (!session.setCategory(AVAudioSessionCategoryPlayback, error = null) || !session.setActive(true, error = null)) {
            return false
        }
        val created = open(path)
        if (created == null) {
            releaseAudioSession()
            return false
        }
        created.currentTime = fromMs / MS_PER_SECOND
        created.delegate = finished
        if (!created.play()) {
            releaseAudioSession()
            return false
        }
        player = created
        return true
    }

    override fun pause() {
        val current = player ?: return
        current.pause()
        releaseAudioSession()
    }

    override fun stop() {
        val current = player ?: return
        player = null
        current.delegate = null
        current.stop()
        releaseAudioSession()
    }

    override fun isPlaying(): Boolean = player?.playing == true

    override fun positionMs(): Long = ((player?.currentTime ?: 0.0) * MS_PER_SECOND).toLong()

    override fun durationMs(path: String): Long? = open(path)?.let { (it.duration * MS_PER_SECOND).toLong() }

    private fun open(path: String): AVAudioPlayer? = AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(path), error = null)

    private companion object {
        const val MS_PER_SECOND = 1_000.0
    }
}

/**
 * Gives the audio session back after a note was recorded or played, and lets another app's audio go on. A failure is
 * ignored: it means some other player of this app still holds the session, which then gives it back itself.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun releaseAudioSession() {
    AVAudioSession.sharedInstance().setActive(
        false,
        withOptions = AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation,
        error = null,
    )
}
