# 6. Storage

Plain SQLDelight in this phase ([ADR-006](adr/006-database-encryption-deferred.md)). Secrets never go in the
database: identity keys, group epoch keys, sender chain keys, file keys and the future database key live in
`KeyVault` (KSafe secrets store, [ADR-005](adr/005-key-storage.md)).

## 6.1 Tables

| Table | Key | Main columns | Milestone |
|---|---|---|---|
| `identity` | singleton | nickname, avatar_seed (NULL = the default of the key, ADR-055), created_at | M1 |
| `peer` | peer_id (8 B) | fingerprint (32 B; from an announce or a handshake, only `noise_key` says proven), noise_key, signing_key, nickname, last_seen, announce_seq, avatar_seed (ADR-055); verified_at (schema 19: null, or when this person was verified; written only when the whole fingerprint matches and they are not blocked; null again when a session proves other keys, while the row keeps its first ones, [ADR-013](adr/013-verification.md)); capabilities (schema 20: what the peer's app knew in the last session, null: not heard; what is sent now asks the session, this is for who can be invited to a group) | M1 |
| `chat` | chat_id | kind (PRIVATE, GROUP, LIVE, SAVED), peer_id?, pinned, archived, muted, last_activity, hidden_at (Undo), read_up_to, read_owed (ADR-035), user_wrote (1 once the user sent a message here; deletes never clear it; the known-peer rule) | M1 |
| `private_message` | message_id (16 B) | chat_id, sender (null = me, else the 8 B peer_id), sender_seq, sent_at, received_at, sort_key, body, reply_to (16 B id of the quoted message, same chat only, not a foreign key; ADR-035), status, delivered_at, read_at, hops, edited_at, edit_version, edit_event (the Outbox entry of an own edit not acked; schema 15, ADR-048) | M1 |
| `private_event` | event_id (16 B, random) | chat_id, kind (CALL_IN, CALL_OUT), at, seconds, outcome: a call in a private chat, written by each phone for itself; not a message, never unread, never searched. New in schema 2 (`migrations/1.sqm`) | [ADR-047](adr/047-live-talk.md) |
| `live_message` | message_id (16 B) | chat_id, sender (null = me, else the 16 B fingerprint, joined to `peer` for the name and the avatar of now, never a key of it), sender_name (the nickname when the row was written), sent_at, received_at, sort_key, kind (TEXT, SYSTEM), body, reply_to, status (SENT, RECEIVED, NOT_SENT), avatar_seed (the author's when the row was written), hops | M3 |
| `saved_message` | message_id (16 B) | chat_id, sent_at, sort_key, body, reply_to, forwarded_from (the author's label of a copy), edited_at (schema 15); never sent (ADR-052) | C16 |
| `reaction` | (message_id, reactor, emoji) | position; reactor `X''` = this phone | ADR-035 |
| `reaction_set` | (message_id, reactor) | version (last writer wins), event_id | ADR-035 |
| `live_seen` | message_id | seen_at: Live ids against replays, kept 30 min | M3 |
| `deleted_message` | (message_id, sender) | deleted_at: tombstones of deleted messages, purged after 96 h | ADR-035 |
| `chat_draft` | chat_id | what the user left in a chat: body, reply_to, written_at (the draft); place, place_offset (where the list stood). Schema 14; goes with its chat, never sent | order 3 |
| `media_photo` | message_id | width, height, blurhash, album_id, album_index, album_count of a photo that goes or comes in parts (`media_message`). Schema 16; goes with its message | ADR-049 |
| `file_message` | message_id | name, size, sha256, file_key, chunk_size, the offer (number, event id, expires_at), state (OFFERED, WANTED, COMPLETE, CANCELLED, EXPIRED, BROKEN), next_chunk, versions of our events and the peer's, stored_name and stored_key of the file on disk. Schema 17; goes with its message | ADR-049 |
| `saved_file` | message_id | name, size, stored_name, stored_key of a file in Saved messages. Schema 17 | ADR-049 |
| `file_left` | stored_name | files on disk that no row needs any more, written by triggers; deleted from the disk, then from here. Schema 17 | ADR-049 |
| `blocked_peer` | peer_id (8 B) | fingerprint (the 16 bytes that are shown), nickname (when they were blocked), since. A table of its own, because an author of the Live area may have no `peer` row. Schema 18 | [ADR-060](adr/060-block.md) |
| `saved_photo` | message_id | the same, and data: the JPEG whole (≤ 128 KiB), in Saved messages. Schema 16 | ADR-049 |
| `outbox` | outbox_id | message_id, recipient, kind, state (PENDING, IN_FLIGHT, DONE, EXPIRED, CANCELLED; WAITING: an edit until its message is Delivered, schema 15), attempts, expires_at, payload (REACTIONS and DELETE entries; message_id is then the event id) | M1 (basic), M4 |
| `pending_ack` | (message_id, to_peer, kind) | created_at | M1 |
| `received_id` | message_id | chat_id, received_at (tombstones of deleted messages) | M4 |
| `group_chat` | chat_id | group_id (16 B), nonce, membership (INVITED, MEMBER, REMOVED), name, avatar (3 bytes as they came, 16777215 = nothing chosen), revision, epoch, list_hash, key_check of the newest list; asked_epoch (this phone was in the group before the open question: Decline goes back to REMOVED with what is here); unseen (the open question counts as unread until the chat is opened). This and the next seven: schema 20, [ADR-061](adr/061-groups.md); they go with the chat | M6 |
| `group_epoch` | (chat_id, epoch) | me (this phone's index in it), revision that began it (a member who confirmed less lacks its key), at, state_counter (last own one of the state chain), replaced_at, has_keys: whether the key store has its keys; skip_from: the own counters from there on went with texts deleted before they went out, for `skipped` of the next own packet | M6 |
| `group_member` | (chat_id, idx, since) | one stay of a person, since an index may be used again: peer_id, fingerprint, both keys, nickname, epoch_from, epoch_to (null: in the list now); joined and left as epoch and own counter, so no clock decides who a text went to; out_revision that took them out, has_revision (the creator's phone; who is out and did not confirm it stays) | M6 |
| `group_message` | message_id (16 B, computed) | chat_id, sender (null = me, else 16 B as in `live_message`), sender_name, epoch, counter, parts, sent_at, received_at, sort_key, kind (TEXT, UNKNOWN, or a line: CREATED, INVITED, REMOVED, RENAMED, AVATAR, JOINED, LEFT), body, reply_to, status (QUEUED, SENT, RECEIVED), unread. "Delivered to N of M" is counted from `group_seen`, not stored | M6 |
| `group_line_person` | (message_id, position) | the people of the lines INVITED and REMOVED; null = me | M6 |
| `group_packet` | (chat_id, epoch, author, counter) | the signed packets of texts for 72 h: for who lacks one, and for own repeats; first_counter, at, opened (0: not joined yet), tried (1: an own one, before it was given to a link; a deleted own text with 0 does not go out), a part of a text whose others are missing | M6 |
| `group_seen` | (chat_id, epoch, author, member) | counter: up to it `member` has everything of `author` in this epoch. By epoch, since the index of somebody who went is given to somebody else. member = me: what is here; author = member = me: the last own counter | M6 |
| `group_lost` | (chat_id, epoch, member, first) | last: own counters from first to last that `member` did not get before their packets went after 72 h. The member counts them as had later, but a text among them is never delivered. On the author's phone only; goes with the epoch | M6 |
| `group_gone` | group_id | since, at: groups that were declined or left; the same invitation does not ask again; the newest 500 | M6 |
| `transfer` | transfer_id | message_id, direction, peer_id, name, mime, size, sha256, chunk_size, chunks, state, bitmap, local_path, blurhash | M7 |
| `setting` | key | value (read receipts, battery mode, histories, auto-download, theme) | M2 |

What a blocked member of a group writes is stored, read, counted as had and kept for the others; every query of the group's chat leaves it out
([ADR-060](adr/060-block.md)).

Each kind of chat has its own message table since schema 8 ([ADR-045](adr/045-message-tables.md)); a message id is in one
of them only. Foreign keys are on in every driver: `chat.peer_id` names a `peer`, and a message its `chat`, which takes its
messages with it when it is deleted.

Runtime-only state (never in the database): links, sessions, dedup set, reachability, fragments, timers.

## 6.2 Indexes

| Index | Serves |
|---|---|
| `private_message(chat_id, sort_key)` | C3 paging |
| `private_event(chat_id, at)` | the calls among the messages of C3; the newest one on Home |
| `live_message(chat_id, sort_key)` | C5 history |
| `saved_message(chat_id, sort_key)` | C16 paging |
| `outbox(state)`, `outbox(recipient, state)` | what is open; what waits for a peer |
| `outbox(recipient, state)` | "peer became reachable" retry |
| `received_id(received_at)` | retention sweep |
| `group_message(chat_id, sort_key)`, `(chat_id, sort_key, counter)` where unread, `(chat_id, sender, epoch, counter)` | history; the unread count; the sort_key before a late text |
| `group_member(peer_id)` | the groups we share with a person |
| `group_packet(at)` | sweep by age |
| `transfer(state)` | resume on start |

## 6.3 Ordering rule

`sort_key` is set once at insert: own messages = local time; incoming = `min(sent_at, received_at)`, then
clamped to be ≥ the sort_key of the previous message from the same sender in that chat (`sender_seq`
order; in a group by epoch and counter). Ties: `sender_seq`, then `message_id` (found in M1: a burst sent within one millisecond keeps its
order; message ids are random). A late message is inserted in place; nothing waits for a gap.

## 6.4 Retention

| Data | Rule | Setting |
|---|---|---|
| Outbox entries | Failed at `expires_at`; row kept until the user deletes or sends again | Outbox period, fixed at 72 h (`OutboxTimeLimit`) |
| `received_id` tombstones | Outbox period max (72 h) + 24 h | — |
| Live area | cleared on leaving the area, or after 1 day | Live area history |
| `group_packet` | 72 h by the time of its author, at most 10 000 of a group (1 000 before Join); a gap whose packets went is given up | — |
| Keys, packets and counters of an old epoch | 72 h after the new one, at most 8 epochs; `group_epoch` and the counters of own texts stay while an own text of it is here, for "Delivered to N of M" | — |
| Partial transfers | deleted 24 h after Failed / Cancelled | — |
| Peers whose private chat the user never touched, with that chat; never a verified, favorite or blocked one, nor a member of a group that is here (ADR-055 §7.6) | deleted 30 days after last_seen | — |

One sweep job runs at start and every 6 h while running; each rule is one `DELETE … WHERE` transaction.

## 6.5 Files

`<app data>/db/app.db`, `<app data>/media/<sha256>`, `<app data>/partial/<transfer_id>`, `<app data>/avatar/`,
`<app data>/files/<random name>`.
- `files/` holds the files of the chats (ADR-049 §4), each encrypted with a key of its own that is only in its row. A readable copy, to open
  or share one, is in `open-files/` of the caches; it goes at the next start or when the app was away for 10 minutes.
- iOS: all five directories `NSFileProtectionCompleteUntilFirstUserAuthentication` and `isExcludedFromBackup`
  ([ADR-007](adr/007-ios-file-protection.md)). Android: `noBackupFilesDir` for all five, plus
  `android:allowBackup="false"` and data extraction rules that exclude everything.
- KSafe's own DataStore file is in backups on iOS (KSafe does not set the exclusion; its keys are
  `…ThisDeviceOnly`) — source: KSafe `docs/SECURITY_MODEL.md`, iOS section. Recorded as a risk.

## 6.6 Wipe order

| Step | Action | Why this order |
|---|---|---|
| 0 | clear what an earlier wipe kept, then write `wipe.marker` and sync the file (`F_FULLFSYNC` on Apple) and, best effort, its folder | a crash at any later step resumes the wipe on next launch, before anything else |
| 1 | stop runtime: advertising, scanning, links, FGS; clear any kept copy of Saved messages, then copy them if the user chose to keep them ([ADR-052](adr/052-saved-messages.md)) | no new writes, no new packets; the copy needs the database still open |
| 2 | the key of the database and its platform key, then the whole store of the identity and group keys with its platform key (not the `saved_keep` store, ADR-052) | without its key the database is unreadable even if step 3 fails; no impersonation |
| 3 | close driver, delete `app.db` first, then `-wal`, `-shm`, `-journal` | while `app.db` exists a resumed wipe can repeat step 1 |
| 4 | delete `media/`, `partial/`, `avatar/`, `files/`, caches, KSafe settings store | |
| 5 | cancel notifications; Android: remove dynamic shortcuts | |
| 6 | delete `wipe.marker`, restart to C1 | no sign of a wipe |

A new wipe, one without a marker, first clears what an older wipe kept of Saved messages. **A step that fails does not stop the later ones:** the wipe is for somebody who must
hand over the phone, so it erases all it can. The marker then stays, the screen names the first failed step, and the next try or launch runs all of them again. Only
a marker that cannot be written stops the wipe before anything is erased. A key store that does not answer for 3 s means that Saved messages are not copied. Each of the three stores
(`database`, `secrets`, `saved_keep`) has 5 s to be erased; one that takes longer counts as failed, and what it still does later hits no new key. The marker's one byte says
whether a copy of an earlier wipe is still there: 1 no, 2 yes, so that it can never be taken for the copy of this one.

On iOS the saved state of the screens goes in step 4 too; a refusal there is logged and does not fail the step. Flash storage cannot be overwritten in place; crypto-erase is the only real guarantee.

## 6.7 Encryption
SQLCipher with a raw key in a store of its own, the launch table, the order in the wipe: ADR-006, amendment of 2026-12-29. There is no migration from a plaintext database.
