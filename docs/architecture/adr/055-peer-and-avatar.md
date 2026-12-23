# ADR-055: One peer entity, a generated avatar, and the name "nick #CODE"

Status: **Decided** 2026-12-22 (Ruslan). Parts A (types, storage), B (the avatar in the
announce) and C (one writer stores what others announce) are implemented; no screen shows it yet. Amends [ADR-016](016-avatar-sharing.md),
[ADR-018](018-peer-id-and-announce-privacy.md) and §5.5 ([05-wire-format.md](../05-wire-format.md)).

## Context
The same person lives in four places that know nothing of each other: the `peer` table, whose nickname nobody writes;
the string `peerCode` of the chat models; `LiveAuthor` with its `PeerKey`; and the announce cache of the mesh, which
forgets every name at a restart. The colour is computed in several places, and the profile opens by `ChatId`.

`PeerId` is the first 8 bytes of the fingerprint (ADR-018) and `PeerKey` is the hex of the first 16. They are one person
under two types.

The design (canvas, page 14) replaces the initials by an avatar that everyone picks and every phone draws by itself.

## Decision

### 1. The peer in the domain
`core:domain`, package `domain.peer`: `PeerId`, `Peer`, `PeerName`, `Avatar`, `AvatarSeed`, `PeerRepository`.

- The domain `PeerId` and `transport.PeerId` hold the same 8 bytes, big-endian. There are two types because features see
  only the domain and the domain sees no module. One pair of functions, `toDomain()` and `toTransport()`, lives in
  `core:data`; nothing else converts.
- `PeerKey` and `LiveAuthor` go. The Live area keeps the 16-byte fingerprint in its rows; the peer is its first 8 bytes.
- `ChatKind.Private(peerCode)` becomes `ChatKind.Private(peer: PeerId)`. The profile opens by `PeerId`.
- **Known** is the rule of `KnownPeers`: the user wrote in the private chat; a contact, a verified key and a group member
  join with their storage. **A `peer` row does not make a peer known**: every session makes one.
- `toString` of `PeerId` and `Peer` prints no id and no name (§9.2).

### 2. The name
- Always "nick #CODE"; "#CODE" while no nickname is known. Shown always, not only when two nicknames are equal: else a
  name would change when a second Alex comes near, and a copy would look like the original.
- CODE is the first 2 bytes of the `PeerId` in upper-case hex. It comes from the key, never from a packet.
- **The code is a separate element in a style of its own** (Ruslan), muted and monospaced, on every screen that shows a name,
  never part of a string with the nickname. A tail of the
  form `#XXXX` (4 hex digits) is cut from a received nickname, so "Alex #3F2A" of another key cannot be read as a code.
  The end is read as a person sees it: any Unicode space, invisible characters, combining marks and punctuation after the
  code do not hide it, and wide forms and common look-alikes of "#" and A to F count (`NicknameTail`). That list cannot be
  complete; the separate element is what a reader can rely on.
- **"#" is not allowed in a nickname** (Ruslan, 2026-12-22). `Nickname` in the domain has the rules, for two cases:
  - what you type: brought to NFKC, control and format characters (category Cf, the bidi controls first of all) removed
    except U+200D and U+200C, then refused with "#", empty, or
    over 32 bytes;
  - what a peer sent, or an older build stored: the same cleaning, then the tail is cut and every other "#" removed. Your own
    old nickname with "#" is announced repaired, never held back: else you would vanish from the area after an update.
    When nothing is left of it ("#3F2A", "#cafe") the announce says "#", which every phone shows as no name: your code alone.
  - NFKC makes "＃" and wide digits plain ones; "♯" and "⌗" become "#" too, so "C♯" is refused like "C#"; digits of other scripts count as digits of a code. The two
    joiners stay (Ruslan): emoji of joined parts and Persian need them. They can sit unseen in a name, as in a copy of
    "Alex"; the code tells the two apart, and the search for a tail looks through them.
- **The code is 16 bits. It tells peers apart; it is no proof of identity.** A key with a wanted code takes about 65 000
  tries. Only verification (ADR-013) proves who it is, and no text of the app may say otherwise.
- `PeerName` is one type for you and for others. It moves from `feature:chat` to the domain. Screen readers say
  "Alex, fingerprint starts with 3F2A".

### 3. The avatar seed
Three bytes. The picture is never sent; every phone draws it from the same tables.

| Byte | Bits | Meaning |
|---|---|---|
| 0 | 7-6 | version, 0 now |
| 0 | 5-4 | kind: 0 shape, 1 emoji, 2 letter, 3 reserved |
| 0 | 3-0 | reserved: send 0, ignore on read |
| 1 | all | shape 0-79 or emoji 0-79; for a letter send 0, ignore on read |
| 2 | all | colour 0-27 |

`00 0C 03` is Asterisk on soft Moss, `10 05 01` the fox on soft Apricot, `20 00 12` the first letter of the nickname on deep
Graphite.

**The default** comes from the `PeerId`, which is known even before the keys are:

```
h      = SHA-256("bitmessage/avatar/1" ‖ PeerId, 8 B big-endian)
shape  = (h[0] × 256 + h[1]) mod 80
colour = (PeerId byte 0 mod 8) + 8 × (h[2] and 1)
```

It is computed in `core:crypto`, with these vectors in the common tests (JVM and iOS):

| PeerId | Seed |
|---|---|
| `0000000000000000` | `002E00` |
| `3F2A9C1E77B0D45A` | `00220F` |
| `FF2A123456789ABC` | `002C0F` |
| `8000000000000000` | `001C08` |
| `0102030405060708` | `001E01` |
| `FFFFFFFFFFFFFFFF` | `00350F` |

`mod 80` never changes, also when there are more shapes: else everybody's default would change.

**The default is drawn** for a version other than 0, kind 3, an index or a colour this build does not know, and a letter
without a nickname. `core:data` resolves this once: `Peer.avatar` is always an avatar that can be drawn. The app never
crashes on a seed and never draws an empty circle. The stored seed stays as received, so an update of the app shows
what this build cannot.

### 4. In the ANNOUNCE
- New optional TLV **0x05 `avatarSeed`**, 3 bytes, under the same signature as the nickname. A build without it skips it.
  It is always sent, the default too.
- **A length other than 3 is ignored and the announce is accepted.** `Tlv.readAll` rejects the whole payload when a value
  is over its limit, so the limit of 0x05 is the largest TLV length and the length is checked afterwards.
- **An announce is the whole state of its sender.** A newer one without 0x05, or with another length, means "no choice":
  the stored seed becomes NULL and the default is drawn. An old choice is never kept beside a newer announce.
- A new avatar sends an announce at once with the next sequence, as a new nickname does.

### 5. Colours
- The avatar has its own palette of 28 colours (`AvatarPalette` in `core:resources`), the same in the light and the dark theme.
- **`IdentityColors` stays** for the text of a name and for photo placeholders. The colour of a name is
  `PeerId byte 0 mod 8`. Nobody can choose it, so a name cannot be painted like another one.

### 6. Storage
Migration `8.sqm`, schema 9:

| Column | Meaning |
|---|---|
| `peer.announce_seq INTEGER` | the sequence of the announce the nickname and the avatar came from |
| `peer.avatar_seed INTEGER` | the 3 bytes of that announce, unchecked; NULL when it had none and before the first |
| `identity.avatar_seed INTEGER` | your choice; NULL = the default of your key |
| `live_message.avatar_seed INTEGER` | the author's seed when the row was written, like `sender_name` |

SQLite cannot change a CHECK in place, so `live_message` is copied into a new table. The copy also takes what the Live area v2
needs, to do this once: `hops INTEGER` (only with a sender) and the status `NOT_SENT` (only without one); see ADR-046.
`trust`, `blocked` and `favorite` come with M5 and their first reader; until then the domain says false.

### 7. One writer
One owner in `core:messaging` takes every announce the protocol side accepted (ADR-033 §3). It replaces `PeerNicknames` of the
closed PR 40.

1. **It writes only a change.** Announces come every 15 s from every neighbour. The row is written when the nickname or the
   seed differs, and then with the sequence:
   `... WHERE peer_id = ? AND (announce_seq IS NULL OR announce_seq < ?)`. An old announce can therefore never undo a
   newer name. A sequence that brought no change is not stored at once; the mesh's own check keeps the highest one in
   memory (ADR-033) and drops what is older.
2. `last_seen` is written when the peer leaves the range and at most every 5 minutes while it stays, **and the highest
   sequence with it**: else, after a restart, a recorded announce from between two equal ones could bring an old name back.
3. With no `peer` row, the announce goes to a cache in memory of 256 peers, least recently used out first. Strangers of the
   Live area are never stored, so throwaway keys can fill neither the database nor its write queue.
4. **When a row is made, the owner fills it from the cache**, without waiting for the next announce.
5. **A row belongs to one key.** The peer id is only 8 bytes of the fingerprint, so the first announce also gives the row the
   whole 32 bytes, and an announce of another key with the same 8 bytes changes nothing after that. A handshake is the
   stronger proof: if its key is another one, it takes the row, and the name, the avatar and the sequence of the first key go.
   "Proven" therefore means that `noise_key` is there; a fingerprint alone may come from an announce. The mesh keeps the first
   key until the app starts again, so the name of the second one comes only then; it takes about 2^64 tries to get there.
6. **Strangers go** (Ruslan, 2026-12-22). Every session makes a row and a chat (ADR-029), so without a rule everybody who was ever
   near would stay for good, now with a name and an avatar. 30 days after `last_seen` the peer goes together with the chat, when
   the user never touched that chat: `chat.touched` (schema 11, `10.sqm`) is set for good when the user opens it, with any message
   in or out, and by pin, archive and mute. Chats from before that schema count as touched when they hold or held a message, were
   opened from the Live area, or are pinned, archived or muted. The others are taken as untouched, and their 30 days begin with the update;
   `last_seen` itself is not changed. No date is stored for that, because a phone with a wrong clock would delete too early: the
   sweep counts the days on which the app ran, and deletes nobody, new strangers included, before that wait is over. So after
   the update it can take longer than 30 days, never shorter. The same wait starts again when more than 2 days,
   forward or back, lie between two sweeps: a wrong clock and a phone that was off look the same, and skipping one sweep would only
   move the deletion to the next one. Somebody who opens the app rarely keeps strangers longer; that is the safe side. The sweep
   also asks that the chat has no message, whatever `touched` says.
   A peer that is near stays. So does one whose key the user has verified, and a contact (both come with M5), also without a
   message; and a blocked one, or the block would end. A handshake is not "verified" here. Who comes back later is new.

The Live area shows the current name of a peer it can look up, else `sender_name` and `avatar_seed` of the row. The code always
comes from the key.

### 8. Drawing
One table in `core:resources`: per shape up to 4 paths on a 100-unit grid, drawn with Compose's `PathParser` on both platforms.
Emoji use the system font at 56 % of the size; the letter is the first of the nickname, upper case, weight 600, at 46 %. The edge
is 1 dp: 6 % black on soft colours in the light theme, 16 % white on deep ones in the dark theme. `PeerAvatar` replaces the
initials.

**The tables below are part of the protocol.** An index never moves, goes or changes its meaning. New entries come at the end.

| Shapes | |
|---|---|
| 0-9 | Pebble, Diamond, Peak, Hexagon, Drop, Leaf, Heart, Crescent, Sparkle, Star |
| 10-19 | Burst, Sun, Asterisk, Hourglass, Pinwheel, Compass, Trefoil, Flower, Bloom, Rosette |
| 20-29 | Blossom, Ring, Target, Planet, Stripes, Waves, Zigzag, Chevrons, Rainbow, Signal |
| 30-39 | Equalizer, Bolt, Five, Triad, Halo, Cluster, Checker, Tiles, Pixel heart, Quilt |
| 40-49 | Smile, Wink, Ghost, Cat, Bot, Sprout, Mountain, Fish, Cloud, Snowflake |
| 50-59 | Pine, Mushroom, Flame, Cactus, Paw, Feather, Crown, Gem, Key, Anchor |
| 60-69 | Umbrella, Bell, Mug, Kite, Cube, Spiral, Infinity, Hash, Half, Quarters |
| 70-79 | Cycle, Links, Owl, Bird, Bunny, Bear, Frog, Fox, Butterfly, Snail |

| Emoji | |
|---|---|
| 0-9 | 😀 😎 🤓 🥳 😺 🦊 🐻 🐼 🐨 🐯 |
| 10-19 | 🦁 🐸 🐵 🐧 🦉 🐙 🦋 🐝 🐢 🦖 |
| 20-29 | 🐳 🐬 🦄 🐲 🌵 🌲 🍀 🌻 🌸 🍄 |
| 30-39 | 🌙 ⭐ 🌈 🔥 ❄️ 🌊 ⛰️ 🌋 🍉 🍋 |
| 40-49 | 🍒 🥑 🍕 🍩 🧁 ☕ 🚀 🛸 ⚓ 🎈 |
| 50-59 | 🎧 🎸 🎲 🧩 🔭 💡 🔑 🧭 📡 🛰️ |
| 60-69 | 🎯 🪁 👾 🤖 🐶 🐰 🐹 🦔 🦩 🦜 |
| 70-79 | 🐞 🦀 🌴 🌷 🍓 🍑 🥨 🎨 🪐 🏕️ |

| Colour | Name | Circle | Glyph |
|---|---|---|---|
| 0 | soft Rose | `#ffbac2` | `#41141d` |
| 1 | soft Apricot | `#ffbe91` | `#3c1b00` |
| 2 | soft Mustard | `#decc79` | `#2a2400` |
| 3 | soft Moss | `#aad8a1` | `#082a09` |
| 4 | soft Teal | `#8cdad2` | `#002926` |
| 5 | soft Sky | `#9ad3f6` | `#002738` |
| 6 | soft Iris | `#c3c8ff` | `#1a2049` |
| 7 | soft Orchid | `#edbcf2` | `#35183c` |
| 8 | deep Rose | `#ac465a` | `#fff4f4` |
| 9 | deep Apricot | `#a25300` | `#fff4ef` |
| 10 | deep Mustard | `#6d5e00` | `#fef6de` |
| 11 | deep Moss | `#206c24` | `#f0f9e9` |
| 12 | deep Teal | `#006a64` | `#ebfaf7` |
| 13 | deep Sky | `#007098` | `#eff8ff` |
| 14 | deep Iris | `#5360bc` | `#f7f5ff` |
| 15 | deep Orchid | `#904d9f` | `#fff3fb` |
| 16 | soft Stone | `#dfcfbf` | `#2b2218` |
| 17 | soft Mist | `#d3d7e0` | `#1d242c` |
| 18 | deep Graphite | `#3a3e45` | `#ededf4` |
| 19 | deep Umber | `#6b4834` | `#ffede5` |
| 20 | soft Coral | `#ffbcac` | `#41160c` |
| 21 | soft Lime | `#c4d389` | `#1f2700` |
| 22 | soft Ocean | `#8ed7e6` | `#00282e` |
| 23 | soft Violet | `#d7c2ff` | `#2a1c45` |
| 24 | deep Coral | `#ac4a32` | `#fff4f2` |
| 25 | deep Lime | `#586b00` | `#f7f8e3` |
| 26 | deep Ocean | `#007382` | `#ebf9fc` |
| 27 | deep Violet | `#7656b5` | `#fbf4ff` |

### 9. Not here
- **Photos** come after the beta, only to contacts and inside Noise. `avatarHash`, AVATAR_REQUEST and AVATAR of ADR-016 stay
  reserved for them.
- **Groups** (M6) get their own seed in the signed group data, changed by an admin:
  `h = SHA-256("bitmessage/avatar/group/1" ‖ groupId)`, shape as above, colour `(h[2] × 256 + h[3]) mod 28`. ADR-012 takes the
  field then.
- Status text, and your own name for a contact.

## Alternatives
- One `PeerId` in `core:common`: it touches 84 files of the radio and brings the wire into the domain.
- The default from a public key: there are two keys, and the `PeerId` is known earlier.
- The code only when nicknames are equal: see §2.
- Strangers in the database: an open door for a flood of throwaway keys.

## Consequences
- An ANNOUNCE grows by 5 bytes. The avatar is public, as the nickname is.
- The tables of shapes, emoji and colours cannot be cleaned up later.
- Emoji look like the phone's own font, so they differ between platforms.
- Tests: the vectors on both platforms; an announce without 0x05 and with 0x05 of length 0, 2, 4 and 200; an older sequence
  after a newer one; a flood of 1 000 strangers writes nothing; 100 equal announces write once; a row made after the announce
  has its name; `8.sqm` against a fresh schema, with foreign keys on.

## Order
| Part | Branch | Content |
|---|---|---|
| A | `peer/domain` | the types, the default seed, `8.sqm`, the DAO, `PeerRepository` over the database |
| B | `peer/announce` | TLV 0x05, sending and reading, your own avatar in the identity |
| C | `peer/writer` | the one writer and its cache, `ChatKind.Private(peer)` |
| D-G | `peer/avatars-ui` | tables and `PeerAvatar`; the chat list, the header, the profile and search; Live; the picker |
