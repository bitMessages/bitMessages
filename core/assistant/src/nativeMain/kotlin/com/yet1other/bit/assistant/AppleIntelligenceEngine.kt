package com.yet1other.bit.assistant

import com.yet1other.bit.assistant.engine.AssistantEngine
import com.yet1other.bit.assistant.engine.GenerationRequest
import com.yet1other.bit.assistant.engine.Turn
import com.yet1other.bit.domain.assistant.Answer
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.AssistantError
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ModelState
import com.yet1other.bit.domain.assistant.UnavailableReason
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow

/**
 * Apple Intelligence through the app's Swift [bridge] (ADR-051). The system owns the model: when it is not ready
 * the app can only wait. Temperature and greedy sampling are the controls Apple offers here; no top-k.
 */
internal class AppleIntelligenceEngine(private val bridge: AppleModelBridge) : AssistantEngine {

    override val model = BuiltInModel.AppleIntelligence

    override val controls = AnswerControls(temperature = true, topK = false, greedy = true)

    override suspend fun state(): ModelState = when (bridge.availability()) {
        AppleAvailability.READY -> ModelState.Ready
        AppleAvailability.NOT_READY -> ModelState.Preparing(inProgress = true, canStart = false)
        AppleAvailability.NOT_ENABLED -> ModelState.Unavailable(UnavailableReason.TurnedOffInSystem)
        else -> ModelState.Unavailable(UnavailableReason.NotOnThisPhone)
    }

    override fun prepare(): Flow<ModelState> = flow { emit(state()) }

    override fun generate(request: GenerationRequest): Flow<Answer> = callbackFlow {
        val task = bridge.generate(
            instructions = request.instructions,
            prompt = prompt(request.turns),
            temperature = request.temperature?.toDouble() ?: -1.0,
            greedy = request.greedy,
            maxTokens = request.maxTokens,
            callback = object : AppleModelCallback {
                override fun onPartial(text: String) {
                    trySend(Answer.Writing(text))
                }

                override fun onDone(text: String) {
                    trySend(if (text.isBlank()) Answer.Failed(AssistantError.Other) else Answer.Done(text))
                    close()
                }

                override fun onError(code: Int) {
                    trySend(Answer.Failed(error(code)))
                    close()
                }
            },
        )
        awaitClose { task.cancel() }
    }.conflate()

    private fun error(code: Int): AssistantError = when (code) {
        AppleError.CONTEXT -> AssistantError.TooLong
        AppleError.BUSY -> AssistantError.Busy
        AppleError.UNAVAILABLE -> AssistantError.Unavailable
        AppleError.RATE_LIMITED -> AssistantError.Quota
        else -> AssistantError.Other
    }

    internal companion object {
        /** One prompt from the chat: Apple's session is made fresh for each answer, so earlier turns go in as text. */
        fun prompt(turns: List<Turn>): String {
            if (turns.size <= 1) return turns.firstOrNull()?.text.orEmpty()
            return buildString {
                append("Earlier in this chat:\n")
                turns.dropLast(1).forEach { turn ->
                    append(if (turn.user) "User: " else "Assistant: ").append(turn.text).append('\n')
                }
                append("\nAnswer the user's new message:\n").append(turns.last().text)
            }
        }
    }
}
