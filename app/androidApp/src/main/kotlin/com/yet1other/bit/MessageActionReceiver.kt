package com.yet1other.bit

import android.app.KeyguardManager
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.feature.root.link.AppLink

/**
 * "Reply" and "Mark as read" of a message notification (ADR-058), also in a process that starts for it. Not exported: only our
 * own pending intents reach it. A locked phone answers nothing: from API 31 the system asks to unlock it first, before that
 * SystemUI does so for a reply.
 */
internal class MessageActionReceiver : BroadcastReceiver() {
    private val main = Handler(Looper.getMainLooper())

    override fun onReceive(context: Context, intent: Intent) {
        val chat = (intent.dataString?.let(AppLink::parse) as? AppLink.Chat)?.id ?: return
        val upTo = intent.getStringExtra(UP_TO)?.let(::MessageKey) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(TEXT)?.toString().orEmpty()
        val done = answerInTime(goAsync())
        whenUnlocked(context.getSystemService(KeyguardManager::class.java), WAIT_FOR_UNLOCK_MS, refused = done) {
            val app = context.applicationContext as BitMessageApplication
            // Before the graph, as at every start without an activity.
            app.meshService.radioState.startedBySystem()
            // Without a graph (a wipe that did not finish) there is nothing to act on.
            val actions = if (app.start is AppStart.Ready) app.messageActions else null
            when {
                actions == null -> done()
                intent.action == REPLY -> actions.reply(chat, upTo, text, done)
                intent.action == MARK_READ -> actions.markRead(chat, upTo, done)
                else -> done()
            }
            // In a process that starts for this, the mesh has to take the reply or the receipt out. Runs already: changes nothing.
            if (actions != null) app.meshService.startFromSystem(done = {})
        }
    }

    /**
     * Asks whether a PIN or a finger is due, not whether the lock screen is in front: it still is after the unlock. The system sends
     * the action in the middle of the unlock it asked for, when the phone still counts as locked, so this waits a moment for it.
     */
    private fun whenUnlocked(keyguard: KeyguardManager, leftMs: Long, refused: () -> Unit, action: () -> Unit) {
        when {
            !keyguard.isDeviceLocked -> action()
            leftMs <= 0 -> refused()
            else -> main.postDelayed({ whenUnlocked(keyguard, leftMs - STEP_MS, refused, action) }, STEP_MS)
        }
    }

    /** The system ends a process whose receiver takes 10 s. The work goes on after the answer, in what time the process has. */
    private fun answerInTime(result: PendingResult): () -> Unit {
        var answered = false
        val answer = {
            if (!answered) {
                answered = true
                result.finish()
            }
        }
        main.postDelayed(answer, ANSWER_MS)
        return answer
    }

    companion object {
        /** Where the system puts the typed text. */
        const val TEXT = "text"

        private const val REPLY = "com.yet1other.bit.action.REPLY"
        private const val MARK_READ = "com.yet1other.bit.action.MARK_READ"
        private const val UP_TO = "upTo"
        private const val ANSWER_MS = 8_000L
        private const val WAIT_FOR_UNLOCK_MS = 2_000L
        private const val STEP_MS = 100L

        fun reply(context: Context, chat: ChatId, upTo: MessageKey): Intent = intent(context, REPLY, chat, upTo)

        fun markRead(context: Context, chat: ChatId, upTo: MessageKey): Intent = intent(context, MARK_READ, chat, upTo)

        /** By class name. The link makes the intents of two chats different ones. */
        private fun intent(context: Context, action: String, chat: ChatId, upTo: MessageKey): Intent =
            Intent(action, Uri.parse(AppLink.Chat(chat).url), context, MessageActionReceiver::class.java).putExtra(UP_TO, upTo.value)
    }
}
