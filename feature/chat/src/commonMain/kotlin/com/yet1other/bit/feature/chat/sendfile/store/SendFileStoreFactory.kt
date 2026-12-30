package com.yet1other.bit.feature.chat.sendfile.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.file.FileName
import com.yet1other.bit.feature.chat.files.ChatFiles
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import com.yet1other.bit.feature.chat.sendfile.PickedFile
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Inject
internal class SendFileStoreFactory(
    private val storeFactory: StoreFactory,
    private val copies: PhotoCopies,
    private val files: ChatFiles,
    private val dispatchers: AppDispatchers,
) {
    /** Not kept in the state: [picked] is good for one reading, at once. */
    fun create(chat: ChatId, picked: PickedFile, replyTo: MessageKey?): SendFileStore =
        object :
            SendFileStore,
            Store<SendFileStore.Intent, SendFileStore.State, SendFileStore.Label> by storeFactory.create(
                name = "SendFileStore",
                initialState = SendFileStore.State(),
                bootstrapper = SimpleBootstrapper(SendFileStore.Action.Copy),
                executorFactory = { ExecutorImpl(chat, picked, replyTo) },
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl(
        private val chat: ChatId,
        private val picked: PickedFile,
        private val replyTo: MessageKey?,
    ) :
        CoroutineExecutor<
            SendFileStore.Intent,
            SendFileStore.Action,
            SendFileStore.State,
            SendFileStore.Msg,
            SendFileStore.Label,
        >() {

        /** The copy that goes; null until it is whole. Deleted with the page, or after the Send that still reads it. */
        private var copy: String? = null
        private var sending: Deferred<SendResult?>? = null

        override fun executeAction(action: SendFileStore.Action) {
            when (action) {
                SendFileStore.Action.Copy -> scope.launch { dispatch(SendFileStore.Msg.Copied(read())) }
            }
        }

        private suspend fun read(): SendFileStore.Read {
            val path = copies.newPath()
            var whole = false
            try {
                return when (val result = withContext(dispatchers.io) { picked.copyTo(path) }) {
                    is FileCopy.Done ->
                        if (result.size > 0) {
                            whole = true
                            copy = path
                            SendFileStore.Read.Ready(result.name?.let(FileName::clean) ?: NAMELESS, result.size)
                        } else {
                            SendFileStore.Read.Unreadable
                        }
                    FileCopy.TooLarge -> SendFileStore.Read.TooLarge
                    FileCopy.Unreadable -> SendFileStore.Read.Unreadable
                }
            } finally {
                if (!whole) copies.delete(path)
            }
        }

        override fun dispose() {
            super.dispose()
            val path = copy ?: return
            sending?.invokeOnCompletion { copies.delete(path) } ?: copies.delete(path)
        }

        override fun executeIntent(intent: SendFileStore.Intent) {
            when (intent) {
                is SendFileStore.Intent.ChangeCaption ->
                    if (!state().sending) dispatch(SendFileStore.Msg.CaptionChanged(intent.caption))
                SendFileStore.Intent.Send -> send()
            }
        }

        private fun send() {
            val state = state()
            val path = copy ?: return
            if (!state.canSend || state.file !is SendFileStore.Read.Ready) return
            dispatch(SendFileStore.Msg.Sending)
            val storing = files.send(chat, path, state.file.name, state.caption.trim(), replyTo)
            sending = storing
            scope.launch {
                when (storing.await()) {
                    // OutOfArea is the Live area's, which takes no files; it is stored there.
                    SendResult.Committed,
                    SendResult.OutOfArea -> publish(SendFileStore.Label.Sent)
                    SendResult.Invalid,
                    SendResult.NoSuchChat,
                    SendResult.NotAllowed,
                    null -> dispatch(SendFileStore.Msg.NotSent)
                }
            }
        }
    }

    private object ReducerImpl : Reducer<SendFileStore.State, SendFileStore.Msg> {
        override fun SendFileStore.State.reduce(msg: SendFileStore.Msg): SendFileStore.State =
            when (msg) {
                is SendFileStore.Msg.Copied -> copy(file = msg.file)
                is SendFileStore.Msg.CaptionChanged -> copy(caption = msg.caption, notSent = false)
                SendFileStore.Msg.Sending -> copy(sending = true, notSent = false)
                SendFileStore.Msg.NotSent -> copy(sending = false, notSent = true)
            }
    }
}

/** Of a file whose app gives no name; the peer needs one. */
private const val NAMELESS = "file"
