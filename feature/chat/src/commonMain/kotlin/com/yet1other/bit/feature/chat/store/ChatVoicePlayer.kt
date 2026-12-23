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
 * folder ([ChatVoices.fileOf]) when it is played. While a note still arriving plays, it is decoded again as soon as more
 * parts came, and the player moves to that file at the same place shortly before the end of the one it plays: a play
 * that replaces the one before keeps the phone's audio, so music another app paused does not start in between. A file
 * goes when the player has moved off it, when the note stops or when another one plays.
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
    /** A decoded file of [key] with [parts] of its parts, [ms] long. */
    private class NoteFile(val key: MessageKey, val path: String, val parts: Int, val ms: Long)

    private val player get() = voices.player
    private var job: Job? = null
    private var current: ChatStore.Playback? = null

    /** The file the player has. */
    private var file: NoteFile? = null

    /** A file with more parts, decoded while [file] plays, waiting for the move. */
    private var next: NoteFile? = null

    /** The parts count a decode while playing failed for; not tried again until more come. */
    private var failedParts = -1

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

    /** Stops whatever plays or is paused and lets go of its files. */
    fun stop() {
        job?.cancel()
        job = null
        if (file != null || current != null) player.stop()
        dropFiles()
        set(null)
    }

    /** The list changed: a note that is no longer in it stops. */
    fun follow(keys: Set<MessageKey>) {
        val key = current?.key ?: file?.key ?: return
        if (key !in keys) stop()
    }

    private fun pause() {
        job?.cancel()
        job = null
        player.pause()
        current?.let { set(it.copy(positionMs = player.positionMs(), playing = false)) }
    }

    private suspend fun play(key: MessageKey, fromMs: Long) {
        dropNext()
        val voice = voiceOf(key) ?: return stop()
        if (voice.state == VoiceState.Broken) return refuse(ChatStore.Label.VoiceNotPlayable)
        val here = file
        val note = if (here == null || here.key != key || here.parts < voice.partsHere) {
            decode(key, voice) ?: return refuse(labelFor(voice))
        } else {
            here
        }
        // Paused at the end of what was here, and nothing came since: from the start.
        if (!start(note, if (fromMs >= note.ms) 0L else fromMs)) return
        onPlayed(key)
        while (true) {
            delay(TICK_MS)
            val playing = file ?: return stop()
            val more = voiceOf(key)?.takeIf { it.state != VoiceState.Broken && it.partsHere > playing.parts }
            if (more != null && player.isPlaying()) prepareNext(key, more)
            // After the decode: where the note is now, or it played out meanwhile.
            if (player.isPlaying()) {
                val position = player.positionMs()
                val ready = next
                if (ready != null && playing.ms - position <= MOVE_MS) {
                    next = null
                    if (!start(ready, position)) return
                } else {
                    set(ChatStore.Playback(key, position, playing = true))
                }
                continue
            }
            // It played to the end of what was here.
            if (more == null) break
            // A file decoded ahead with fewer parts than are here now goes.
            val ahead = next?.takeIf { it.parts == more.partsHere }
            if (ahead == null) dropNext()
            next = null
            val ready = ahead ?: decode(key, more) ?: return refuse(labelFor(more))
            if (!start(ready, playing.ms)) return
        }
        stop()
    }

    /** Plays [note] from [atMs]. The player lets go of the file it had when it opens this one, played or not. */
    private fun start(note: NoteFile, atMs: Long): Boolean {
        val old = file
        file = note
        val started = player.play(note.path, atMs)
        if (old != null && old.path != note.path) voices.deleteFile(old.path)
        if (!started) {
            refuse(ChatStore.Label.VoiceNotPlayable)
            return false
        }
        set(ChatStore.Playback(note.key, atMs, playing = true))
        return true
    }

    /** Decodes [voice]'s parts while the note plays, once for each count that came. */
    private suspend fun prepareNext(key: MessageKey, voice: MessageVoice) {
        if (next?.parts == voice.partsHere || failedParts == voice.partsHere) return
        dropNext()
        val decoded = decode(key, voice)
        if (decoded == null) failedParts = voice.partsHere else next = decoded
    }

    /** A new file with what is here of [key]; null when nothing can be read or decoded. */
    private suspend fun decode(key: MessageKey, voice: MessageVoice): NoteFile? {
        val bytes = content(key) ?: return null
        val path = voices.fileOf(bytes, voice.duration.inWholeMilliseconds) ?: return null
        return NoteFile(key, path, voice.partsHere, player.durationMs(path) ?: voice.duration.inWholeMilliseconds)
    }

    private fun labelFor(voice: MessageVoice): ChatStore.Label =
        if (voice.partsHere == 0) ChatStore.Label.VoiceNotHereYet else ChatStore.Label.VoiceNotPlayable

    private fun refuse(label: ChatStore.Label) {
        stop()
        onRefused(label)
    }

    private fun dropNext() {
        next?.let { voices.deleteFile(it.path) }
        next = null
        failedParts = -1
    }

    private fun dropFiles() {
        dropNext()
        file?.let { voices.deleteFile(it.path) }
        file = null
    }

    private fun set(playback: ChatStore.Playback?) {
        if (playback == current) return
        current = playback
        onChange(playback)
    }

    private companion object {
        /** The bars and the position follow at this pace; each step maps the chat's list again. */
        const val TICK_MS = 200L

        /** Two steps: a step always falls in this last stretch before the end of the file that plays. */
        const val MOVE_MS = 2 * TICK_MS
    }
}
