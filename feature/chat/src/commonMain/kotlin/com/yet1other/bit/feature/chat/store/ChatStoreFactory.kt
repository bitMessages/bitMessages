package com.yet1other.bit.feature.chat.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.DeleteMessagesResult
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import com.yet1other.bit.domain.outbox.OutboxRepository
import com.yet1other.bit.domain.outbox.SendAgainResult
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

@Inject
internal class ChatStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
    private val drafts: ChatDrafts,
    private val sender: ChatSender,
    private val voices: ChatVoices,
    private val clearer: ChatClearer,
    private val opener: ChatOpener,
    private val outbox: OutboxRepository,
) {
    fun create(chat: ChatId): ChatStore =
        object : ChatStore, Store<ChatStore.Intent, ChatStore.State, ChatStore.Label> by storeFactory.create(
            name = "ChatStore",
            initialState = ChatStore.State(text = drafts[chat]),
            bootstrapper = SimpleBootstrapper(ChatStore.Action.Observe),
            executorFactory = { ExecutorImpl(chat) },
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl(private val chat: ChatId) :
        CoroutineExecutor<ChatStore.Intent, ChatStore.Action, ChatStore.State, ChatStore.Msg, ChatStore.Label>() {

        private var visible = false

        /** A wave went and the list does not show it yet: a second tap must not send another. */
        private var greeted = false

        /**
         * Here and not at the callers: every way into a chat makes this store (a row, search, a profile, a link, a
         * notification, a restored screen). What the user sends waits for it, the composer does not.
         */
        private val opening = opener.open(chat)

        /**
         * Composer changes for messaging, one call at a time and only the newest waiting: a coroutine per keystroke
         * could run a stop after the start that followed it.
         */
        private val typingChanges = Channel<Boolean>(Channel.CONFLATED)

        private val voicePlayer = ChatVoicePlayer(
            voices = voices,
            scope = scope,
            content = { key -> chats.voiceContent(chat, key) },
            voiceOf = { key -> state().messages.firstOrNull { it.key == key }?.voice },
            onChange = { dispatch(ChatStore.Msg.PlaybackChanged(it)) },
            onPlayed = { key ->
                voices.markPlayed(key)
                dispatch(ChatStore.Msg.Played(setOf(key)))
            },
            onRefused = ::publish,
        )

        override fun executeAction(action: ChatStore.Action) {
            when (action) {
                ChatStore.Action.Observe -> {
                    sender.sending(chat)?.let(::follow)
                    scope.launch { chats.chat(chat).collect { dispatch(ChatStore.Msg.HeaderLoaded(it)) } }
                    scope.launch { for (typing in typingChanges) silently("typing") { chats.setTyping(chat, typing) } }
                    scope.launch {
                        chats.entries(chat).collect {
                            dispatch(ChatStore.Msg.EntriesLoaded(it))
                            if (it.isNotEmpty()) greeted = false
                            followVoices()
                            markRead()
                        }
                    }
                }
            }
        }

        override fun executeIntent(intent: ChatStore.Intent) {
            when (intent) {
                is ChatStore.Intent.ChangeText -> changeText(intent.text)
                ChatStore.Intent.Send -> send()
                ChatStore.Intent.Greet -> greet()
                is ChatStore.Intent.ToggleSelection ->
                    if (state().messages.any { it.key == intent.key }) dispatch(ChatStore.Msg.SelectionToggled(intent.key))
                ChatStore.Intent.ClearSelection -> dispatch(ChatStore.Msg.SelectionCleared)
                ChatStore.Intent.OpenSearch -> {
                    dispatch(ChatStore.Msg.SelectionCleared)
                    if (state().search == null) dispatch(ChatStore.Msg.SearchChanged(ChatStore.Search()))
                }
                is ChatStore.Intent.ChangeQuery -> changeQuery(intent.query)
                ChatStore.Intent.SearchOlder -> stepSearch(-1)
                ChatStore.Intent.SearchNewer -> stepSearch(+1)
                ChatStore.Intent.CloseSearch -> dispatch(ChatStore.Msg.SearchChanged(null))
                is ChatStore.Intent.StartReply ->
                    if (state().messages.any { it.key == intent.key && !it.notSent }) dispatch(ChatStore.Msg.ReplyChanged(intent.key))
                ChatStore.Intent.CancelReply -> dispatch(ChatStore.Msg.ReplyChanged(null))
                is ChatStore.Intent.ShowOriginal ->
                    if (state().messages.any { it.key == intent.key }) dispatch(ChatStore.Msg.OriginalShown(intent.key))
                is ChatStore.Intent.ToggleReaction -> toggleReaction(intent.key, intent.emoji)
                is ChatStore.Intent.Delete -> delete(intent.keys, intent.forEveryone)
                is ChatStore.Intent.SendAgain -> sendAgain(intent.key)
                ChatStore.Intent.ClearHistory -> {
                    val can = state().can
                    if (can?.canDelete == true && can.canDeleteMessages) clearHistory()
                }
                is ChatStore.Intent.SetMuted ->
                    if (state().can?.canMute == true) scope.launch { saving { chats.setMuted(setOf(chat), intent.on) } }
                is ChatStore.Intent.MessagePrivately -> scope.launch {
                    // Null: the keys cannot be read, the peer is you, or the new chat could not be stored.
                    var private: ChatId? = null
                    silently("private chat") { private = chats.privateChat(intent.peer) }
                    publish(private?.let(ChatStore.Label::OpenChat) ?: ChatStore.Label.NoPrivateChat)
                }
                is ChatStore.Intent.Visible -> {
                    visible = intent.visible
                    if (visible) markRead() else typingChanges.trySend(false)
                }
                is ChatStore.Intent.SendVoice -> sendVoice(intent.draft)
                is ChatStore.Intent.ToggleVoice ->
                    if (state().messages.any { it.key == intent.key && it.voice != null }) voicePlayer.toggle(intent.key)
                ChatStore.Intent.StopVoice -> voicePlayer.stop()
            }
        }

        override fun dispose() {
            voicePlayer.close()
            super.dispose()
        }

        /** A note that left the list stops; notes played in an earlier visit of the chat show as played. */
        private fun followVoices() {
            val messages = state().messages
            voicePlayer.follow(messages.mapTo(HashSet()) { it.key })
            val played = messages.filter { it.voice != null && it.key !in state().played && voices.played(it.key) }
            if (played.isNotEmpty()) dispatch(ChatStore.Msg.Played(played.mapTo(HashSet()) { it.key }))
        }

        /** The note goes even when the chat closes now; the reply clears once it is stored. */
        private fun sendVoice(draft: String) {
            // A chat that takes no voice notes (or whose kind is not loaded yet) never sends one, whatever the screen did.
            if (state().can?.sendsVoice != true) {
                voices.discard(draft)
                publish(ChatStore.Label.VoiceSendRefused)
                return
            }
            val replyTo = state().replyTo
            val sending = voices.send(chat, draft, replyTo, after = opening)
            scope.launch {
                val result = sending.await()
                if (result == SendResult.Committed && state().replyTo == replyTo) dispatch(ChatStore.Msg.ReplyChanged(null))
                if (result != SendResult.Committed) publish(ChatStore.Label.VoiceSendRefused)
            }
        }

        /** A read receipt for what is on screen. The repository sends nothing when the newest peer message is known. */
        private fun markRead() {
            if (visible && state().messages.any { !it.mine }) scope.launch { silently("read mark") { chats.markRead(chat) } }
        }

        /** Not in this store's scope: closing the chat right after the confirm must not stop it. */
        private fun clearHistory() {
            val keys = state().messages.map { it.key }
            if (keys.isEmpty()) return
            dispatch(ChatStore.Msg.SelectionCleared)
            if (state().replyTo != null) dispatch(ChatStore.Msg.ReplyChanged(null))
            val clearing = clearer.clear(chat, keys)
            scope.launch { if (!clearing.await()) publish(ChatStore.Label.NotSaved) }
        }

        /** [write], or "Not saved". The list follows the database, so it still shows what is stored. */
        private suspend fun saving(write: suspend () -> Unit) =
            storing(onNotStored = { publish(ChatStore.Label.NotSaved) }) { write() }

        /** [write] that nobody asked for by hand, so nobody is told when it could not be stored; [what] is for the log. */
        private suspend fun silently(what: String, write: suspend () -> Unit) =
            storing(onNotStored = { Log.w(TAG, "$what not stored") }) { write() }

        private fun delete(keys: List<MessageKey>, forEveryone: Boolean) {
            if (keys.isEmpty()) return
            dispatch(ChatStore.Msg.SelectionCleared)
            if (state().replyTo in keys) dispatch(ChatStore.Msg.ReplyChanged(null))
            scope.launch {
                saving {
                    when (chats.deleteMessages(chat, keys, forEveryone)) {
                        // Fewer than asked: the peer deleted some meanwhile, and they are gone as asked.
                        is DeleteMessagesResult.Committed -> Unit
                        DeleteMessagesResult.NotOwn -> publish(ChatStore.Label.DeleteRefused)
                    }
                }
            }
        }

        /**
         * The whole new set goes to the repository; the list shows it once it is committed (the messages flow). A new
         * emoji past the limit is refused, and the chat is told why: a silent tap looks broken.
         */
        private fun toggleReaction(key: MessageKey, emoji: String) {
            val most = state().can?.reactionsPerPerson ?: return
            if (most == 0) return
            val mine = state().messages.firstOrNull { it.key == key }?.reactions?.mine ?: return
            val next = when {
                emoji in mine -> mine - emoji
                mine.size < most -> mine + emoji
                else -> {
                    publish(ChatStore.Label.ReactionLimitReached)
                    return
                }
            }
            scope.launch {
                saving {
                    when (chats.setReactions(chat, key, next)) {
                        // A fast second tap sends the same set; a message the peer just deleted leaves the list.
                        SetReactionsResult.Committed, SetReactionsResult.Unchanged, SetReactionsResult.NoSuchMessage -> Unit
                        SetReactionsResult.Invalid -> publish(ChatStore.Label.ReactionRefused)
                    }
                }
            }
        }

        /** The draft follows every change, so leaving the chat keeps it. */
        private fun changeText(text: String) {
            drafts[chat] = text
            dispatch(ChatStore.Msg.TextChanged(text))
            // Every change: messaging sends a start at most every 10 s, and a stop only after a start.
            if (state().can?.showsTyping == true) typingChanges.trySend(text.isNotBlank())
        }

        /** Telegram: the newest match is shown first. */
        private fun changeQuery(query: String) {
            if (state().search == null) return
            val newest = searchMatches(state().messages, query).lastOrNull()
            dispatch(ChatStore.Msg.SearchChanged(ChatStore.Search(query, newest)))
        }

        /** [step] -1 goes to the older match, +1 to the newer one; nothing past either end. */
        private fun stepSearch(step: Int) {
            val search = state().search ?: return
            val matches = searchMatches(state().messages, search.query)
            val index = matches.indexOf(search.current)
            if (index < 0) return
            val next = matches.getOrNull(index + step) ?: return
            dispatch(ChatStore.Msg.SearchChanged(search.copy(current = next)))
        }

        private fun send() {
            val state = state()
            if (!state.canSend) return
            follow(sender.send(chat, state.text, state.replyTo, after = opening))
        }

        /** [ChatSender] holds one send per chat, so a tap while a text goes does nothing either. */
        private fun greet() {
            val state = state()
            if (!state.canGreet || state.committing || greeted) return
            follow(sender.send(chat, Greeting, replyTo = null, after = opening, greeting = true))
        }

        /** The composer waits for [sending], also for one that was started before this chat was closed and opened again. */
        private fun follow(sending: ChatSender.Sending) {
            dispatch(ChatStore.Msg.Committing(true))
            if (sending.greeting) greeted = true
            scope.launch {
                val result = sending.result.await()
                // The composer clears only after the commit, and only if nobody typed meanwhile.
                if (result.isStored && !sending.greeting) {
                    if (state().text == sending.text) dispatch(ChatStore.Msg.TextChanged(""))
                    if (state().replyTo == sending.replyTo) dispatch(ChatStore.Msg.ReplyChanged(null))
                }
                if (!result.isStored) greeted = false
                dispatch(ChatStore.Msg.Committing(false))
                when (result) {
                    SendResult.Committed, SendResult.OutOfArea -> Unit
                    SendResult.Invalid, SendResult.NoSuchChat, SendResult.NotAllowed, null ->
                        publish(if (sending.greeting) ChatStore.Label.GreetingRefused else ChatStore.Label.SendRefused)
                }
            }
        }

        /** Messages on their way again: a second tap waits for the first. */
        private val sendingAgain = mutableSetOf<MessageKey>()

        private fun sendAgain(key: MessageKey) {
            val message = state().messages.firstOrNull { it.key == key } ?: return
            when {
                message.notSent -> sendAgainNow(key)
                message.failed -> queueAgain(key)
            }
        }

        /** Back to the Outbox with a new time limit; it stays in its place in the chat. */
        private fun queueAgain(key: MessageKey) {
            if (!sendingAgain.add(key)) return
            scope.launch {
                try {
                    opening.join()
                    storing(onNotStored = { publish(ChatStore.Label.NotQueuedAgain) }) {
                        when (outbox.sendAgain(chat, key)) {
                            // Not there: delivered meanwhile or deleted, and the list shows it.
                            SendAgainResult.Queued, SendAgainResult.NotInOutbox -> Unit
                            SendAgainResult.TooOld -> publish(ChatStore.Label.TooOldToSendAgain)
                        }
                    }
                } finally {
                    sendingAgain -= key
                }
            }
        }

        /** In the Live area it goes at once or not at all. */
        private fun sendAgainNow(key: MessageKey) {
            if (!sendingAgain.add(key)) return
            scope.launch {
                try {
                    storing(onNotStored = { publish(ChatStore.Label.NotQueuedAgain) }) {
                        when (chats.sendAgain(chat, key)) {
                            SendResult.Committed -> Unit
                            SendResult.OutOfArea -> publish(ChatStore.Label.StillNobodyNear)
                            // It is not waiting any more: sent by a tap before the list followed, or gone with the history.
                            SendResult.NotAllowed, SendResult.Invalid, SendResult.NoSuchChat -> Unit
                        }
                    }
                } finally {
                    sendingAgain -= key
                }
            }
        }
    }

    private object ReducerImpl : Reducer<ChatStore.State, ChatStore.Msg> {
        override fun ChatStore.State.reduce(msg: ChatStore.Msg): ChatStore.State =
            when (msg) {
                is ChatStore.Msg.HeaderLoaded -> copy(header = msg.header)
                is ChatStore.Msg.EntriesLoaded -> {
                    // A selected message that is gone leaves the selection.
                    val messages = msg.entries.filterIsInstance<ChatMessage>()
                    val keys = messages.mapTo(HashSet()) { it.key }
                    copy(
                        entries = msg.entries,
                        loaded = true,
                        selection = selection.filterTo(LinkedHashSet()) { it in keys },
                        search = search?.followed(messages),
                        // A reply to a message that is gone (deleted) is no reply.
                        replyTo = replyTo?.takeIf { it in keys },
                        original = original?.takeIf { it in keys },
                    )
                }
                is ChatStore.Msg.TextChanged -> copy(text = msg.text)
                is ChatStore.Msg.Committing -> copy(committing = msg.on)
                is ChatStore.Msg.SelectionToggled ->
                    copy(selection = if (msg.key in selection) selection - msg.key else selection + msg.key)
                ChatStore.Msg.SelectionCleared -> copy(selection = emptySet())
                is ChatStore.Msg.SearchChanged -> copy(search = msg.search)
                is ChatStore.Msg.ReplyChanged -> copy(replyTo = msg.key)
                is ChatStore.Msg.OriginalShown -> copy(original = msg.key)
                is ChatStore.Msg.PlaybackChanged -> copy(playback = msg.playback)
                is ChatStore.Msg.Played -> copy(played = played + msg.keys)
            }

        /** The current match stays while it still matches; otherwise the newest match takes its place. */
        private fun ChatStore.Search.followed(messages: List<ChatMessage>): ChatStore.Search {
            val matches = searchMatches(messages, query)
            return if (current != null && current in matches) this else copy(current = matches.lastOrNull())
        }
    }

    private companion object {
        const val TAG = "Chat"
    }
}
