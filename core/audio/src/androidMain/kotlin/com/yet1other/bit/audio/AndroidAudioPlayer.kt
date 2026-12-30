package com.yet1other.bit.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.audio.AudioPlayer
import kotlin.time.TimeSource

/**
 * MediaPlayer for one file. Losing audio focus (a call, another app) pauses it where it is. Focus is given back when
 * the note stops; a play from another place (a seek) keeps it, so music another app paused does not start for a moment.
 */
internal class AndroidAudioPlayer(context: Context) : AudioPlayer {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    private var player: MediaPlayer? = null
    private val focus =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change -> if (change < 0) pause() }
            .build()
    private val hold =
        AudioHold(
            onTake = { audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED },
            onGiveBack = { audio.abandonAudioFocusRequest(focus) },
        )

    override fun play(path: String, fromMs: Long): Boolean {
        player?.release()
        player = null
        if (!hold.take()) return false
        val created = MediaPlayer()
        try {
            val prepareStart = TimeSource.Monotonic.markNow()
            created.setAudioAttributes(attributes)
            created.setDataSource(path)
            created.prepare()
            val prepared = prepareStart.elapsedNow()
            val start = TimeSource.Monotonic.markNow()
            created.seekTo(fromMs.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
            created.start()
            Log.d(
                TAG,
                "voice play: prepare ${prepared.inWholeMilliseconds} ms, start ${start.elapsedNow().inWholeMilliseconds} ms",
            )
        } catch (_: Exception) {
            created.release()
            hold.giveBack()
            return false
        }
        player = created
        return true
    }

    override fun pause() {
        runCatching { player?.takeIf { it.isPlaying }?.pause() }
    }

    override fun stop() {
        player?.release()
        player = null
        hold.giveBack()
    }

    override fun isPlaying(): Boolean = runCatching { player?.isPlaying == true }.getOrDefault(false)

    override fun positionMs(): Long = runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)

    private companion object {
        const val TAG = "Voice"
    }

    override fun durationMs(path: String): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }
}
