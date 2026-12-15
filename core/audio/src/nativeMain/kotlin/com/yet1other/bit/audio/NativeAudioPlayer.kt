package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.AudioPlayer
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.*
import platform.Foundation.NSURL

/** AVAudioPlayer for one file. The system pauses it on an interruption; it stays where it was. */
@OptIn(ExperimentalForeignApi::class)
internal class NativeAudioPlayer : AudioPlayer {

    private var player: AVAudioPlayer? = null

    override fun play(path: String, fromMs: Long): Boolean {
        stop()
        val session = AVAudioSession.sharedInstance()
        if (!session.setCategory(AVAudioSessionCategoryPlayback, error = null) || !session.setActive(true, error = null)) {
            return false
        }
        val created = open(path) ?: return false
        created.currentTime = fromMs / MS_PER_SECOND
        if (!created.play()) return false
        player = created
        return true
    }

    override fun pause() {
        player?.pause()
    }

    override fun stop() {
        player?.stop()
        player = null
    }

    override fun isPlaying(): Boolean = player?.playing == true

    override fun positionMs(): Long = ((player?.currentTime ?: 0.0) * MS_PER_SECOND).toLong()

    override fun durationMs(path: String): Long? = open(path)?.let { (it.duration * MS_PER_SECOND).toLong() }

    private fun open(path: String): AVAudioPlayer? = AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(path), error = null)

    private companion object {
        const val MS_PER_SECOND = 1_000.0
    }
}
