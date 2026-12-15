package com.yet1other.bit

import com.yet1other.bit.assistant.AppleModelBridge
import com.yet1other.bit.assistant.AppleModelCallback
import com.yet1other.bit.assistant.AppleModelTask

/**
 * Apple Foundation Models for the assistant (ADR-050), written in Swift by the app (`AppleAssistantBridge.swift`)
 * and passed to [IosApp]. Swift sees these names as they are; `AppleModelBridge` in :core:assistant is what the graph
 * uses.
 *
 * [availability] answers 0 ready, 1 the phone can't run Apple Intelligence, 2 Apple Intelligence is turned off,
 * 3 the model is not ready yet, 4 the iOS version has no Foundation Models. [generate] gives the whole text so far to
 * [AssistantBridgeCallback.onPartial]; [temperature] below zero means the default. Errors: 0 other, 1 too long for
 * the model, 2 refused by its guardrails, 3 busy, 4 unavailable, 5 rate limited.
 */
interface AssistantBridge {
    fun availability(): Int

    fun generate(
        instructions: String,
        prompt: String,
        temperature: Double,
        greedy: Boolean,
        maxTokens: Int,
        callback: AssistantBridgeCallback,
    ): AssistantBridgeTask
}

interface AssistantBridgeCallback {
    fun onPartial(text: String)

    fun onDone(text: String)

    fun onError(code: Int)
}

interface AssistantBridgeTask {
    fun cancel()
}

internal class AssistantBridgeAdapter(private val bridge: AssistantBridge) : AppleModelBridge {
    override fun availability(): Int = bridge.availability()

    override fun generate(
        instructions: String,
        prompt: String,
        temperature: Double,
        greedy: Boolean,
        maxTokens: Int,
        callback: AppleModelCallback,
    ): AppleModelTask {
        val task = bridge.generate(
            instructions,
            prompt,
            temperature,
            greedy,
            maxTokens,
            object : AssistantBridgeCallback {
                override fun onPartial(text: String) = callback.onPartial(text)

                override fun onDone(text: String) = callback.onDone(text)

                override fun onError(code: Int) = callback.onError(code)
            },
        )
        return AppleModelTask { task.cancel() }
    }
}
