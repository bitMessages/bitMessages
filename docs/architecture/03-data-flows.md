# 3. Data flows

Participants: `UI` (Compose + component + store), `Repo` (`:core:data`), `Out` (Outbox), `DE` (DeliveryEngine),
`SM` (SessionManager), `MR` (MeshRouter), `LM` (LinkManager), `DB` (database). Every box that changes
durable state does it in one transaction **before** the radio acts on it.

## 3.1 Private text message, composer to "Read"

```mermaid
sequenceDiagram
  participant UI as UI (Ruslan)
  participant Out as Outbox+DB
  participant DE as DeliveryEngine
  participant SM as SessionManager
  participant MR as Mesh/Link
  participant R as Sam's phone
  UI->>Out: enqueue(text, messageId=M, expires=now+72h)
  Out-->>UI: committed → bubble "Sending" (composer cleared now)
  Out->>DE: due(M)
  DE->>SM: ensure(Sam)
  SM->>MR: handshake msg 1/2/3 (if no session)
  SM-->>DE: Established
  DE->>SM: seal(PRIVATE_MESSAGE{M, seq, text})
  DE->>MR: sendDirected(Sam, packetId=P1)
  MR-->>DE: written to ≥1 link
  DE->>Out: markInFlight(M, P1) → "Sending"
  MR->>R: NOISE_TRANSPORT
  R->>MR: LINK_ACK{P1} (hop ack, ADR-028)
  MR->>DE: hop ack P1
  DE->>Out: markSent(M) → "Sent"
  R->>R: open, dedup by M, insert message + pending ack (1 tx)
  R->>MR: DELIVERY_ACK{M}
  MR->>DE: ack
  DE->>Out: onAck(M, Delivered) → "Delivered"
  Note over R: Sam opens the chat (read receipts on)
  R->>MR: READ{readUpTo M} or readUpTo on an ack (ADR-035)
  DE->>Out: onAck(M, Read) → "Read 14:04" (chat only; Home row shows Delivered icon)
```

## 3.2 Private message to an out-of-range peer (Outbox, retry, Failed)

```mermaid
sequenceDiagram
  participant UI
  participant Out as Outbox+DB
  participant DE as DeliveryEngine
  participant PD as PeerDirectory
  UI->>Out: enqueue(M)
  DE->>PD: Sam reachable?
  PD-->>DE: OutOfRange(seen 14:20)
  DE->>Out: state Queued → "Queued in the Outbox · fails in 71 h"
  Note over DE: no timer spin: wakes on reachability change, Retry now, or backoff timer
  PD-->>DE: Sam ViaHops(3)
  DE->>DE: attempt (new packetId, same messageId M)
  alt ack before expiresAt
    DE->>Out: onAck → Delivered, entry removed
  else expiresAt passed
    DE->>Out: expire → Failed ("Not delivered. The Outbox time limit ended.")
    UI->>Out: Send again → Queued, expiresAt = now + period (same M: receiver dedups)
  end
```

## 3.3 Relay over 3 hops (A → B → C → D)

```mermaid
sequenceDiagram
  participant A
  participant B
  participant C
  participant D
  A->>B: packet P (initialTtl 7, hops 0, to D)
  B->>B: seen(P)? no → remember; D not a neighbor → relay after jitter
  B->>C: P (hops 1)
  B->>A: not sent back (split horizon)
  C->>C: seen(P)? no → D is a neighbor → unicast only to D
  C->>D: P (hops 2)
  D->>D: seen(P)? no → for me → deliver; do not relay directed packets addressed to me
  Note over B,C: a duplicate P from another path is dropped and counted (dedup_drops)
  D->>C: DELIVERY_ACK (new packet, routed the same way back)
```

## 3.4 Group message with per-member delivery

```mermaid
sequenceDiagram
  participant S as Sender
  participant GO as Group Outbox+DB
  participant Mx as Members in range (3)
  participant Mo as Members out of range (4)
  S->>GO: enqueue(group G, M, members=7)  → "Waiting for 7 members"
  S->>Mx: GROUP_MESSAGE (epoch e, sender ratchet n, padded, signed) — one broadcast
  Mx->>Mx: decrypt, store, keep ciphertext in cache (text only)
  Mx->>S: GROUP_ACK{M} directed to sender ×3 → "Delivered to 3 of 7"
  Note over Mo: later, member X meets member Y (Noise session)
  Mo->>Mx: SYNC_INVENTORY (ids per group, inside Noise)
  Mx->>Mo: SYNC_DATA (missing ciphertexts)
  Mo->>S: GROUP_ACK{M} when a path exists → "Delivered to 4 of 7"
  alt Outbox period ends
    GO->>S: "Not delivered to 3 members" + Send again (to those 3 only)
  end
```

## 3.5 Photo: compress, strip, blurhash offer, accept, transfer, pause, resume, hash confirm

```mermaid
sequenceDiagram
  participant UI as UI (sender)
  participant MP as MediaPipeline
  participant FT as FileTransfer (sender)
  participant R as Receiver FileTransfer
  UI->>MP: prepare(photo, BleCompressed(≤ 1 MB))
  MP->>MP: decode → resize → re-encode (no metadata) → Kim check → blurhash → sha256
  MP-->>UI: PreparedMedia (or MetadataLeft → never sent)
  UI->>FT: offer → Outbox entry + transfer row (1 tx)
  FT->>R: FILE_OFFER{fileId, size, sha256, blurhash, fileKey, chunks} in Noise
  R-->>R: request card with blurred preview ("Sam wants to send a photo")
  R->>FT: FILE_ACCEPT{fileId, have=∅}
  Note over FT,R: chunks only on a direct link (ADR-023); peer not nearby → "This photo goes when Sam is nearby."
  loop chunks (Bulk channel, credit window)
    FT->>R: FILE_CHUNK{i, AEAD(fileKey, i)}
    R->>R: write at offset, persist bitmap every 16 chunks
  end
  Note over FT,R: link lost → both Paused ("Paused: peer out of range")
  R->>FT: FILE_ACCEPT{the next chunk it lacks}  (when reachable again)
  FT->>R: missing chunks only
  R->>R: sha256(file) == offer.sha256 ?
  R->>FT: FILE_COMPLETE{sha256} → sender "Delivered"; receiver shows the photo
```

## 3.6 Verification by QR (both phones)

```mermaid
sequenceDiagram
  participant Ru as Ruslan (scanner)
  participant Sa as Sam (shows QR)
  Sa->>Sa: QR = {keys, one-time value V (new every 30 s), signature}
  Ru->>Sa: scans QR (camera)
  Ru->>Ru: signature ok, V fresh, keys == Sam's known keys
  Ru->>Ru: check code = H(V, fp_R, fp_S) → "A7F3 09C2", "Show this code to Sam:", "Waiting for Sam to confirm…"
  Ru->>Sa: VERIFY_REQUEST{V} inside Noise
  Sa->>Sa: accept only if hops == 0, ingress link bound to Ruslan, V issued by me in the last 60 s and unused
  Sa->>Sa: check code computed locally (never received) → "Ruslan scanned your code." + avatar colour + 2 fp groups
  alt Sam taps Codes match
    Sa->>Sa: Ruslan = Verified (haptic)
    Sa->>Ru: VERIFY_CONFIRM{V}
    Ru->>Ru: Sam = Verified → "You and Sam verified each other."
  else Codes are different
    Sa->>Ru: VERIFY_REJECT{V}
    Note over Ru,Sa: both "Not verified", with Block
  end
```

Compare path: both phones show the same 60-digit safety number; each person taps "They match" on their own
phone; no message is exchanged ("Sam must also tap They match on Sam's phone.").

## 3.7 Emergency wipe

```mermaid
sequenceDiagram
  participant U as User
  participant W as WipeService
  participant RT as MeshRuntime
  participant KV as KeyVault
  participant DB as Database + files
  U->>W: app shortcut / Settings → C11, hold 3 s
  W->>W: write wipe marker (synced to disk, file and folder) → haptic
  W->>RT: stop (advertising, scanning, links, FGS)
  W->>KV: wipeAll (identity, group keys, file keys)
  W->>DB: close driver, delete db/-wal/-shm/-journal
  W->>DB: delete media, partial transfers, avatars, caches, KSafe settings store
  W->>W: cancel notifications, remove marker
  W-->>U: C1 welcome, no sign of a wipe
  Note over W: any step fails → "Wipe did not finish." Hold again; next launch resumes from the marker
```

## 3.8 iOS background launch before the first unlock

Today the app waits before the runtime exists: `UnlockGate` makes the graph at the first unlock (ADR-059, "What the code
does today"). The diagram is the target for a launch by Bluetooth restoration (step 5 of ADR-059).

```mermaid
sequenceDiagram
  participant iOS
  participant App as AppDelegate
  participant RT as MeshRuntime
  participant KV as KeyVault
  participant DB as DatabaseDriverFactory
  iOS->>App: relaunch for Bluetooth (restoration), device not unlocked since boot
  App->>RT: onAppState(ProtectedDataUnavailable)
  RT->>KV: identity()
  KV-->>RT: Unavailable  (never Absent: no new identity, no onboarding)
  RT->>DB: not opened (files are CompleteUntilFirstUserAuthentication)
  RT->>RT: mode Locked: accept restoration callbacks, do not announce, do not ack, do not relay
  Note over RT: peers keep messages in their Outbox; nothing is lost
  iOS->>App: protectedDataDidBecomeAvailable (first unlock)
  App->>RT: onAppState(ProtectedDataAvailable)
  RT->>KV: identity() → Present
  RT->>DB: open → start normal Background mode (scan with UUID filter, advertise, announce)
```
