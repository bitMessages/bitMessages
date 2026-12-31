package com.yet1other.bit.feature.verify.scan.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.domain.verify.VerificationRepository
import com.yet1other.bit.domain.verify.model.ScanStep
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.AfterVerified
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.ScanResult
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStore.Intent
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStore.Label
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStore.Msg
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStore.State
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStore.Step
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Inject
internal class ScanCodeStoreFactory(
    private val storeFactory: StoreFactory,
    private val verification: VerificationRepository,
    private val chats: ChatRepository,
) {
    fun create(after: AfterVerified): ScanCodeStore =
        object :
            ScanCodeStore,
            Store<Intent, State, Label> by storeFactory.create(
                name = "ScanCodeStore",
                initialState = State(),
                executorFactory = { ExecutorImpl(after) },
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl(private val after: AfterVerified) :
        CoroutineExecutor<Intent, Nothing, State, Msg, Label>() {
        private var opening: Job? = null

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.CameraChanged -> dispatch(Msg.CameraKnown(intent.camera))
                // The camera says it for each picture: one code is enough.
                is Intent.CodeScanned -> if (state().step == Step.Scan) scan(intent.text)
                Intent.TryAgain -> if (state().step is Step.Result) dispatch(Msg.Started(Step.Scan))
                Intent.Message -> message()
            }
        }

        /** It ends with the store: a late answer of the other phone changes nothing then. */
        private fun scan(text: String) {
            dispatch(Msg.Started(Step.Waiting()))
            scope.launch {
                verification.scan(text, expected = null).collect { now ->
                    when (now) {
                        is ScanStep.Waiting -> dispatch(Msg.Asked(now.peer, now.checkCode))
                        is ScanStep.Verified ->
                            when (after) {
                                AfterVerified.OpenChat -> open(now.peer)
                                AfterVerified.ShowResult -> dispatch(Msg.Ended(ScanResult.Verified, now.peer))
                            }
                        is ScanStep.SawDifferentCode -> dispatch(Msg.Ended(ScanResult.TheySawDifferentCode, now.peer))
                        // Only when somebody was expected.
                        is ScanStep.OtherPerson -> dispatch(Msg.Ended(ScanResult.NotACode))
                        is ScanStep.Failed -> dispatch(Msg.Ended(now.toResult()))
                    }
                }
            }
        }

        private suspend fun open(peer: Peer) {
            chatWith(peer)?.let { publish(Label.OpenChat(it)) } ?: dispatch(Msg.Ended(ScanResult.Verified, peer))
        }

        private fun message() {
            // The result stays on screen meanwhile: a second tap must not open the chat again.
            if (opening?.isActive == true) return
            val peer = state().peer?.takeIf { state().step == Step.Result(ScanResult.Verified) } ?: return
            opening = scope.launch { publish(chatWith(peer)?.let(Label::OpenChat) ?: Label.NotSaved) }
        }

        private suspend fun chatWith(peer: Peer): ChatId? {
            var chat: ChatId? = null
            storing(onNotStored = {}) { chat = chats.privateChat(peer.id) }
            return chat
        }
    }

    private object ReducerImpl : Reducer<State, Msg> {
        override fun State.reduce(msg: Msg): State =
            when (msg) {
                is Msg.CameraKnown -> copy(camera = msg.camera)
                is Msg.Started -> copy(step = msg.step, peer = null)
                is Msg.Asked -> copy(step = Step.Waiting(msg.checkCode), peer = msg.peer)
                is Msg.Ended -> copy(step = Step.Result(msg.result), peer = msg.peer ?: peer)
            }
    }
}

private fun ScanStep.Failed.toResult(): ScanResult =
    when (this) {
        ScanStep.Failed.NotACode -> ScanResult.NotACode
        ScanStep.Failed.Yours -> ScanResult.Yours
        ScanStep.Failed.NotNear -> ScanResult.NotNear
        ScanStep.Failed.TooOld -> ScanResult.TooOld
        ScanStep.Failed.NoAnswer -> ScanResult.NoAnswer
        ScanStep.Failed.NotStored -> ScanResult.NotStored
        ScanStep.Failed.Blocked -> ScanResult.Blocked
    }
