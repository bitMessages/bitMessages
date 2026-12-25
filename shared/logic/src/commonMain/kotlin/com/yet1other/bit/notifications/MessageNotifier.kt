package com.yet1other.bit.notifications

import com.arkivanov.essenty.lifecycle.Lifecycle
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.domain.wipe.WipeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * Notifies about new messages for as long as [this] graph lives (ADR-058): until the process ends or an emergency wipe
 * starts. Main thread, once per graph. [inFront]: is the app in front of the user, on any screen of it; it outlives the
 * graph, because a wipe on iOS makes a new one in the same process. [locked]: is the phone locked; false on iOS, where
 * the system hides the text itself. [newMessage] reads the label "New message" in the language of the phone,
 * [voiceMessage] the text of a voice note ("Voice message, 0:12", as the chat list shows it) for its length ("0:12"),
 * [needsUpdate] the text of content this build cannot open ("Update bitMessages to open this", as the chat list and the
 * chat show it), [photoMessage] the text of a photo ("Photo", or "Photo · Water point") for its caption,
 * [fileMessage] that of a file ("trail-map.pdf", or "trail-map.pdf · Water point") for its name and caption.
 */
fun AppGraph.notifyAboutMessages(
    presenter: MessageNotificationPresenter,
    inFront: StateFlow<Boolean>,
    locked: Flow<Boolean>,
    voiceMessage: suspend (length: String) -> String,
    needsUpdate: suspend () -> String,
    photoMessage: suspend (caption: String) -> String,
    fileMessage: suspend (name: String, caption: String) -> String,
    newMessage: suspend () -> String,
) {
    MessageNotifier(
        inputs = combine(
            chatRepository.chats(),
            notificationSettings.messages,
            notificationSettings.textOnLockScreen,
            inFront,
            locked,
            MessageNotifier::Inputs,
        ),
        wipe = wipeService.state,
        presenter = presenter,
        newMessage = newMessage,
        voiceMessage = voiceMessage,
        needsUpdate = needsUpdate,
        photoMessage = photoMessage,
        fileMessage = fileMessage,
        scope = MainScope(),
    ).start()
}

/**
 * Is the app in front, for the life of an app whose own lifecycle this is (iOS). Paused counts: the app is still there
 * under Notification Center, Control Center or a system question. Main thread.
 */
fun Lifecycle.inFront(): StateFlow<Boolean> {
    val inFront = MutableStateFlow(state >= Lifecycle.State.STARTED)
    subscribe(
        object : Lifecycle.Callbacks {
            override fun onStart() {
                inFront.value = true
            }

            override fun onStop() {
                inFront.value = false
            }
        },
    )
    return inFront.asStateFlow()
}

/**
 * Decides which chats have a notification (ADR-058), from what the chat list says and nothing else: a duplicate or a
 * hidden message never reaches it.
 *
 * A chat gets one when its unread count rises while the app is not in front, and keeps it while it has unread messages
 * and is not muted. So old messages stay silent at launch, after unmuting and after switching Messages on, and what came
 * while the app was in front stays silent for good. One that is there already is redrawn silently when it no longer says
 * the truth, in front too, and one the user swiped away stays away.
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
    private val photoMessage: suspend (caption: String) -> String,
    private val fileMessage: suspend (name: String, caption: String) -> String,
    private val scope: CoroutineScope,
) {
    data class Inputs(
        val chats: List<ChatSummary>,
        val messagesOn: Boolean,
        val textOnLockScreen: Boolean,
        val inFront: Boolean,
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
            // The latest wins: when the app is opened while this reads the label, the message is not announced.
            inputs.collectLatest { now ->
                // Before anything suspends: the app may leave the front meanwhile, and these must not count as new then.
                if (now.inFront) before = now.unread()
                val label = newMessage()
                val media = now.mediaTexts()
                val shown = presenter.shown()
                if (wipe.value.mayNotify()) update(now, label, media, shown)
            }
        }
    }

    /**
     * The text of each chat whose newest message is not only its text: a voice note, a photo, a file, or content this build cannot
     * open.
     */
    private suspend fun Inputs.mediaTexts(): Map<ChatId, String> =
        chats.filter { it.unread > 0 }
            .mapNotNull { chat ->
                val last = chat.lastMessage ?: return@mapNotNull null
                val voice = last.voice
                val file = last.file
                when {
                    last.needsUpdate -> chat.id to needsUpdate()
                    last.photo -> chat.id to photoMessage(last.text)
                    file != null -> chat.id to fileMessage(file, last.text)
                    voice != null -> chat.id to voiceMessage(voiceLength(voice))
                    else -> null
                }
            }
            .toMap()

    private fun update(now: Inputs, label: String, media: Map<ChatId, String>, shown: Set<ChatId>) {
        val previous = before
        before = now.unread()

        val wanted = now.chats.filter { now.messagesOn && it.unread > 0 && !it.muted }
        ((shown + drawn.keys) - wanted.mapTo(HashSet()) { it.id }).forEach { chat ->
            drawn.remove(chat)
            presenter.clear(chat)
        }
        for (chat in wanted) {
            val isNew = !now.inFront && previous != null && chat.unread > (previous[chat.id] ?: 0)
            val notification = now.notification(chat, label, media[chat.id])
            if (isNew || (chat.id in shown && notification != drawn[chat.id])) {
                drawn[chat.id] = notification
                presenter.show(notification.copy(alert = isNew))
            }
        }
    }

    private fun Inputs.unread(): Map<ChatId, Int> = chats.associate { it.id to it.unread }

    private fun Inputs.notification(chat: ChatSummary, label: String, media: String?): MessageNotification {
        // After your own answer the last message is yours, and what is still unread is not known here.
        val last = chat.lastMessage?.takeUnless { it.mine }
        return MessageNotification(
            chat = chat.id,
            name = notificationName(chat.peer?.name ?: PeerName(nickname = null, code = chat.peerCode)),
            text = last?.let { media ?: it.text }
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
