package com.yet1other.bit.assistant

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Content
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.content
import com.yet1other.bit.assistant.engine.AssistantEngine
import com.yet1other.bit.assistant.engine.GenerationRequest
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.assistant.Answer
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.AssistantError
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ModelState
import com.yet1other.bit.domain.assistant.UnavailableReason
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Gemini Nano through the ML Kit GenAI Prompt API (AICore, ADR-051). The model belongs to the system: AICore keeps
 * it, and [prepare] only asks AICore to fetch it when the phone has it as DOWNLOADABLE. The app downloads nothing
 * itself. Only text goes in; temperature and top-k are the controls the API offers (no greedy flag, no thinking).
 */
internal class GeminiNanoEngine : AssistantEngine {

    private val client: GenerativeModel by lazy { Generation.getClient() }

    override val model = BuiltInModel.GeminiNano

    override val controls = AnswerControls(temperature = true, topK = true, greedy = false)

    override suspend fun state(): ModelState = try {
        when (client.checkStatus()) {
            FeatureStatus.AVAILABLE -> ModelState.Ready
            FeatureStatus.DOWNLOADING -> ModelState.Preparing(inProgress = true, canStart = false)
            FeatureStatus.DOWNLOADABLE -> ModelState.Preparing(inProgress = false, canStart = true)
            else -> ModelState.Unavailable(UnavailableReason.NotOnThisPhone)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: GenAiException) {
        Log.w(TAG, "status: code ${e.errorCode}")
        ModelState.Unavailable(e.reason())
    } catch (e: Exception) {
        Log.w(TAG, "status: ${e::class.simpleName}")
        ModelState.Unavailable(UnavailableReason.NotOnThisPhone)
    }

    override fun prepare(): Flow<ModelState> = flow {
        val now = state()
        if (now !is ModelState.Preparing || !now.canStart) {
            emit(now)
            return@flow
        }
        emit(ModelState.Preparing(inProgress = true, canStart = false))
        try {
            client.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadFailed -> emit(ModelState.Unavailable(status.e.reason()))
                    DownloadStatus.DownloadCompleted -> emit(state())
                    else -> Unit
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: GenAiException) {
            emit(ModelState.Unavailable(e.reason()))
        }
    }

    override fun generate(request: GenerationRequest): Flow<Answer> = flow {
        var written = ""
        try {
            val systemPrompt = client.isSystemPromptAvailable()
            val turns = request.turns.mapIndexed { index, turn ->
                val text = if (!systemPrompt && index == 0) request.instructions + "\n\n" + turn.text else turn.text
                content(if (turn.user) Content.Role.USER else Content.Role.MODEL) { text(text) }
            }
            val built = GenerateContentRequest.Builder(turns).apply {
                if (systemPrompt) systemInstruction = SystemInstruction(request.instructions)
                temperature = request.temperature
                topK = request.topK
                maxOutputTokens = request.maxTokens
                candidateCount = 1
            }.build()
            client.generateContentStream(built).collect { response ->
                val delta = response.candidates.firstOrNull()?.text.orEmpty()
                if (delta.isNotEmpty()) {
                    written += delta
                    emit(Answer.Writing(written))
                }
            }
            emit(if (written.isBlank()) Answer.Failed(AssistantError.Other) else Answer.Done(written))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: GenAiException) {
            Log.w(TAG, "generate: code ${e.errorCode}")
            emit(Answer.Failed(e.error()))
        } catch (e: Exception) {
            Log.w(TAG, "generate: ${e::class.simpleName}")
            emit(Answer.Failed(AssistantError.Other))
        }
    }

    private fun GenAiException.reason(): UnavailableReason = when (errorCode) {
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE -> UnavailableReason.NeedsSystemUpdate
        GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> UnavailableReason.NotEnoughSpace
        GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
        GenAiException.ErrorCode.NOT_SUPPORTED,
        GenAiException.ErrorCode.FEATURE_NOT_FOUND,
        GenAiException.ErrorCode.NOT_AVAILABLE -> UnavailableReason.NotOnThisPhone
        else -> UnavailableReason.Unknown
    }

    private fun GenAiException.error(): AssistantError = when (errorCode) {
        GenAiException.ErrorCode.BUSY -> AssistantError.Busy
        GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> AssistantError.Quota
        GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> AssistantError.Background
        GenAiException.ErrorCode.REQUEST_TOO_LARGE,
        GenAiException.ErrorCode.MAX_TURNS_EXCEEDED -> AssistantError.TooLong
        GenAiException.ErrorCode.NOT_AVAILABLE,
        GenAiException.ErrorCode.NOT_SUPPORTED,
        GenAiException.ErrorCode.FEATURE_NOT_FOUND,
        GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE -> AssistantError.Unavailable
        else -> AssistantError.Other
    }

    private companion object {
        const val TAG = "GeminiNano"
    }
}
