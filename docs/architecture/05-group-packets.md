# Packets and keys of groups (ADR-061)

Status: in code since 2026-12-29. No external crypto review yet: it is due before release 1.0 ([12-milestones](12-milestones.md)). Byte order big-endian, TLV rules of [05-wire-format](05-wire-format.md) §5.4.
"Differs" marks what ADR-012 or ADR-061 says otherwise; the list is at the end.

## 1. GROUP_MESSAGE, packet type 0x20

A signed broadcast (header 30 B, signature 64 B). Payload:

| Field | Size | |
|---|---|---|
| groupTag | 8 | `HMAC(tagKey, day)[0..8]`, day = the packet's own `timestamp` / 86 400 000 as 8 B. Tells the members the group and the epoch |
| head | 12 | `chain(1) counter(4) lacks(7)`, XOR `HMAC(headKey, sender(8) ‖ timestamp(8) ‖ packetId(8))[0..12]` |
| ciphertext | n + 16 | ChaCha20-Poly1305 of `length(2) ‖ inner ‖ zeros` |

- The whole packet has 256, 512 or 1 024 B, the smallest that fits, flag PADDED. Room for `inner`: **124, 380, 892 B**.
- `chain`: 0 content, 1 state. Another value: dropped.
- `lacks`: indices of up to 7 members a repeat is for, 0xFF for none. The first sending has seven 0xFF, so a repeat has the same size and look.
- **No epoch and no sender index in the open** (differs). The tag names the epoch, the header names the sender. The author is always the `sender` whose signature
  holds, so nobody can claim another one's index.
- **The signature** is the one of the header (ADR-032): it covers sender, timestamp, packetId, tag, head and ciphertext. Relays check it with the sender's announce, as
  for LIVE_MESSAGE, and need nothing else of this table. Members check it again with the signing key in their list of that epoch.
- What a relay still sees: who sends how much and when, and that a repeat has the same ciphertext as the packet before. It cannot tell texts from "what I have"
  by a field, only guess by size and time.

### Inside: a kind byte, then TLV

| Kind | Name | Chain | Fields |
|---|---|---|---|
| 0x01 | TEXT | content | `81` sentAt(8), `82` text, `03` replyTo(16), `04` part(2: index, count 2..6) |
| 0x81 | JOINED | content | `81` sentAt(8) |
| 0x82 | LEFT | content | `81` sentAt(8) |
| 0x83 | HAVE | state | `81` entries: index(1) counter(4) for each author; the sender's own index: see below |
| 0x84 | CALL | state | `81` callId(8), `82` seconds(4), `83` index(1) of each member in the call, the host included; nobody: it is over. Said by the host 300 ms after a change and every 20 s, counts for 60 s, never stored or handed over (ADR-065) |

- Every content kind may have `06` skipped(2 B, 1..1 040): the so many counters before this packet were never used (§3, start). Receivers count them as had.
- **Unknown kind:** counted as had. Below 0x80 it is content and shown as "needs update"; from 0x80 on it is skipped in silence. An inner part that does not decode counts as had
  and shows nothing.
- **A long text:** its parts have counters in a row, shown when all are here. `81` and `03` are in part 0 only. The cut is between bytes,
  and the text must be UTF-8 of at most 4 096 B when joined. 4 096 B need 5 parts.
- **The message id is not sent.** It is `SHA-256("bitmessage/group-id/1" ‖ groupId ‖ epoch(4) ‖ author's fingerprint(32) ‖ counter(4) of part 0)[0..16]`. A member cannot give a
  message the id of another one's, which would make phones that lack the other one drop it.
- **HAVE** speaks only of the epoch it is encrypted in. The counter is the one up to which nothing is missing. Up to 24 authors fit 256 B, 75 fit 512 B, 177 fit 1 024 B; with more authors
  the ones that changed go first. Of two HAVEs of one member the higher state counter wins. A counter in it never goes down.
- **In a HAVE the entry of its own sender** says something else: "nothing of mine up to this counter can be had any more". Left out when nobody needs it. Without any entry a HAVE says "nothing yet".
  In SYNC_INVENTORY the own entry is what this phone wrote, as for everybody.
- **A HAVE is a flood and ends after 7 relays**, while texts go on from neighbor to neighbor (§5): "Delivered to N" can stay lower than the truth. Not healed in this version; later a phone could hand on the last HAVE packet
  of each member in SYNC_DATA, without a new layout.

## 2. Keys

`K`: 32 random bytes from `RandomBytes`, one for each epoch. HKDF-SHA256 (RFC 5869), all outputs one block:

| Key | |
|---|---|
| `prk` | `HMAC("bitmessage/group/1" ‖ groupId(16) ‖ epoch(4), K)` |
| `tagKey`, `headKey` | `HMAC(prk, "tag" ‖ 01)`, `HMAC(prk, "head" ‖ 01)` |
| `keyCheck` | `HMAC(prk, "check" ‖ 01)[0..8]` |
| first chain key | `HMAC(prk, "content" ‖ index(1) ‖ fingerprint(32) ‖ 01)`, with `"state"` for the other chain |
| message key, next chain key | `HMAC(ck, 01)`, `HMAC(ck, 02)`, as ADR-012 |

- Counters start at 1 for each chain and epoch. Nonce: the Noise form of the counter; the key is used once anyway.
- **AEAD additional data:** `"bitmessage/group-msg/1" ‖ groupId(16) ‖ epoch(4) ‖ index(1) ‖ fingerprint(32) ‖ chain(1) ‖ counter(4)`. Not the tag, so that a repeat on the next day keeps its ciphertext.
- **Only the creator hands out `K`.** For somebody who joins late from an invitation the other members do nothing, also when the creator is away for long: an invitation without the creator's
  own session is none. Nobody should add that as a repair.
- `K` and `prk` are erased when both chains of every member are made. The creator keeps `K` until every member confirmed the epoch, 72 h at most.
- An epoch that was replaced stays 72 h, at most 8 of them for a group; then its keys go.

## 3. Chains: far counters, crashes

- **No store of skipped keys** (differs). For each author and epoch a phone keeps one chain key, the one behind the counter up to which nothing is missing, and `group_seen` for what came beyond it.
  A message in a gap is opened by hashing from there. 36 B for each author instead of up to 2 048 keys in the key store.
- **For the crypto review:** with one chain key at the gap, a key store taken within the 72 h of a gap opens everything of that author after the gap, not only the missing texts. We take that: the phone it is
  taken from has the ciphertexts for 72 h and the texts themselves in its database.
- **No turn of the engine hashes more than 1 024 steps** of the chains of others: a packet handed over in a session, what waited for Join and the way behind a gap that was given up each go on in the next
  turn. A counter counts only once its packet was opened: before Join one over 1 024 is dropped, and what is thrown away unopened moves nothing.
- **At most 1 024 steps** from that place. A counter beyond it is dropped and counted; it comes again by sync, which goes in the order of the counters. Hashing starts only after the signature
  held, and nothing is stored before the AEAD opens. A member that lies costs 1 024 HMACs for each packet, and its share is 2 packets a second.
- A gap older than 72 h is given up: the chain moves behind it, to the oldest packet of that author that is here.
- **A gap that nobody can fill.** Somebody away for over 72 h lacks text 5, which is nowhere any more, and gets text 6. When a HAVE stops below the oldest own packet that is still kept, its author puts that place into its next
  HAVE, at most once a minute. Receivers count everything of this author up to there as had, and the tick for text 6 comes. Only the author can say it, so a lie costs only the liar's own texts. More than 65 536 ahead is ignored, more than
  1 024 at most once an hour. For text 5 too the author then hears "had". So before it says the floor it stores the texts below it as lost for every member who lacks them (`group_lost`), and they never show as delivered to them. Two cases stay. A member who gave the gap up before the author heard of it still shows as delivered. And a member who has the text, but whose word of it did not reach the author before the floor was said, stays "not delivered" for ever, as from then on nobody can tell the two apart. To wait with those who are out of reach does not work: two parts of a mesh that meet carry the floor to somebody whom the author does not see yet, and a text they lack then showed as delivered in every run of the simulation. A missing tick is better than a false one.
- **One far jump.** Who was away for more than 72 h while an author wrote over 1 024 texts finds the missing ones in no cache, and would never reach the next one, above all when the creator is
  gone and no new epoch comes. So with a gap that was given up, or an author not heard for 72 h, one packet may be up to 65 536 steps ahead: at most once an hour for each author, on a background dispatcher, stored only if the AEAD opens.
- **Own chain:** the key 16 steps ahead is in the key store before the first of the 16 counters is used. Then one transaction with text, counter and ciphertext, then the radio. A repeat sends the
  stored ciphertext and never encrypts again. The unused ones after a start are named with `skipped`, else no HAVE could pass them.
- **An own text deleted before it was given to a link** does not go out. That a packet is given to a link is stored before it is. The keys of the old counters are gone, so the own texts after it, which did not go
  out either, are encrypted anew under later counters (and get other ids); the first of them, or the next own packet, names all counters from the deleted text on as `skipped`. When a later text went out
  already, or over 1 040 counters would be skipped, the deleted text goes out all the same: a gap nobody can name would hold up the ticks of everything after it for 72 h.
- **The next own counter after a start** is the highest of: the reserved one, the last own one in the database + 1, and what HAVEs of members say of us + 1. A key store that is older than the database (restored, or a
  write that did not reach the disk) must never encrypt a second text with one key. A write that threw may be there all the same: its counters are never given out again, but skipped. A chain that is behind is hashed forward. A HAVE may move it by at most 1 024, once for each epoch and start: a member that
  lies costs us that much and no more.

## 4. The list, signed by the creator

- `groupId = SHA-256("bitmessage/group-new/1" ‖ creator's fingerprint(32) ‖ nonce(16))[0..16]`. It names its creator: nobody else can sign a list for it, nor make a group with the id of one you have.
- **Entry:** `index(1) since(4) noiseKey(32) signingKey(32) length(1) nickname(1..32)`, sorted by index. The creator has index 0. `since`: the revision that added this person. A free index may be used again.
- **Revision(4):** one more for every change, also a new name or avatar. **Epoch(4):** one more for every change of the members. Both start at 1.
- `listHash = SHA-256(length(1) ‖ name ‖ avatar(3) ‖ count(1) ‖ entries)`
- **Avatar:** the seed of ADR-055 §3, chosen by the creator. `FF FF FF` = nothing chosen: every phone draws the default, `h = SHA-256("bitmessage/avatar/group/1" ‖ groupId)`,
  shape `(h[0] × 256 + h[1]) mod 80`, color `(h[2] × 256 + h[3]) mod 28`. Also for a seed this build cannot draw; the three bytes are kept as they came
- **Signature:** Ed25519 of the creator over `"bitmessage/group-list/1" ‖ groupId(16) ‖ revision(4) ‖ epoch(4) ‖ keyCheck(8) ‖ listHash(32)`.

## 5. Between two members, inside Noise

Taken only from the creator's own session: 0x30, 0x31. From a joined member of the group: 0x32, 0x33. Everything else: dropped, counted.

| Code | Name | Fields |
|---|---|---|
| 0x30 | GROUP_INVITE | `81` eventId(16), `82` nonce(16), `83` revision(4) epoch(4), `84` name (1..48), `85` K(32), `86` entries (up to 128), `07` more entries, `88` signature(64), `09` joined (bitmap by index, 1..32 B), `8A` avatar(3) |
| 0x31 | GROUP_KEY_UPDATE | `81` eventId(16), `82` groupId(16), `83` revision(4) epoch(4), `84` keyCheck(8), `85` listHash(32), `86` signature(64), `07` base revision(4), `08` K(32), `09` name, `0A` added entries, `0B` removed indices, `0C` joined, `0D` avatar(3) |
| 0x32 | SYNC_INVENTORY | `81` groupId(16), `82` flags(1: bit 0 "answer with yours"), `83` for each epoch: epoch(4) count(1) and entries as in HAVE; at most 8 epochs |
| 0x33 | SYNC_DATA | `81` packets: length(2) and a whole GROUP_MESSAGE packet, up to 8 KiB together |
| 0x34 | GROUP_ANSWER (new number) | `81` eventId(16), `82` groupId(16), `83` revision(4) that this phone has, `84` answer(1): 1 declined, 2 "send me the whole list" |

- **0x31 has three uses:** members changed (K, base, added, removed), a new name or avatar (base, one or both of them, no K), **you are out** (no base and no K). The last one is how a removed phone hears of it; its signature proves it.
- A phone applies a change to its own list and compares `listHash`. If the base is not its revision or the hash differs, it stores nothing and answers 2; then the creator sends 0x30, which a member takes without a question.
- **A list follows the one that is here:** index and `since` that are known must have the same keys, fingerprint and name, and a stay that ended does not come back; somebody new has a `since` above the
  revision that is here. Otherwise the list is refused, as what the creator signed would differ from what the phone goes on using.
- **An answer 2 names the revision the member has.** When it is newer than what the creator knew and older than the current one, the creator sends the difference from there, not the whole list.
- **What an answer of a member can cost the creator:** "send me the whole list" is followed once in 5 min for each person. An answer with a higher revision makes a new epoch only from somebody who joined, once an
  hour for each. A "declined" with a revision below their `since` is from before they were added again: confirmed, nothing else.
- **Before Join** a phone takes a changed list once in 10 s and writes no lines but the question. The ninth epoch goes when a new one comes, not only at the sweep.
- **A blocked creator** is not heard about a group this phone is not in, also one it was taken out of.
- 0x30, 0x31 and 0x34 are confirmed with DELIVERY_ACK of their eventId, after they are stored. The creator goes on by the state of each person ("has revision n"), so several changes to
  somebody who is away become one message.
- Who comes back after `K` was erased: the creator makes a new epoch, at most one in an hour for this reason.
- Sizes: an entry is at most 102 B, 50 members 5.1 KB in 6 fragments. A change with one person is one packet of 512 B.
- SYNC_DATA goes in the order of the counters, and begins behind the author where the last answer to this phone was full: a gap that stays would fill every one. A packet in it is checked as one from the air, except for the 15 min; older than 72 h is dropped. Not acked: what is missing shows in the next inventory.

**moreFeatures bit 10** (`PeerCapabilities.GROUPS = 0x40000`): "0x20 as here and 0x30 to 0x34". Only people whose last handshake had it can be invited; the bits of it are stored with the peer. GROUP_ACK 0x21 is not used and stays reserved.

## 6. What stops

| Attack or fault | Stopped by |
|---|---|
| A former member plays an old list | 0x30 and 0x31 only from the creator's session, and the revision must be higher than the stored one |
| Two epochs or two lists with one number | the first one stays: same revision, another signature content: dropped, counted, answer 2 at most once an hour |
| The creator's phone from an older state | its lower revision gets answer 2 with ours; it goes on from the highest it hears. Only an answer of a member in its list counts, and one step of at most 1 000 |
| The creator's phone set up from nothing | another identity, so another person: the group stays as it is |
| A member claims another one's index | there is no index to claim |
| A member repeats the packet of another one, changed | the signature |
| Somebody who is no member sends with the tag | the tag gives no key: the signature is of nobody in the list. Dropped before any hashing |
| A group id made to collide | the id contains the creator's fingerprint; a second creator needs 2^128 work |
| An invitation without you, with you twice, with you as creator | malformed: your fingerprint must be there once, not at index 0; no fingerprint, peer id or index twice; the creator of the session is index 0; every key 32 B |
| Garbage list | at most 255 entries; the size is checked before anything is read; nothing is stored before the signature holds |
| Many invitations | at most 20 open ones, 3 of one creator; from a blocked person none |
| Declined and asked again | the answer is kept with your `since` (of the newest 500 groups): a later list with the same `since` does not ask, being added anew does |
| Huge counters, floods | 1 024 steps, the sender's share, at most 10 000 stored packets of a group (about 10 MB, the oldest go), 1 000 before Join |
| A wrong "what I have" | it can only hurt the liar: others stop repeating to it. It says nothing about third persons |

**Not stopped, as in ADR-012:** a member can hand on what it reads; a creator can give two members different keys or lists (they then do not read each other; `keyCheck` shows it only if they compare).

## 7. What differs from the ADRs (all confirmed)

1. No epoch and no index in the open part; counter, chain and `lacks` are masked. One HMAC for each packet, 7 B more than the open fields. Without the mask relays can read "text or what I have" and how many texts somebody wrote. The simpler choice is to leave them open and say so in the ADR.
2. No skipped keys; one chain key at the first gap, 1 024 steps.
3. Message ids are computed, not sent.
4. Revision beside the epoch, because a rename has no new epoch.
5. New number 0x34 GROUP_ANSWER. ADR-061 lets who declines tell the creator, and there is no packet for it.
6. A new epoch for who comes back after 72 h.
7. HAVE fits 24 authors in 256 B, not 25.

## 8. For the radio-engineer

- 0x20 is relayed as 0x03: known announce, signature, the sender's share, the seen-set, TTL 7. Bigger packets (up to 1 024 B) are the difference.
- The router hands members the decoded packet with its raw bytes, as sync needs them, and has a call to send a payload of type 0x20 signed anew.
- An unknown sender (no announce yet) is dropped as today and heals with the repeat.
