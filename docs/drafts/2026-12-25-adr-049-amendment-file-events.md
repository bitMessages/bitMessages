# Draft: ADR-049 amendment 2, the fields of the file payloads

Status: draft of the core-engineer for the lead. It fills in §3 (what the four events carry) and changes one sentence of §4. The limits, the order
and the rule "content only over a direct link" stay.

## 1. An offer has a version
Send again makes a new key and may find the peer in any state. So FILE_OFFER also carries `version`(8): the time of the offer, higher than that of
the one before. The peer keeps the highest one. A new one starts the file anew (what came of the old one is deleted), except a file that is
whole already and has the same size and SHA-256: the peer answers FILE_COMPLETE at once.

| 0x20 FILE_OFFER | |
|---|---|
| 0x81 messageId(16), 0x82 senderSeq(4), 0x83 sentAt(8) | as in PRIVATE_MESSAGE |
| 0x84 name | 1..255 B UTF-8. The receiver cleans it as the sender does (path, control characters, marks that turn text); nothing left = malformed |
| 0x85 size(8) | 1..1 048 576; more is malformed. A higher limit needs a capability of its own |
| 0x86 sha256(32), 0x87 fileKey(32) | |
| 0x88 chunkSize(2) | 256..16 384 and a power of two, so that a stored block ends at a chunk |
| 0x89 version(8) | above 0 |
| 0x0D caption, 0x05 replyTo(16), 0x06 readUpTo(16) | optional, as for a photo |

## 2. Accept, decline, complete and cancel are events
Each goes through the Outbox like a reaction: it must arrive, once, also after a restart, and over relays. So each has
0x81 eventId(16) (acked by DELIVERY_ACK), 0x82 messageId(16), 0x83 version(8), 0x84 offer(8) (the version of the offer it is about), and:

| Code | More | From |
|---|---|---|
| 0x21 FILE_ACCEPT | 0x85 nextChunk(4) | receiver |
| 0x22 FILE_DECLINE | | receiver |
| 0x24 FILE_COMPLETE | | receiver |
| 0x25 FILE_CANCEL | 0x85 reason(1): 0 the user, 1 the offer is over (72 h, or its message was deleted); any other value counts as 0 | either |

- Each phone numbers its own events of a file with `version`; the other one applies only a higher one, so a late copy changes nothing. A newer event
  takes the place of one that is not acked yet, as with reactions.
- An event about another `offer` than the stored one is acked and changes nothing.
- An accept of an offer that is over is answered with FILE_CANCEL reason 1, so nobody waits for a file that cannot come.
- An event about a file whose message is gone here is acked and changes nothing: the FILE_CANCEL of the delete is on its way.
- After FILE_CANCEL of the sender the file cannot be asked for again; after the receiver's own cancel or decline it can, while the offer stands.
- All five go only to a peer with moreFeatures bit 8. The bit is not announced before the transfer and the screens are there.

72 hours: each phone counts them on its own clock, the receiver from the time the offer came.

## 3. Stored blocks (§4)
"Encrypted in blocks with a random key of its own": the nonce of a block is 4 random bytes and the block index, not the index alone, and the random
bytes stand before the block. A block that was torn by a crash is written once more, with the same key and index and maybe other bytes: with the
index alone that would use a nonce twice, and the cipher of Java refuses to.
