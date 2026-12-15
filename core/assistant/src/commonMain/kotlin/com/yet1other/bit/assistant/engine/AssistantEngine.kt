package com.yet1other.bit.assistant.engine

import com.yet1other.bit.domain.assistant.Answer
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ModelState
import kotlinx.coroutines.flow.Flow

/** One turn of the context; the last one is the question the model answers. */
data class Turn(val user: Boolean, val text: String)

/**
 * What one answer is asked with. [temperature] / [topK] null = the model's default. [greedy] only where
 * [AnswerControls.greedy]. [maxTokens]: the answer's limit.
 */
data class GenerationRequest(
    val instructions: String,
    val turns: List<Turn>,
    val temperature: Float?,
    val topK: Int?,
    val greedy: Boolean,
    val maxTokens: Int,
)

/**
 * The model built into the phone's system. Only one answer at a time ([com.yet1other.bit.assistant.DefaultAssistantRepository]
 * keeps to it). A built-in model answers only while the app is in the foreground.
 */
interface AssistantEngine {
    val model: BuiltInModel

    val controls: AnswerControls

    suspend fun state(): ModelState

    /** Asks the system to get the model ready; emits the states until it is ready or cannot be. */
    fun prepare(): Flow<ModelState>

    /** The answer as it is written ([Answer.Writing] is the whole text so far), then [Answer.Done] or [Answer.Failed]. */
    fun generate(request: GenerationRequest): Flow<Answer>
}
