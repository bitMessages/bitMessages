package com.yet1other.bit.notifications

import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.domain.wipe.WipeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * Notifies about new messages for as long as [this] graph lives (ADR-058): until the process ends or an emergency wipe
 * starts. Main thread, once per graph. [locked]: is the phone locked; false on iOS, where the system hides the text
 * itself. [newMessage] reads the label "New message" in the language of the phone, [voiceMessage] the text of a voice
 * note ("Voice message, 0:12", as the chat list shows it) for its length ("0:12"), [needsUpdate] the text of content
 * this build cannot open ("Update bitMessages to open this", as the chat list and the chat show it).
 */
fun AppGraph.notifyAboutMessages(
    presenter: MessageNotificationPresenter,
    locked: Flow<Boolean>,
    voiceMessage: suspend (length: String) -> String,
    needsUpdate: suspend () -> String,
    newMessage: suspend () -> String,
) {
    MessageNotifier(
        inputs = combine(
            chatRepository.chats(),
            notificationSettings.messages,
            notificationSettings.textOnLockScreen,
            chatOnScreen.chat,
            locked,
            MessageNotifier::Inputs,
        ),
        wipe = wipeService.state,
        presenter = presenter,
        newMessage = newMessage,
        voiceMessage = voiceMessage,
        needsUpdate = needsUpdate,
        scope = MainScope(),
    ).start()
}

/**
 * Decides which chats have a notification (ADR-058), from what the chat list says and nothing else: a duplicate or a
 * hidden message never reaches it.
 *
 * A chat has one while it has unread messages, is not muted and is not on screen. It alerts only when its unread count
 * rose while this runs, so old messages stay silent at launch, after unmuting and after switching Messages on; one that
 * is there already is redrawn silently when it no longer says the truth, and one the user swiped away stays away.
 *
 * All calls on one thread. The decision and the drawing are one step without a suspension, right after the wipe is
 * looked at, so nothing appears once the erasing has started.
 */
internal class MessageNotifier(
    private val inputs: Flow<Inputs>,
    private val wipe: StateFlow<WipeState>,
    private val presenter: MessageNotificationPresenter,
    private val newMessage: suspend () -> String,
    private val voiceMessage: suspend (length: String) -> String,
    private val needsUpdate: suspend () -> String,
    private val scope: CoroutineScope,
) {
    data class Inputs(
        val chats: List<ChatSummary>,
        val messagesOn: Boolean,
        val textOnLockScreen: Boolean,
        val onScreen: ChatId?,
        val locked: Boolean,
    )

    /** Unread messages of every chat, those that may not notify too. Null until the first look. */
    private var before: Map<ChatId, Int>? = null

    /** What this process drew last, as it would be redrawn (no alert). */
    private val drawn = HashMap<ChatId, MessageNotification>()

    fun start() {
        scope.launch {
            // Never again in this graph: after a failed wipe the keys may be gone and the data half there.
            wipe.first { it is WipeState.Erasing || it is WipeState.Failed }
            scope.cancel()
        }
        scope.launch {
            // The latest wins: when a chat is opened while this reads the label, the message in it is not announced.
            inputs.collectLatest { now ->
                val label = newMessage()
                val voices = now.voiceTexts()
                val shown = presenter.shown()
                if (wipe.value.mayNotify()) update(now, label, voices, shown)
            }
        }
    }

    /**
     * The text of each chat whose newest message has no text of its own: a voice note, or content this build cannot
     * open.
     */
    private suspend fun Inputs.voiceTexts(): Map<ChatId, String> =
        chats.filter { it.unread > 0 }
            .mapNotNull { chat ->
                val last = chat.lastMessage ?: return@mapNotNull null
                if (last.needsUpdate) chat.id to needsUpdate() else last.voice?.let { chat.id to voiceMessage(voiceLength(it)) }
            }
            .toMap()

    private fun update(now: Inputs, label: String, voices: Map<ChatId, String>, shown: Set<ChatId>) {
        val previous = before
        before = now.chats.associate { it.id to it.unread }

        val wanted = now.chats.filter { now.messagesOn && it.unread > 0 && !it.muted && it.id != now.onScreen }
        ((shown + drawn.keys) - wanted.mapTo(HashSet()) { it.id }).forEach { chat ->
            drawn.remove(chat)
            presenter.clear(chat)
        }
        for (chat in wanted) {
            val isNew = previous != null && chat.unread > (previous[chat.id] ?: 0)
            val notification = now.notification(chat, label, voices[chat.id])
            if (isNew || (chat.id in shown && notification != drawn[chat.id])) {
                drawn[chat.id] = notification
                presenter.show(notification.copy(alert = isNew))
            }
        }
    }

    private fun Inputs.notification(chat: ChatSummary, label: String, voice: String?): MessageNotification {
        // After your own answer the last message is yours, and what is still unread is not known here.
        val last = chat.lastMessage?.takeUnless { it.mine }
        return MessageNotification(
            chat = chat.id,
            name = notificationName(chat.peer?.name ?: PeerName(nickname = null, code = chat.peerCode)),
            text = (if (last?.voice != null || last?.needsUpdate == true) voice else last?.text)
                ?.takeIf { !locked || textOnLockScreen },
            label = label,
            textOnLockScreen = textOnLockScreen,
            unread = chat.unread,
            at = last?.at ?: chat.lastActivity,
            alert = false,
        )
    }

    /** [WipeState.Done] too: right after a wipe on iOS a new graph starts before the state goes back to Idle. */
    private fun WipeState.mayNotify() = when (this) {
        WipeState.Idle, is WipeState.Holding, is WipeState.CountingDown, WipeState.Done -> true
        is WipeState.Erasing, is WipeState.Failed -> false
    }
}

/**
 * "Alex #3F2A", and "3F2A" without a nickname, as in the chat list. The system takes one string, so the code cannot be an
 * element of its own (ADR-055 §2). The nickname is isolated instead (FSI, PDI): one that runs right to left does not move
 * the code. It cannot close the isolation itself, a [PeerName] has no direction controls.
 */
private fun notificationName(name: PeerName): String = name.nickname?.let { "\u2068$it\u2069 #${name.code}" } ?: name.code

/** "0:12": a voice note's length as the chat list shows it, whole seconds rounded up so a short note never reads 0:00. */
internal fun voiceLength(length: Duration): String {
    val seconds = (length.inWholeMilliseconds + 999) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
