# ADR-051: The assistant on the phone's built-in model

Status: Proposed 2026-12-15 (PR from the developer's Claude Duet agent). Not device-verified. The developer decides.

## Context
The design (boards C14 Assistant-states, C15 Assistant-settings, C18 Assistant-controls, C19 Assistant-tools, AiChat)
adds a local AI assistant. The research of 2026-12-15 found two models that ship with the phone's system, so the app
downloads nothing: Gemini Nano through AICore (ML Kit GenAI Prompt API, Android) and Apple Intelligence (Foundation
Models, iOS 26). Downloaded models (Gemma 4 E2B with LiteRT-LM, Qwen3 and the rest of the catalogue) need a download,
storage and a runtime of their own and are left for later. The developer asked for the built-in models first, with the
whole feature's screens.

The developer's choices for the feature: the assistant is a contact, "Assistant", with the model under its name; its
settings live in Settings and in an onboarding step, with no extra tab; a phone without a built-in model shows the
assistant as unavailable and never crashes; only the controls a model really has are shown; the emergency wipe always
erases the assistant's chat.

## Decision
- **Modules.** `core:domain` (`domain/assistant`) holds the UI-facing types and `AssistantRepository`. A new
  `core:assistant` holds the engines, the prompts and the repository; only it links ML Kit. A new `feature:assistant`
  holds the chat's component and store. The features depend on `core:domain` alone.
- **Engines.** `AssistantEngine` streams an `Answer` for a `GenerationRequest` (instructions, turns, temperature,
  top-k, greedy, a token limit) and reports a `ModelState`. Android: `GeminiNanoEngine` (`Generation.getClient()`,
  `checkStatus`, `download` for "Get it ready", `generateContentStream`). iOS: `AppleIntelligenceEngine` through
  `AppleModelBridge`, which the Swift app implements with `LanguageModelSession.streamResponse` and passes in through
  `IosApp` → `AppRoot` → the graph. A phone without the model gets `NoAppleModel` or `checkStatus` UNAVAILABLE: the
  assistant shows "No built-in model on this phone".
- **Controls.** Gemini Nano: temperature and top-k. Apple: temperature and greedy sampling ("Always pick the likeliest
  words"). Neither has a thinking mode, so no thinking switch is shown. Style sets the temperature (Precise 0.2,
  Balanced = the model's default, Creative 1.2) and length the token limit (about 150, 400, 800).
- **Storage.** The chat is the `assistant_message` table (migration 6 → 7) in the app's database: questions, answers,
  the model, the tool, how an answer ended, and "New chat" lines. The assistant reads at most 20 earlier lines since
  the last "New chat"; failed answers are not read. The emergency wipe deletes the database, so the assistant's chat
  goes with it.
- **Offline.** ML Kit pulls the Firelog transport (`transport-backend-cct`), which asks for INTERNET and
  ACCESS_NETWORK_STATE. The app's manifest removes both, so the app stays without network permission and the
  telemetry can't send. AICore fetches its model itself, outside the app.
- **Downloaded models.** The model sheet lists them as "Not available yet"; there is no fake download.

## Not in this ADR
Settings › Assistant, the onboarding step, "Ask the assistant" in chats with people and groups, @mentions, and
"Save to Saved messages" come in later pull requests.

## Open for the developer
- **Licence.** ML Kit's GenAI AAR is under Google's ML Kit terms, not a free licence. Linking it into a GPLv3 app likely
  needs a system-library or linking exception in LICENSE-EXCEPTION.md, or keeping the engine in a separately licensed
  module. Apple's Foundation Models is a system framework (GPLv3's system library exception). This is a legal
  decision, not taken here.
- **ML Kit's manifest.** Besides the transport, the merged manifest gets `<queries>` for root-manager packages (Magisk,
  SuperSU and others), Play services' `GoogleApiActivity`, `MlKitInitProvider` and the transport's scheduler service.
  They are harmless without network permission but worth a look.
- **Schema number.** `docs/drafts/handoff-2026-12-13-app-tasks.md` reserves schema 7 for task 2 (pin, archive,
  mute), and only task 2 may add a migration without asking. This change takes 6 → 7 because task 2 has no branch
  yet. If task 2 lands first, this migration becomes 7 → 8 (`7.sqm`) and its test moves with it.
- **Number 051.** Saved messages (PR #18) drafts its ADR as 050, so this one takes 051.
- **Xcode 27.** iOS 27 deprecates `LanguageModelSession.GenerationError` for new error types. The Swift bridge maps
  the iOS 26 cases; built with Xcode 27 new errors show as "Something went wrong" until the mapping is updated.

## Consequences
- No model files, downloads or runtime of our own; the assistant works only on phones with Apple Intelligence or
  Gemini Nano and only while the app is in the foreground (both systems' rule).
- A later downloaded model is a new `AssistantEngine` and a new row in the model sheet, not a change of the chat.
