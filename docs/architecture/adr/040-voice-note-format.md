# ADR-040: Voice note format with a codec field

Status: Decided 2026-12-15 by the developer. Not device-verified. Builds on ADR-017 (voice after the beta) and ADR-023
(files over a direct link).

## Context
The design document of 2026-12-11 asked for Opus. Android's MediaRecorder writes Opus only in Ogg and iOS's
AVAudioRecorder only in CAF, so neither phone plays the other's file without a codec of our own. AAC-LC in MPEG-4 is
recorded and played by both with platform APIs (PR 11).

## Decision
- **Recording:** AAC-LC in MPEG-4 (`.m4a`), 16 kHz, mono, 16 kbit/s, at most 60 s (about 120 KB).
- **A codec field from the start:** a voice note's FILE_OFFER (media kind `audio`) carries `codec` (1 B): `1` = AAC-LC in
  MPEG-4. `0` is invalid; other values are reserved for later codecs (Opus, HE-AAC). The code has one place for it,
  `VoiceCodec` with a stable id next to `VoiceFormat` in `core:audio`.
- **An unknown codec:** the receiver still takes the offer as a message and acks it as usual, and shows the note as
  "Update BitMessage to play this voice message". It never fails the transfer or the session. A sender may send a newer
  codec only to a peer whose PEER_STATE capabilities name it; otherwise it sends AAC-LC.
- **Quality:** 16 kbit/s AAC-LC is a known floor for speech, clear but less crisp than Opus. It is revisited after the
  first device test of voice notes; a change is a new codec id, not a change of id 1.

## Consequences
- No codec of our own to build or audit now; a later codec costs a capability bit and a new id, not a format break.
- About 120 KB per 60 s note over Bluetooth, sent only over a direct link (ADR-023).

## Module rule (2026-12-15, the lead)
The audio interfaces (recorder, player, joiner, microphone access, drafts), `VoiceFormat` and `VoiceCodec` live in
`core:domain` (`domain/audio`); `core:audio` holds only the platform implementations and their bindings, like
`core:data`. Features depend on `core:domain` alone. A release build binds no-op implementations, so the iOS release
links no recorder while the microphone is off (ADR-017). The emergency wipe erases the voice-drafts folders.
