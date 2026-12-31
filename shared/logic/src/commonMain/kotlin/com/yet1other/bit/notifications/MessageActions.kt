package com.yet1other.bit.notifications

import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.chat.UnsentTexts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the notifications hear about an action ([MessageNotifier]). */
internal interface AnsweredNotifications {
    /** A reply is stored in [chat]. */
    fun sent(chat: ChatId)

    /**
     * A reply to [chat] was not sent. [kept]: its text is in the composer. Returns when the notification says so, or
     * after a while.
     */
    suspend fun notSent(chat: ChatId, kept: Boolean)

    /** Nothing changed: the notification of [chat] has to stand as it was. Returns when it does, or after a while. */
    suspend fun drawAgain(chat: ChatId)

    /** The app over the database ends: the notifications go, and none comes any more. */
    fun end()
}

/**
 * "Reply" and "Mark as read" of a message notification (ADR-058), the same on both platforms. Each names the message
 * the notification showed: what came after it stays unread. During a wipe, its hold and its countdown, and for a chat
 * that is gone or whose peer is blocked, or a group you are not in any more, nothing is sent and nothing is stored.
 *
 * Main thread. `done` runs once, when everything is stored and what the user has to know is drawn: the system may stop
 * the app right after it.
 */
class MessageActions
internal constructor(
    private val chats: ChatRepository,
    private val history: ChatHistoryRepository,
    private val unsent: UnsentTexts,
    private val wipe: StateFlow<WipeState>,
    private val notifications: AnsweredNotifications,
    private val scope: CoroutineScope,
) {
    fun markRead(chat: ChatId, upTo: MessageKey, done: () -> Unit) = act(chat, done) { read(chat, upTo) }

    /**
     * [text] is sent whole or not at all; one that is not goes to the composer of [chat]. [lost]: the database was
     * found damaged and is closed. The notifications of this app end with it, so the platform says "Not sent" itself,
     * as when there is no app.
     */
    fun reply(chat: ChatId, upTo: MessageKey, text: String, lost: suspend () -> Unit, done: () -> Unit) {
        var stored = false
        act(chat, done, closed = { if (!stored) lost() }) {
            val result =
                try {
                    chats.sendText(chat, text)
                } catch (_: NotStoredException) {
                    null
                }
            when (result) {
                // OutOfArea is in the chat too, as not sent; only the Live area gives it, which has no notification.
                SendResult.Committed,
                SendResult.OutOfArea -> {
                    stored = true
                    notifications.sent(chat)
                    read(chat, upTo)
                }
                // Deleted meanwhile: its notification goes with it.
                SendResult.NoSuchChat -> notifications.drawAgain(chat)
                // Empty, too long, or no room on the phone.
                SendResult.Invalid,
                SendResult.NotAllowed,
                null -> notifications.notSent(chat, kept = text.isNotBlank() && unsent.add(chat, text))
            }
        }
    }

    /**
     * The phone stayed locked: nothing is sent or stored, not even in the composer, and the notification says so for a
     * [reply].
     */
    fun refuseLocked(chat: ChatId, reply: Boolean, done: () -> Unit) {
        scope.launch {
            try {
                if (reply) notifications.notSent(chat, kept = false) else notifications.drawAgain(chat)
            } finally {
                done()
            }
        }
    }

    /**
     * The database is damaged, so there is no app that could answer or show a chat. An action that comes now has nobody
     * who stores it.
     */
    fun end() = notifications.end()

    private suspend fun read(chat: ChatId, upTo: MessageKey) =
        storing(onNotStored = { notifications.drawAgain(chat) }) { history.markRead(chat, upTo) }

    /**
     * A sealed database ends every call with a cancellation, though nobody cancelled this job. A wipe seals it too, and
     * says nothing: only a damaged one is [closed] while no wipe runs.
     */
    private fun act(chat: ChatId, done: () -> Unit, closed: suspend () -> Unit = {}, action: suspend () -> Unit) {
        scope.launch {
            try {
                if (mayAct(chat)) action() else notifications.drawAgain(chat)
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (wipe.value is WipeState.Idle) closed()
            } finally {
                done()
            }
        }
    }

    private suspend fun mayAct(chat: ChatId): Boolean {
        val header =
            try {
                chats.chat(chat).first()
            } catch (_: NotStoredException) {
                null
            }
        // Looked at last, right before the action.
        val mayWrite =
            header?.group?.let { it.membership == GroupMembership.Member } ?: (header?.peer?.blocked == false)
        return mayWrite && wipe.value.isQuiet
    }

    /** [WipeState.Done] too: right after a wipe on iOS a new graph starts before the state goes back to Idle. */
    private val WipeState.isQuiet
        get() = this is WipeState.Idle || this is WipeState.Done
}
