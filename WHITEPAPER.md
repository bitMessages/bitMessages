# BitMessage: how it protects your messages

**Protocol version 1, 30 December 2026.** This describes what the code does today, not what is planned. The app is in development, and **nobody outside the
project has audited it yet**. Do not rely on it where your safety depends on it.

## Summary

BitMessage sends messages from phone to phone over Bluetooth Low Energy, without the internet, a server or an account. Phones in between pass packets on, up to
7 hops. Private chats and groups are end-to-end encrypted: the phones in between carry packets that they cannot read. The Live area is public by design. It is signed,
but not encrypted.

| | Who can read it | Who can prove who wrote it |
|---|---|---|
| Private chat: texts, voice notes, photos, files | the two phones | only the two phones: private messages have no signature, so neither side can prove to others what was written |
| Group | the members | the members, by a signature |
| Live area | anybody the mesh reaches | anybody, by a signature |
| Your nickname and public keys | anybody the mesh reaches | anybody, by a signature |

## 1. Goals

- **Confidentiality.** Only the people in a chat can read it, also when strangers' phones carry it.
- **Authenticity.** Nobody can write in the name of somebody else.
- **Forward secrecy.** Somebody who takes the identity key from a phone cannot open private messages that were recorded from the air before.
- **No infrastructure to trust.** No server, no directory of keys, no account.
- **Little left behind.** What is stored is encrypted, and an emergency wipe destroys the keys first.

Not goals: hiding that you use the app, hiding who is near whom from somebody who listens to the radio, and protecting a phone that is unlocked in the hands of somebody else or
runs malware. A phone that is locked, but was unlocked since it was started, is protected by its system only: the app must be able to use its keys then.

## 2. Building blocks

| Job | Algorithm |
|---|---|
| Key agreement | X25519 (RFC 7748) |
| Signatures | Ed25519 (RFC 8032) |
| Encryption of messages, groups and files | ChaCha20-Poly1305 (RFC 8439) |
| Hash, key derivation | SHA-256, HMAC-SHA256, HKDF-SHA256 (RFC 5869) |
| Private sessions | `Noise_XX_25519_ChaChaPoly_SHA256` (Noise, revision 34) |
| Database | SQLCipher 4 (AES-256, HMAC-SHA512 for each page) |

The primitives are not ours. They come from CryptoKit on iOS, and from the platform and Bouncy Castle on Android, mostly through cryptography-kotlin; SQLCipher
brings its own. **The Noise handshake, HKDF, the group protocol and the packet format are our own code**, and on Android the loop of PBKDF2. The handshake is tested against a published test vector on both platforms. Keys and other secret random bytes come from the secure random generator of the system.

There is no protection against a future quantum computer: somebody who records packets today and has one later could open them.

## 3. Identity

At the first start the phone makes two key pairs: X25519 for key agreement and Ed25519 for signatures. They are your identity. There is no copy that another phone could use, so a lost phone is a lost identity. There is also no way to declare a stolen
identity invalid: whoever has the keys can pretend to be you.

```
fingerprint = SHA-256("bitmessage/fp/1" ‖ X25519 public key ‖ Ed25519 public key)
peer id     = first 8 bytes of the fingerprint
```

Every signature is made over a label of its own (`bitmessage/pkt/1`, `bitmessage/bind/1`, `bitmessage/verify/1`, `bitmessage/group-list/1`) and the data, so a signature made for one purpose cannot be used for another.

Phones announce themselves in signed packets, about every 15 seconds and at once to a phone that connects: nickname, both public keys, a growing number and three bytes that choose the avatar. A nickname is not unique and
proves nothing. The keys do.

## 4. The mesh

A packet is at most 1,024 bytes. Larger messages are cut into fragments. This part of a packet is not encrypted:

- the version, the kind of packet, its flags and the hop counter;
- the time by the sender's clock and a random packet number;
- the peer id of the sender and, for a private packet, of the recipient;
- the length, the part number of a fragment, and for a private packet the counter of the session.

A packet is passed on at most 7 times. A phone drops one that it has seen, or whose time differs by more than 15 minutes from its own. Broadcasts are signed, and a relay checks the signature before it passes
them on. The hop counter is changed on the way and therefore not signed; nothing about security depends on it alone. The open part of a private
packet is not authenticated either: a relay can change its time or addresses, but not the content, nor whom the session has proved to be the author.

## 5. Private chats

### 5.1 Handshake

Two phones run the Noise XX handshake, three messages with fresh keys. In messages 2 and 3, already encrypted, each side sends its signing key and a signature over the hash of this very handshake. The other side checks
the signature, and that both keys together give the peer id it is talking to. So taking over somebody's peer id needs the keys behind it, or about 2⁶⁴ tries to find others with the same 8 bytes. The checks of section 6 use the
whole keys.

The number of handshakes that a stranger can make a phone answer is limited, for each link and in total.

### 5.2 Messages

- Each direction has a key of its own. Every packet carries its counter in the open, since the mesh loses and reorders packets. The counter is the nonce and is never used twice with one key.
- A window of 1,024 counters drops repeated packets.
- The plaintext is padded, so that the packet has 256, 512 or 1,024 bytes. Messages that need several packets, and handshakes, are not padded: the length of a long message can be
  computed almost exactly.
- A phone makes new keys when it sends and the present ones are 24 hours old or have sealed 2²⁰ packets. Until that handshake succeeds the old keys stay in use, so a session can last longer than a day.
  Afterwards they open packets that are still on their way for one more minute.
- Session keys are only in memory. After a restart the phones shake hands again.

Texts, delivery and read marks, reactions, edits, deletions, voice notes and photos all go inside the session.

**Forward secrecy** is that of the session, not of each message: somebody who reads the memory of a running phone can open all packets of the present session, and for up to a minute of the one before it.
The app overwrites old keys with zeros as far as the system lets it; copies that the crypto libraries or the system made can stay longer. A session gets new keys after 24 hours of use. It protects what was recorded from the air. The messages that the phone still stores can be read with the key of its database.

### 5.3 Messages to somebody who is away

They wait in the Outbox of the **sender's** phone, for 72 hours. No other phone stores them, and they are encrypted for the session that exists when they are sent. There are no prekeys and no messages with weaker protection.

### 5.4 Files

A file goes only over a direct Bluetooth link, never over other phones. Its offer, inside the session, has a random key made for this offer and the SHA-256 of the file. Each chunk is sealed with that key and its index. The file is
shown only when the whole hash matches.

### 5.5 Photos

Before a photo is sent it is encoded anew, without the place, the time and the camera data of the original. A file is sent as it is, with everything in it.

## 6. Making sure who it is

The first time you meet somebody, the app trusts the keys it hears. Somebody between you could be a relay that gives each of you its own keys. Two ways to exclude that:

**QR code.** The code has both public keys, a one-time value and a signature. It changes every 30 seconds. The scanning phone answers inside the session, and only over a direct Bluetooth link that both ends have proved to
belong to this session. Then both phones show 8 characters, computed from both identities and the one-time value, and people compare them. They are computed slowly (PBKDF2-HMAC-SHA512, 200,000 rounds), so that finding
matching keys in the minute or two that a code is valid would take thousands of graphics cards. They are 32 bits, are never sent, and only protect you if you really compare them.

**Safety number.** 60 digits made from both identities, the same on both phones. Compare them in person or over a channel you trust.

If somebody gets new keys, they are a new person for the app and not verified.

## 7. Groups

Up to 50 members. A group message is **one** broadcast that every member can open, instead of one copy for each. This costs some protection compared with private chats, see 7.4.

### 7.1 Keys

The creator makes 32 random bytes for each *epoch* of the group and sends them to each member inside the private session with that member. For every member, a chain of keys comes from them:

```
message key    = HMAC-SHA256(chain key, 1)
next chain key = HMAC-SHA256(chain key, 2)
```

Each message uses one key, and the chain moves on. Each member keeps only the chains, not the 32 bytes. The creator keeps them until every member has confirmed, for about 72 hours at most; during that time they open the whole epoch.

**Every change of the members starts a new epoch.** Somebody who is removed gets no key of it, and somebody who is added cannot read what was written before. But each member goes on in the old epoch until the creator's phone has
given it the new key, and a removed person can still read what is written in that time.

### 7.2 Messages

Texts and replies are sealed with ChaCha20-Poly1305. The group, the epoch, the author and the counter are authenticated with them. The packet is signed by the author's identity, so one member cannot write in the name of another.

On the air a group packet shows the sender, the time, the size and a tag that changes every day. The counter is masked, and the
packets have the same three sizes as private ones. The name of the group and the list of its members are not sent in the open. But packets with the same tag belong to one group, so an observer learns which of the people who write are in it together.

The phones of the members keep the encrypted packets for 72 hours and give them to members who missed them, inside a private session.

### 7.3 Members

Only the creator adds, removes and renames. The list of the members is signed by the creator, and the id of the group contains the creator's fingerprint, so nobody else can sign one for it. If the creator's phone is
gone, the group goes on with the members it has, but then nobody can be added or removed. Everybody who is invited gets the list, with names and keys, before they join.

### 7.4 What groups do not protect

- A chain key taken from a phone opens the messages of that author from the first one that the phone has missed, up to the next epoch, also those it has received since. When nothing is missed, only the later ones.
- A removed person reads on until each member has the new key, see 7.1.
- The keys of a replaced epoch stay for 72 hours, so that late messages can be read.
- A creator who cheats could give two members different lists or keys.
- A member can always pass on what they read.

## 8. Live area

A public room for everybody around. Messages are signed, so nobody can write in your name, and **not encrypted**, so everybody the mesh reaches can read them and keep them. The app hides them after 24 hours and deletes them soon after.

## 9. On the phone

| What | How |
|---|---|
| Messages, contacts, voice notes, photos | in one database, encrypted with SQLCipher and a random 32-byte key |
| Files | encrypted in blocks with ChaCha20-Poly1305, each with a random key of its own that is in the database |
| Identity, group keys, the key of the database | encrypted with a key of the Android Keystore or the iOS Keychain that does not leave the phone |

- The keys can be used after the first unlock since the phone was started, also while the screen is locked. Otherwise it could not receive messages in your pocket. So a phone that has been unlocked once protects less than one
  that was just turned on.
- The database and the files are excluded from the backups of the system. On iPhone a small file with the encrypted keys can be part of a backup; the keys that open it stay in the Keychain of that phone and are not in it. There is no recovery: if the key of the database is lost, the app can only start over.
- To open or share a file with another app, a readable copy is made in the cache. It goes after the app has not been on screen for 10 minutes, or at the next start.
- A voice note that you are recording is a plain file in the app's own folder until it is sent or thrown away, and on Android so is a new photo from the camera until the chat has taken it.
- The text of a message in a notification is in the hands of the system.

**Emergency wipe.** Hold for three seconds, or press the title of Chats for long and let five seconds pass. The key of the database is destroyed first, then the identity and the group keys, then the files are deleted. If a step fails, the others still
run, and the app says so and tries again at the next start. If you choose to keep Saved text notes, they are copied to a store with a key of its own and come back.

Deleted data can remain in the flash memory, but encrypted and without its key. The wipe does not reach what you saved to or opened in other apps, nor the phones of the people you wrote to.

## 10. What an observer can learn

**Somebody with a Bluetooth receiver near you, or a phone that passes packets on, can see:**

- that you use BitMessage, your nickname, your public keys and your peer id. **The id does not change**, so somebody with receivers in several places can recognize you. This is the weakest point of the design;
- the peer ids of both sides of a private chat, the kind, time and number of their packets, and roughly how much they write;
- that a file is sent, and its size;
- who writes in the same group;
- everything in the Live area.

**They cannot see** what private and group messages, photos and files say, or the names of groups.

**They can prove** to others that your identity was active at a certain time: announcements, Live messages and group packets are signed with it, and whoever records them has them for ever. In a private chat this is true for the handshake, not
for the messages.

**They can** jam the radio, drop packets instead of passing them on, or flood the mesh. Limits for each neighbor and sender keep one phone from taking all the capacity, but no radio network can prevent jamming.

There is no server, so there is no central place that knows all contacts. For the same reason nobody can block an attacker for everybody: blocking works on your phone only.

## 11. Known limits

1. No independent audit yet.
2. The peer id is permanent and can be tracked.
3. No protection against quantum computers.
4. Private sessions have forward secrecy for each session, not for each message; groups have less, see 7.4.
5. The length of long messages, the times and the two sides of a chat are visible, and signed packets are lasting proof that you were there.
6. A relay that copies Bluetooth traffic between two places in real time can make a distant phone look near during verification. Comparing the 8 characters protects against false keys then.
7. The first contact is trusted until you verify it.
8. A stolen identity cannot be declared invalid.
9. A person removed from a group can read on until each member has the new key.
10. Old keys are overwritten in memory, but copies made by the crypto libraries or the system can stay in the running app for a while.

## 12. Read further

The code is the reference: `core/crypto` (Noise, signatures, group keys), `core/protocol` (sessions), `core/messaging` (delivery, groups, files), `core/vault` (key storage), `core/database` (encryption at rest).

- [Wire format](docs/architecture/05-wire-format.md) and [group packets](docs/architecture/05-group-packets.md), byte by byte
- Decisions with their reasons: [Noise XX](docs/architecture/adr/004-noise-xx.md), [identity in the handshake](docs/architecture/adr/029-identity-in-handshake.md),
  [verification](docs/architecture/adr/013-verification.md), [groups](docs/architecture/adr/061-groups.md), [database](docs/architecture/adr/006-database-encryption-deferred.md),
  [wipe](docs/architecture/adr/039-wipe-interim.md), [peer id and privacy](docs/architecture/adr/018-peer-id-and-announce-privacy.md)
- [Privacy policy](PRIVACY.md)

**Found a mistake or a weakness?** Write to kotlinyet@tuta.io, and please do not open a public issue for a security problem.
