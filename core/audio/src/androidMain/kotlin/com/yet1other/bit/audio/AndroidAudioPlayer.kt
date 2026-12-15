package com.yet1other.bit.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import com.yet1other.bit.domain.audio.AudioPlayer

/** MediaPlayer for one file. Losing audio focus (a call, another app) pauses it where it is. */
internal class AndroidAudioPlayer(context: Context) : AudioPlayer {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null

    override fun play(path: String, fromMs: Long): Boolean {
        stop()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change -> if (change < 0) pause() }
            .build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        val created = MediaPlayer()
        try {
            created.setAudioAttributes(attributes)
            created.setDataSource(path)
            created.prepare()
            created.seekTo(fromMs.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
            created.start()
        } catch (_: Exception) {
            created.release()
            audio.abandonAudioFocusRequest(request)
            return false
        }
        player = created
        focus = request
        return true
    }

    override fun pause() {
        runCatching { player?.takeIf { it.isPlaying }?.pause() }
    }

    override fun stop() {
        player?.release()
        player = null
        focus?.let(audio::abandonAudioFocusRequest)
        focus = null
    }

    override fun isPlaying(): Boolean = runCatching { player?.isPlaying == true }.getOrDefault(false)

    override fun positionMs(): Long = runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)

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
