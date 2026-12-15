import Foundation
import SharedUI
#if canImport(FoundationModels)
import FoundationModels
#endif

/// The assistant's built-in model on iOS: Apple Foundation Models (ADR-050). The model belongs to the system, so
/// nothing is downloaded here. Built with an SDK that has no FoundationModels, or on iOS before 26, the assistant
/// shows as not on this phone. The codes are the ones `AssistantBridge` in SharedUI documents.
final class AppleAssistantBridge: NSObject, AssistantBridge {

    func availability() -> Int32 {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            switch SystemLanguageModel.default.availability {
            case .available:
                return 0
            case .unavailable(.deviceNotEligible):
                return 1
            case .unavailable(.appleIntelligenceNotEnabled):
                return 2
            case .unavailable(.modelNotReady):
                return 3
            case .unavailable:
                return 1
            }
        }
        #endif
        return 4
    }

    func generate(
        instructions: String,
        prompt: String,
        temperature: Double,
        greedy: Bool,
        maxTokens: Int32,
        callback: any AssistantBridgeCallback
    ) -> any AssistantBridgeTask {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            let task = Task {
                await Self.answer(
                    instructions: instructions,
                    prompt: prompt,
                    temperature: temperature,
                    greedy: greedy,
                    maxTokens: Int(maxTokens),
                    callback: callback
                )
            }
            return AppleAssistantTask(task)
        }
        #endif
        callback.onError(code: 4)
        return AppleAssistantTask(nil)
    }

    #if canImport(FoundationModels)
    @available(iOS 26.0, *)
    private static func answer(
        instructions: String,
        prompt: String,
        temperature: Double,
        greedy: Bool,
        maxTokens: Int,
        callback: any AssistantBridgeCallback
    ) async {
        // A fresh session for each answer: earlier turns of the chat arrive inside the prompt.
        let session = LanguageModelSession(model: .default, tools: []) { instructions }
        let options = GenerationOptions(
            sampling: greedy ? .greedy : nil,
            temperature: temperature < 0 ? nil : temperature,
            maximumResponseTokens: maxTokens
        )
        var written = ""
        do {
            for try await snapshot in session.streamResponse(options: options) { prompt } {
                written = snapshot.content
                callback.onPartial(text: written)
            }
            if !Task.isCancelled {
                callback.onDone(text: written)
            }
        } catch is CancellationError {
            // Stopped by the person; Kotlin keeps what was written.
        } catch let error as LanguageModelSession.GenerationError {
            callback.onError(code: code(error))
        } catch {
            callback.onError(code: 0)
        }
    }

    @available(iOS 26.0, *)
    private static func code(_ error: LanguageModelSession.GenerationError) -> Int32 {
        switch error {
        case .exceededContextWindowSize:
            return 1
        case .guardrailViolation, .refusal:
            return 2
        case .concurrentRequests:
            return 3
        case .assetsUnavailable:
            return 4
        case .rateLimited:
            return 5
        default:
            return 0
        }
    }
    #endif
}

/// Cancels one answer when the person taps Stop or leaves the chat.
private final class AppleAssistantTask: NSObject, AssistantBridgeTask {
    private let task: Task<Void, Never>?

    init(_ task: Task<Void, Never>?) {
        self.task = task
    }

    func cancel() {
        task?.cancel()
    }
}
