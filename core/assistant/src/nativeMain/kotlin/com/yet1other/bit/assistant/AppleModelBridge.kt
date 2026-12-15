package com.yet1other.bit.assistant

/**
 * Apple Foundation Models, written in Swift by the app (FoundationModels has no Kotlin binding). The app passes one
 * in through `IosApp(assistant:)`; :sharedUI adapts its public AssistantBridge to this. Calls may come back on any
 * thread. One generation at a time (Apple's LanguageModelSession takes one request at a time).
 */
interface AppleModelBridge {
    /** One of [AppleAvailability]. */
    fun availability(): Int

    /**
     * Starts one answer. [temperature] below zero means the model's default; [greedy] picks the most likely word
     * each time. [AppleModelCallback.onPartial] gets the whole text so far, not a delta.
     */
    fun generate(
        instructions: String,
        prompt: String,
        temperature: Double,
        greedy: Boolean,
        maxTokens: Int,
        callback: AppleModelCallback,
    ): AppleModelTask
}

interface AppleModelCallback {
    fun onPartial(text: String)

    fun onDone(text: String)

    /** One of [AppleError]. */
    fun onError(code: Int)
}

fun interface AppleModelTask {
    fun cancel()
}

/** SystemLanguageModel.default.availability, flattened for the bridge. */
object AppleAvailability {
    const val READY = 0
    const val NOT_ELIGIBLE = 1
    const val NOT_ENABLED = 2
    const val NOT_READY = 3
    const val UNSUPPORTED_OS = 4
}

/** LanguageModelSession.GenerationError, flattened for the bridge. */
object AppleError {
    const val OTHER = 0
    const val CONTEXT = 1
    const val GUARDRAIL = 2
    const val BUSY = 3
    const val UNAVAILABLE = 4
    const val RATE_LIMITED = 5
}

/** A Mac or simulator build with no bridge: the assistant shows as not on this phone. */
object NoAppleModel : AppleModelBridge {
    override fun availability(): Int = AppleAvailability.UNSUPPORTED_OS

    override fun generate(
        instructions: String,
        prompt: String,
        temperature: Double,
        greedy: Boolean,
        maxTokens: Int,
        callback: AppleModelCallback,
    ): AppleModelTask {
        callback.onError(AppleError.UNAVAILABLE)
        return AppleModelTask {}
    }
}
