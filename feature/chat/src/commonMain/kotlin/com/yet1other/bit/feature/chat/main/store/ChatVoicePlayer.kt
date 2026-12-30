package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.MessageVoice
import com.yet1other.bit.domain.chat.model.VoiceState
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Plays one voice note at a time for one chat's store, on the main thread. The note's circle shows Pause as soon as it
 * is tapped. A note longer than [FIRST_MS] twice over starts on a file of its first [FIRST_MS] ([ChatVoices.fileOf])
 * and moves to the whole note, decoded while that plays, at the same place shortly before the end of the first file: a
 * play that replaces the one before keeps the phone's audio, so music another app paused does not start in between. A
 * note still arriving is decoded again as soon as more parts came, and moved to the same way. The whole file of each of
 * the last [KEPT] notes played is kept while the chat is open, so a second play starts at once; it goes when more parts
 * replace it, when the note leaves the list, when [KEPT] others were played since and when the chat closes ([close]).
 * Every other file goes when the player has moved off it, when the note stops or when another one plays. The files live
 * in the drafts folder, which the emergency wipe empties.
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
    /**
     * A decoded file of [key] with [parts] of its parts, [ms] long. Not [whole]: only the first [FIRST_MS] of those
     * parts, to start on.
     */
    private class NoteFile(val key: MessageKey, val path: String, val parts: Int, val ms: Long, val whole: Boolean)

    private val player
        get() = voices.player

    private var job: Job? = null
    private var current: ChatStore.Playback? = null

    /** The file the player has. */
    private var file: NoteFile? = null

    /** The whole of the note with the parts that are here, decoded while [file] plays, waiting for the move. */
    private var next: NoteFile? = null

    /** The parts count a decode while playing failed for; not tried again until more come. */
    private var failedParts = -1

    /**
     * The newest whole file of each of the last [KEPT] notes played while the chat is open, played longest ago first.
     */
    private val kept = LinkedHashMap<MessageKey, NoteFile>()

    fun toggle(key: MessageKey) {
        val now = current
        if (now?.key == key && now.playing) {
            pause()
            return
        }
        val from = if (now?.key == key) now.positionMs else 0L
        job?.cancel()
        // Another note is tapped: the one that plays goes silent now, not when the new one is decoded.
        if (file?.key != key && player.isPlaying()) player.pause()
        // Pause shows at once; a note that cannot play takes it back with its label.
        set(ChatStore.Playback(key, from, playing = true))
        val tapped = TimeSource.Monotonic.markNow()
        job = scope.launch { play(key, from, tapped) }
    }

    /** Stops whatever plays or is paused and lets go of its files, except the whole files [kept] for the chat. */
    fun stop() {
        job?.cancel()
        job = null
        if (file != null || current != null) player.stop()
        dropNext()
        file?.let(::release)
        file = null
        set(null)
    }

    /** The chat closes: everything stops, and the files kept for it go. */
    fun close() {
        stop()
        kept.values.forEach { voices.deleteFile(it.path) }
        kept.clear()
    }

    /** The list changed: a note that is not among [keys], those that can be played, stops, and its kept file goes. */
    fun follow(keys: Set<MessageKey>) {
        val key = current?.key ?: file?.key
        if (key != null && key !in keys) stop()
        kept.keys.filter { it !in keys }.forEach { gone -> kept.remove(gone)?.let { voices.deleteFile(it.path) } }
    }

    private fun pause() {
        job?.cancel()
        job = null
        player.pause()
        // The player's place is this note's only when it has this note's file: a note tapped while another one played
        // keeps its own place until its file starts.
        current?.let { now ->
            val at = if (file?.key == now.key) player.positionMs() else now.positionMs
            set(now.copy(positionMs = at, playing = false))
        }
    }

    private suspend fun play(key: MessageKey, fromMs: Long, tapped: TimeMark) {
        dropNext()
        val voice = voiceOf(key) ?: return stop()
        if (voice.state == VoiceState.Broken) return refuse(ChatStore.Label.VoiceNotPlayable)
        val ready =
            listOfNotNull(file, kept[key]).firstOrNull {
                it.key == key && it.parts >= voice.partsHere && (it.whole || fromMs + MOVE_MS < it.ms)
            }
        ready?.takeIf { it.whole }?.let(::keep)
        val note =
            ready
                ?: decode(key, voice, first = fromMs == 0L && hereMs(voice) > 2 * FIRST_MS)
                ?: return refuse(labelFor(voice))
        // Paused at the end of what was here, and nothing came since: from the start.
        if (!start(note, if (note.whole && fromMs >= note.ms) 0L else fromMs)) return
        Log.d(TAG, "voice start: ${tapped.elapsedNow().inWholeMilliseconds} ms after the tap, ${describe(note, ready)}")
        onPlayed(key)
        while (true) {
            delay(TICK_MS)
            val playing = file ?: return stop()
            val behind = behind(key, playing)
            if (behind != null && player.isPlaying()) prepareNext(key, behind)
            // After the decode: where the note is now, or it played out meanwhile.
            if (player.isPlaying()) {
                val position = player.positionMs()
                val ahead = next
                if (ahead != null && playing.ms - position <= MOVE_MS) {
                    next = null
                    if (!start(ahead, position)) return
                } else {
                    set(ChatStore.Playback(key, position, playing = true))
                }
                continue
            }
            // It played to the end of what was here.
            if (behind == null) break
            // A file decoded ahead with fewer parts than are here now goes.
            val ahead = next?.takeIf { it.parts == behind.partsHere }
            if (ahead == null) dropNext()
            next = null
            val whole = ahead ?: decode(key, behind, first = false) ?: return refuse(labelFor(behind))
            if (!start(whole, playing.ms)) return
        }
        stop()
    }

    /**
     * The note as the list has it, when the file that plays is not all of it: only its first seconds, or fewer parts
     * than are here now (a broken note plays what was whole).
     */
    private fun behind(key: MessageKey, playing: NoteFile): MessageVoice? {
        val voice = voiceOf(key) ?: return null
        return when {
            !playing.whole -> voice
            voice.state != VoiceState.Broken && voice.partsHere > playing.parts -> voice
            else -> null
        }
    }

    /** How long the parts that are here last, as their share of the note. */
    private fun hereMs(voice: MessageVoice): Long =
        if (voice.parts <= 0) 0L else voice.duration.inWholeMilliseconds * voice.partsHere / voice.parts

    /** Plays [note] from [atMs]. The player lets go of the file it had when it opens this one, played or not. */
    private fun start(note: NoteFile, atMs: Long): Boolean {
        val old = file
        file = note
        val started = player.play(note.path, atMs)
        if (old != null && old.path != note.path) release(old)
        if (note.whole) keep(note)
        if (!started) {
            refuse(ChatStore.Label.VoiceNotPlayable)
            return false
        }
        set(ChatStore.Playback(note.key, atMs, playing = true))
        return true
    }

    /**
     * [note] is the newest whole file of its note and the note played last; the one it replaces goes, and so does the
     * file of the note played longest ago once more than [KEPT] are kept.
     */
    private fun keep(note: NoteFile) {
        val before = kept.remove(note.key)
        kept[note.key] = note
        if (before != null && before !== note && before.path != note.path) voices.deleteFile(before.path)
        while (kept.size > KEPT) {
            val oldest = kept.keys.first()
            kept.remove(oldest)?.let { if (it !== file) voices.deleteFile(it.path) }
        }
    }

    /** A file the player is off: it goes, unless it is kept for the chat. */
    private fun release(old: NoteFile) {
        if (kept[old.key] !== old) voices.deleteFile(old.path)
    }

    /** Decodes [voice]'s parts while the note plays, once for each count that came. */
    private suspend fun prepareNext(key: MessageKey, voice: MessageVoice) {
        if (next?.parts == voice.partsHere || failedParts == voice.partsHere) return
        dropNext()
        val decoded = decode(key, voice, first = false)
        if (decoded == null) failedParts = voice.partsHere else next = decoded
    }

    /** A new file with what is here of [key], or with its [first] seconds; null when nothing can be read or decoded. */
    private suspend fun decode(key: MessageKey, voice: MessageVoice, first: Boolean): NoteFile? {
        val bytes = content(key) ?: return null
        val lasts = voice.duration.inWholeMilliseconds
        val path = voices.fileOf(bytes, lasts, firstMs = if (first) FIRST_MS else null) ?: return null
        val fallback = if (first) minOf(FIRST_MS, lasts) else lasts
        return NoteFile(key, path, voice.partsHere, player.durationMs(path) ?: fallback, whole = !first)
    }

    private fun describe(note: NoteFile, ready: NoteFile?): String =
        when {
            ready != null -> "file kept"
            note.whole -> "whole note decoded"
            else -> "first seconds decoded"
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

    private fun set(playback: ChatStore.Playback?) {
        if (playback == current) return
        current = playback
        onChange(playback)
    }

    private companion object {
        const val TAG = "Chat"

        /** The bars and the position follow at this pace; each step maps the chat's list again. */
        const val TICK_MS = 200L

        /** Two steps: a step always falls in this last stretch before the end of the file that plays. */
        const val MOVE_MS = 2 * TICK_MS

        /** Notes whose whole file is kept: a decoded minute is about 2 MB on the disk. */
        const val KEPT = 3

        /** What a long note starts on while the rest is decoded. */
        const val FIRST_MS = 3_000L
    }
}
