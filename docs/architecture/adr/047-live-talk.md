# ADR-047: Live talk: speech between two phones in range

Status: **Proposed** 2026-12-22 (lead). From Ruslan: private chats first, Opus as advice, nothing saved, speaker on, tap to start and
tap to end. The rest is the lead's proposal. Only the probe of §9 is built before the other parts. Extends §5.5 ([05-wire-format.md](../05-wire-format.md)) and the chat features of [ADR-035](035-chat-extensions.md).

## Context
Ruslan wants to talk like on a radio, in private chats now and in groups when they come (M6). No audio has ever been streamed over
our links, so every figure below is a calculation until the probe. Voice notes stay AAC files (ADR-040).

## Decision

### 1. What it is
- Between two phones with a Ready direct link and a Noise session. Not over relays.
- The button is in the top bar of a private chat, always visible; with the peer out of range it is inactive and says why: not in range, the mesh is off, or the peer needs an update.
- One tap offers a talk. **The other person accepts with a tap; no microphone and no speaker opens before that.** An offer lasts 30 s.
- Both can talk at once. The speaker is on at the start, with a switch to the earpiece.
- One talk at a time. An offer during a talk is answered "busy". Two offers that cross: the one from the lower `PeerId` counts.
- At most 10 minutes for a talk, no limit per turn. Either side ends it with a tap.
- Out of range, the offer to leave a voice note instead waits for voice notes in the Outbox (M7, Ruslan 2026-12-22).
- Nothing is recorded or stored. Each phone writes one line of its own in the chat: when, how long, or that nobody answered.

### 2. Codec: Opus
12 kbit/s, mono, 16 kHz, one frame of 60 ms per packet: 90 B.

- **Constant bitrate, no silence suppression.** With a variable size the length of an encrypted packet tells what is spoken. A muted
  microphone sends encoded silence of the same size.
- AAC-LC, the codec of the voice notes, has a longer delay and is weak at this bitrate.
- Not the platforms' own codecs: we found no promise that an Android phone has an Opus **encoder**, nor that iOS takes 16 kHz with
  frames of 60 ms.

**Library: `eu.buney.kopus:kopus`**, bindings with a prebuilt libopus for Android, `iosArm64` and `iosSimulatorArm64`. The bindings are
MIT; libopus is BSD with royalty-free patent licences. Both texts go into the licences screen. Size as published for 1.6.1.2: 670 kB for
all Android ABIs, 340 kB for iOS.

It is a young project of one person that brings native code which parses data from a peer. Therefore:
- it sits behind our interface `SpeechCodec` in `core:domain/audio`, and only `core:audio` sees it;
- before a release build uses it, the binaries are pinned by checksum, or we build libopus from its source ourselves;
- the variant without the machine-learning extras (`kopus`, not `kopus-full`).

### 3. Control, inside Noise
| Code | Payload | Fields |
|---|---|---|
| 0x0B | TALK_OFFER | 0x81 talkId(8), 0x82 key(32), 0x83 codec(1): 1 = Opus as in §2 |
| 0x0C | TALK_ANSWER | 0x81 talkId(8), 0x82 result(1): 1 accepted, 2 declined, 3 busy, 4 cannot; 0x03 key(32), only and always with 1 |
| 0x0D | TALK_END | 0x81 talkId(8), 0x82 reason(1): 1 ended, 2 limit, 3 lost, 4 app left the screen |

They are sent over the direct link only, never stored, never in the Outbox, as TYPING. 0x0E stays reserved for the turns of §8.
Bit 4 of `chatFeatures` in the handshake means "live talk". Without it the button says that the peer needs an update.

### 4. Speech, packet type 0x05 TALK_FRAME
Payload: `talkId(8) seq(4) ciphertext(90) tag(16)`. With the header of 38 B that is **156 B**, about 17 packets or 2.6 kB per second in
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
- A jitter buffer that starts at 120 ms and moves between 60 and 240 ms. A missing frame is filled by Opus's own concealment; a frame
  that comes after its time is dropped. Aim: under 500 ms from mouth to ear.
- **Echo:** both can talk while the speaker is on, so the platform's echo cancelling is needed: the voice communication mode on
  Android, voice processing on iOS.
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
A debug build sends TALK_FRAME packets with random content, one each 60 ms in both directions, for 3 minutes, between the Pixel 6a and
the iPhone 16 Pro at 3 m and at 10 m, once quiet and once with a text every 2 s. No microphone, no Opus.

| Measured | Go | Turns |
|---|---|---|
| frames lost or more than 240 ms late | ≤ 3 % | more, but ≤ 3 % in one direction alone |
| texts | all delivered, none slower than 3 s | |
| the link | never closed | |

Neither column: live talk stops here and Ruslan decides.

### 10. Storage
A table `private_event` in a migration of its own: event id, chat, kind `TALK`, time, seconds, outcome. It is no message: not sent, not
counted as unread, not found by search. It goes with its chat.

## Alternatives
- Codec2: a third of the bitrate, much worse speech. Interesting for two hops, not for one.
- Speech in L2CAP only: not every pair of phones opens it; 156 B are meant to fit one GATT write.
- Opening the speaker without an answer, as a real radio does: anybody in range who has a session could talk into a room.
- Saving the talk as a voice note: Ruslan said no.

## Consequences
- Packet type 0x05, inner codes 0x0B to 0x0E and `chatFeatures` bit 4 are taken.
- A listener on the air sees that two phones talk and for how long, not what they say.
- Battery: the radio of both phones never rests during a talk. The probe records the drain.
- Order: probe (core-engineer with the packet, radio-engineer with the queue, validation-engineer on the phones), then control and
  keys, then audio, then the screen.
