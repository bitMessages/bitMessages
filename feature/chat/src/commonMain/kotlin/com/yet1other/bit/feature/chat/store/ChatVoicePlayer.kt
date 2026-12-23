package com.yet1other.bit.feature.chat.store

import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.MessageVoice
import com.yet1other.bit.domain.chat.VoiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Plays one voice note at a time for one chat's store, on the main thread. A note is decoded into a file of the drafts
 * folder ([ChatVoices.fileOf]) when it is played; a note still arriving is decoded again at the end of what was here,
 * when more parts came meanwhile, and plays on from there. The file goes when the note stops or another one plays.
 */
internal class ChatVoicePlayer(
    private val voices: ChatVoices,
    private val scope: CoroutineScope,
    /** What can be played of a note now ([com.yet1other.bit.domain.chat.ChatRepository.voiceContent]). */
    private val content: suspend (MessageKey) -> ByteArray?,
    /** The note as the list has it now; null when the message is gone or is no voice note. */
    private val voiceOf: (MessageKey) -> MessageVoice?,
    private val onChange: (ChatStore.Playback?) -> Unit,
    private val onPlayed: (MessageKey) -> Unit,
    private val onRefused: (ChatStore.Label) -> Unit,
) {
    private val player get() = voices.player
    private var job: Job? = null
    private var current: ChatStore.Playback? = null

    private var file: String? = null
    private var fileKey: MessageKey? = null
    private var fileParts = 0
    private var fileMs = 0L

    fun toggle(key: MessageKey) {
        val now = current
        if (now?.key == key && now.playing) {
            pause()
            return
        }
        val from = if (now?.key == key) now.positionMs else 0L
        job?.cancel()
        job = scope.launch { play(key, from) }
    }

    /** Stops whatever plays or is paused and lets go of its file. */
    fun stop() {
        job?.cancel()
        job = null
        if (file != null || current != null) player.stop()
        dropFile()
        set(null)
    }

    /** The list changed: a note that is no longer in it stops. */
    fun follow(keys: Set<MessageKey>) {
        val key = current?.key ?: fileKey ?: return
        if (key !in keys) stop()
    }

    private fun pause() {
        job?.cancel()
        job = null
        player.pause()
        current?.let { set(it.copy(positionMs = player.positionMs(), playing = false)) }
    }

    private suspend fun play(key: MessageKey, fromMs: Long) {
        val voice = voiceOf(key) ?: return stop()
        if (voice.state == VoiceState.Broken) return refuse(ChatStore.Label.VoiceNotPlayable)
        if (fileKey != key || fileParts < voice.partsHere) {
            if (!prepare(key, voice)) return
        }
        // Paused at the end of what was here, and nothing came since: from the start.
        var at = if (fromMs >= fileMs) 0L else fromMs
        if (!start(key, at)) return
        onPlayed(key)
        while (true) {
            delay(TICK_MS)
            if (player.isPlaying()) {
                set(ChatStore.Playback(key, player.positionMs(), playing = true))
                continue
            }
            val more = voiceOf(key)
            if (more == null || more.state == VoiceState.Broken || more.partsHere <= fileParts) break
            at = fileMs
            if (!prepare(key, more) || !start(key, at)) return
        }
        stop()
    }

    private fun start(key: MessageKey, atMs: Long): Boolean {
        val path = file ?: return false
        if (!player.play(path, atMs)) {
            refuse(ChatStore.Label.VoiceNotPlayable)
            return false
        }
        set(ChatStore.Playback(key, atMs, playing = true))
        return true
    }

    /** Decodes what is here of [key] into a new file; the old one goes. */
    private suspend fun prepare(key: MessageKey, voice: MessageVoice): Boolean {
        val bytes = content(key)
        if (bytes == null) {
            refuse(if (voice.partsHere == 0) ChatStore.Label.VoiceNotHereYet else ChatStore.Label.VoiceNotPlayable)
            return false
        }
        val path = voices.fileOf(bytes, voice.duration.inWholeMilliseconds)
        if (path == null) {
            refuse(ChatStore.Label.VoiceNotPlayable)
            return false
        }
        // The player lets go of the old file before it is deleted.
        player.stop()
        dropFile()
        file = path
        fileKey = key
        fileParts = voice.partsHere
        fileMs = player.durationMs(path) ?: voice.duration.inWholeMilliseconds
        return true
    }

    private fun refuse(label: ChatStore.Label) {
        stop()
        onRefused(label)
    }

    private fun dropFile() {
        file?.let(voices::deleteFile)
        file = null
        fileKey = null
        fileParts = 0
        fileMs = 0L
    }

    private fun set(playback: ChatStore.Playback?) {
        if (playback == current) return
        current = playback
        onChange(playback)
    }

    private companion object {
        /** The bars and the position follow at this pace; each step maps the chat's list again. */
        const val TICK_MS = 200L
    }
}
