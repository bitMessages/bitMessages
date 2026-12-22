# ADR-047: Live talk: speech between two phones in range

Status: **Accepted** by Ruslan 2026-12-22, with the tap that accepts a talk, the phones' own Opus and echo cancelling, and direct
links only. Not implemented, not device-verified. Only the probe of §9 is built before the other parts. Extends §5.5 ([05-wire-format.md](../05-wire-format.md)) and the chat features of [ADR-035](035-chat-extensions.md).

## Context
Ruslan wants to talk like on a radio, in private chats now and in groups when they come (M6). No audio has ever been streamed over
our links, so every figure below is a calculation until the probe. Voice notes stay AAC files (ADR-040).

## Decision

### 1. What it is
- Between two phones with a Ready direct link and a Noise session. **Never over a relay** (Ruslan): no talk is offered to a peer that is
  reached through others, no relay forwards a talk, and a talk whose direct link closes ends. It does not move to a route.
- The button is in the top bar of a private chat, always visible; with the peer out of range it is inactive and says why: not in range, the mesh is off, or the peer needs an update.
- One tap offers a talk. **The other person accepts with a tap; no microphone and no speaker opens before that.** An offer lasts 30 s.
- Both can talk at once. The speaker is on at the start, with a switch to the earpiece.
- One talk at a time. An offer during a talk is answered "busy". Two offers that cross: the one from the lower `PeerId` counts.
- At most 10 minutes for a talk, no limit per turn. Either side ends it with a tap.
- Out of range, the offer to leave a voice note instead waits for voice notes in the Outbox (M7, Ruslan 2026-12-22).
- Nothing is recorded or stored. Each phone writes one line of its own in the chat: when, how long, or that nobody answered.

### 2. Codec: Opus
12 kbit/s, mono, 16 kHz, **frames of 20 ms, 30 B each, three frames in one packet**: 90 B for each 60 ms.

- **Constant bitrate, no silence suppression.** With a variable size the length of an encrypted packet tells what is spoken. A muted
  microphone sends encoded silence of the same size.
- AAC-LC, the codec of the voice notes, has a longer delay and is weak at this bitrate.

**The phones' own codec first** (Ruslan), checked 2026-12-22:

| | Encoder | Checked |
|---|---|---|
| Android 10 and later (our minSdk) | `MediaCodec`, `audio/opus` | The compatibility definitions 10 to 16 say a phone with a microphone MUST have it (§5.1.1, C-1-3), from version 12 with 16 kHz mono. The AOSP encoder `c2.android.opus.encoder` lists 16 kHz and constant bitrate; it makes 20 ms frames only, with no key for another length |
| iOS | `AVAudioConverter`, `kAudioFormatOpus` | On a Mac, which has the same API: 16 kHz mono at 12 kbit/s constant gives exactly 30 B per 20 ms, and its own decoder reads them. Not run on an iPhone |

What follows from it:
- Three frames of 20 ms, because Android cannot make one of 60 ms. The packet has the same size.
- The input buffers on Android are one frame each. A larger buffer comes back as several frames with no border between them.
- The first output on Android is the stream header, not speech. It is not sent; the receiver builds its own, since the format is fixed.
- The Android decoder gives 48 kHz.
- Neither API offers Opus's concealment of a lost frame, so §6 has a simple one of ours.
- At start the encoder is tried once: created and configured, one frame of silence of 30 B. If that fails, the phone does not set bit 4 of
  `chatFeatures` and its button says that this phone cannot do it.

**In reserve: `eu.buney.kopus:kopus`**, bindings with a prebuilt libopus for all our targets (MIT; libopus is BSD with royalty-free
patent licences; 670 kB for all Android ABIs, 340 kB for iOS). It is taken only if the probe shows that a system codec fails: wrong frame
sizes, one phone not reading the other, or too much delay. It is a young project of one person with native code that parses a peer's
data, so then its binaries are pinned by checksum or we build libopus ourselves. Taking it is Ruslan's decision.

Both sit behind `SpeechCodec` in `core:domain/audio`, so the change touches `core:audio` only. The packet stays the same.

### 3. Control, inside Noise
| Code | Payload | Fields |
|---|---|---|
| 0x0B | TALK_OFFER | 0x81 talkId(8), 0x82 key(32), 0x83 codec(1): 1 = Opus as in §2 |
| 0x0C | TALK_ANSWER | 0x81 talkId(8), 0x82 result(1): 1 accepted, 2 declined, 3 busy, 4 cannot; 0x03 key(32), only and always with 1 |
| 0x0D | TALK_END | 0x81 talkId(8), 0x82 reason(1): 1 ended, 2 limit, 3 lost, 4 app left the screen |

They are sent over the direct link only, never stored, never in the Outbox, as TYPING. 0x0E stays reserved for the turns of §8.
Bit 4 of `chatFeatures` in the handshake means "live talk". Without it the button says that the peer needs an update.

### 4. Speech, packet type 0x05 TALK_FRAME
Payload: `talkId(8) seq(4) ciphertext(90) tag(16)`; the plaintext is three Opus frames of 30 B, in order. With the header of 38 B that is **156 B**, about 17 packets or 2.6 kB per second in
each direction.

- ChaCha20-Poly1305. **Each side makes its own random key** for each talk and sends it in the offer or the answer, so the two directions
  never share a nonce. Nonce = `seq`, from 0, never repeated; the associated data is sender, recipient, `talkId` and `seq`. The
  keys live in memory only and are zeroed at the end. FILE_CHUNK has the same shape (its own key, sent inside Noise).
- Not NOISE_TRANSPORT: that pads to 256 B, asks for a hop ack for each packet, and 17 packets a second would push its replay window
  past messages that are sent again.
- **No ack, no repeat, no fragments, no relay.** A frame with `hops > 0` or on another link than the talk's peer is dropped.
- A replay window of 64 frames per talk instead of the directed seen-set, which speech would flush.
- The codec is a file of its own, `wire/TalkFrame.kt`.
- Groups (M6) can use the same packet: `talkId` names the talk, and the key goes to the members in the group's own encryption.

### 5. Queue in the transport (radio-engineer)
Late speech is worthless, and the queues of a link keep everything. A new class `TrafficClass.Speech` comes after Control and before
Directed. It holds at most 3 frames per link and drops the **oldest**. Bulk stops on a link while a talk runs. Texts keep going: 17 small
packets a second leave room, which the probe checks.

### 6. Playing
- A jitter buffer that starts at 120 ms and moves between 60 and 240 ms. A missing packet is filled by the last 20 ms, faded to
  silence within 60 ms; a packet that comes after its time is dropped. Aim: under 500 ms from mouth to ear.
- **Echo:** both can talk while the speaker is on, so the phone must cancel its own sound. Only the system's canceller is used:
  `AudioSource.VOICE_COMMUNICATION` with `MODE_IN_COMMUNICATION` on Android, the voice processing of the input node on iOS. Android only
  recommends that a phone has one, so `AcousticEchoCanceler.isAvailable()` is read; without it a talk starts on the earpiece.
- No frame for 3 s: "Weak connection". For 10 s: the talk ends with reason 3.
- A phone call or another app that takes the audio ends the talk.

### 7. Platforms
- **Android:** a foreground service of type `microphone` while a talk runs, started from the visible app; the screen may go dark. An
  offer reaches a phone whose mesh service runs in the background as a notification.
- **iOS:** only with the app on screen. Leaving it ends the talk with reason 4. PushToTalk needs Apple's push servers, and the
  audio background mode is not in this order.
- Both need the microphone permission, asked at the first talk, with the reason. An iOS release links no microphone code today (ADR-017
  and ADR-040); with the talk it does, and ADR-017 is amended then.
- The emergency wipe ends a talk first.

### 8. If both at once does not work
When the probe or the echo test fails, the talk goes by turns: hold to talk, at most 60 s per turn, 0x0E TALK_FLOOR asks and grants, the
lower `PeerId` wins a tie. That halves the traffic and needs no echo cancelling. The rest of this ADR stays.

### 9. The probe comes first
Debug builds on the Pixel 6a and the iPhone 16 Pro, before any other code. Three parts; each can stop the plan early.

**A. The codec.** Each phone encodes the same speech sample and the other decodes it. Go: 30 B in every frame, both directions play, the
sample is clear. Else kopus.

**B. The radio.** TALK_FRAME packets with random content, one each 60 ms in both directions, for 3 minutes, at 3 m and at 10 m, once quiet
and once with a text every 2 s. No microphone.

| Measured | Both at once | Turns |
|---|---|---|
| packets lost or more than 240 ms late | ≤ 3 % | more, but ≤ 3 % in one direction alone |
| texts | all delivered, none slower than 3 s | the same |
| the link | never closed | the same |

Neither column: live talk stops here and Ruslan decides.

**C. The echo on the loudspeaker.** The phones are in two rooms with the door shut, both on the speaker at full volume. The sample plays on one
phone while the other sends its microphone back; then with the roles changed; then a person talks over the sample.

| Measured | Both at once | Turns |
|---|---|---|
| level of the returned sample, canceller on against off | at least 25 dB lower after the first 2 s | less |
| the person talking over it | every sentence understood | words lost |

The 25 dB are a start value; if the numbers and Ruslan's ear disagree, his ear counts. The recordings hold only the sample and the test
person, stay on the test computer and are deleted after the verdict. The battery drain of part B is noted.

### 10. Storage
A table `private_event` in a migration of its own: event id, chat, kind `TALK`, time, seconds, outcome. It is no message: not sent, not
counted as unread, not found by search. It goes with its chat.

## Alternatives
- One frame of 60 ms: a little better sound for the same bytes, but Android's encoder has no such frame.
- Codec2: a third of the bitrate, much worse speech. Interesting for two hops, not for one.
- Speech in L2CAP only: not every pair of phones opens it; 156 B are meant to fit one GATT write.
- Opening the speaker without an answer, as a real radio does: anybody in range who has a session could talk into a room.
- Saving the talk as a voice note: Ruslan said no.

## Consequences
- Packet type 0x05, inner codes 0x0B to 0x0E and `chatFeatures` bit 4 are taken.
- A listener on the air sees that two phones talk and for how long, not what they say.
- Battery: the radio of both phones never rests during a talk. The probe records the drain.
- Order: probe (core-engineer with the packet, the codec and the echo part, radio-engineer with the queue, validation-engineer on the
  phones), then control and keys, then audio, then the screen.
