package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.audio.VoiceNoteFiles
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.storage.NotStoredException
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Owns a recorded note once Send is pressed, as [ChatSender] owns a text: the chat may close at once, and the note
 * still goes. The draft is deleted when it is sent or could not be. Also keeps which notes were played since the app
 * started, so the unplayed dot does not come back when the chat opens again, and makes the files the chat's [player]
 * plays. Lives for the app process, on the main thread.
 */
@SingleIn(AppScope::class)
@Inject
internal class ChatVoices(
    private val chats: ChatRepository,
    /** One for the app: the recorder's review and the chat's notes take turns. */
    val player: AudioPlayer,
    private val notes: VoiceNoteFiles,
    private val drafts: VoiceDrafts,
    dispatchers: AppDispatchers,
) {
    /** Lazy: the graph is built where there may be no main thread yet (host tests of the launch). */
    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main.immediate) }

    private val played = HashSet<MessageKey>()

    fun played(key: MessageKey): Boolean = key in played

    fun markPlayed(key: MessageKey) {
        played += key
    }

    /**
     * The note is stored once [after] has ended. Null: the draft did not encode or the note was not stored. Never logs
     * the draft's path.
     */
    fun send(chat: ChatId, draft: String, replyTo: MessageKey?, after: Job): Deferred<SendResult?> = scope.async {
        try {
            val voice = notes.encode(draft)
            if (voice == null) {
                Log.w(TAG, "voice note did not encode")
                null
            } else {
                after.join()
                chats.sendVoice(chat, voice, replyTo)
            }
        } catch (_: NotStoredException) {
            Log.w(TAG, "voice note not stored")
            null
        } finally {
            drafts.delete(draft)
        }
    }

    /**
     * A new file in the drafts folder with what can be played of a note, for [player]; null when nothing decodes. The
     * caller deletes it with [deleteFile]; one left by a kill goes with the drafts at the next start. [durationMs]: the
     * length the note's message gives; content longer than that does not decode. With [firstMs], only the note's first
     * [firstMs] go to the file.
     */
    suspend fun fileOf(content: ByteArray, durationMs: Long, firstMs: Long? = null): String? {
        val path = drafts.newPath()
        val written =
            try {
                notes.decode(content, path, durationMs, firstMs)
            } catch (e: CancellationException) {
                drafts.delete(path)
                throw e
            }
        if (!written) drafts.delete(path)
        return path.takeIf { written }
    }

    fun deleteFile(path: String) = drafts.delete(path)

    /** A recorded note that will not be sent. */
    fun discard(draft: String) = drafts.delete(draft)

    private companion object {
        const val TAG = "Chat"
    }
}
