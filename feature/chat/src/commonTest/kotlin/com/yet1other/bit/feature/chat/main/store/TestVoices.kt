package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.audio.VoiceNoteFiles
import com.yet1other.bit.domain.chat.ChatRepository
import kotlinx.coroutines.CompletableDeferred

/** Voice notes for tests of the chat: drafts encode to [encoded], content decodes to a file of [decodedMs]. */
internal class TestVoiceNotes(
    var encoded: EncodedVoice? =
        EncodedVoice(content = byteArrayOf(1, 2, 3), durationMs = 4_000, waveform = listOf(0, 127, 255)),
    var decodes: Boolean = true,
) : VoiceNoteFiles {
    val decoded = ArrayList<ByteArray>()
    val decodedFor = ArrayList<Long>()

    /** The firstMs of each decode: null for a whole note. */
    val decodedFirst = ArrayList<Long?>()

    /** When set, a decode waits for it, as a slow one would. */
    var decodeGate: CompletableDeferred<Unit>? = null

    override suspend fun encode(draft: String): EncodedVoice? = encoded

    override suspend fun decode(content: ByteArray, target: String, durationMs: Long, firstMs: Long?): Boolean {
        decodeGate?.await()
        decoded += content
        decodedFor += durationMs
        decodedFirst += firstMs
        return decodes
    }
}

internal class TestVoiceDrafts : VoiceDrafts {
    private var next = 0
    val deleted = ArrayList<String>()

    override fun newPath(): String = "draft-${next++}"

    override fun delete(path: String) {
        deleted += path
    }

    override fun clean() = Unit
}

/** Plays until [finish]; its position moves only when a test sets [position]. */
internal class TestAudioPlayer(var length: Long? = 4_000) : AudioPlayer {
    var playing: String? = null
    var from = -1L
    var position = 0L
    var playable = true
    val started = ArrayList<String>()

    /** Stops and pauses: each gives the phone's audio back. */
    var lettings = 0

    override fun play(path: String, fromMs: Long): Boolean {
        if (!playable) return false
        playing = path
        from = fromMs
        position = fromMs
        started += path
        return true
    }

    override fun pause() {
        playing = null
        lettings++
    }

    override fun stop() {
        playing = null
        lettings++
    }

    override fun isPlaying(): Boolean = playing != null

    override fun positionMs(): Long = position

    override fun durationMs(path: String): Long? = length

    fun finish() {
        position = length ?: position
        playing = null
    }
}

internal fun testChatVoices(
    chats: ChatRepository,
    player: AudioPlayer = TestAudioPlayer(),
    notes: VoiceNoteFiles = TestVoiceNotes(),
    drafts: VoiceDrafts = TestVoiceDrafts(),
): ChatVoices = ChatVoices(chats, player, notes, drafts, AppDispatchers())
