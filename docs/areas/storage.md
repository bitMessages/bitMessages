# storage area notes

Older notes on schemas 6 to 8 are in `app.md`. The schema numbers in notes before 2026-12-29 are those of the old count: with the encryption (M11) the schema
started again at version 1, and its migrations are gone.

## Decisions
- 2026-12-22: Schema 9 (8.sqm, ADR-055 §6): `peer.announce_seq`, `peer.avatar_seed`, `identity.avatar_seed`; `live_message` copied once with `avatar_seed`,
  `hops` and the status NOT_SENT. `avatar_seed` is written since W2; nothing writes `hops` yet. NULL = unknown, never 0 (0 hops is a real value).
- 2026-12-22: `PeerDao` (Peer.sq; the table stays in Chat.sq) reads what the app shows of a peer. `setAnnounced` writes only over an older sequence, says
  whether it wrote, and makes no row. It does not compare the content: "only a change" (ADR-055 §7.1) is the writer's part.
- 2026-12-22: `PeerMapper.kt` in core:data is the only place that converts the two `PeerId`s, resolves an avatar and makes a stored nickname
  safe to show (`Nickname.shown`). The row keeps what was received.
- 2026-12-22: core:data sees `core:transport` through `api` edges (messaging -> protocol -> mesh -> transport); it needs no edge of its own.
- 2026-12-22: `DisplayText` (was `LiveDisplayText`) is for message text only. A received name goes through `Nickname.shown`, your own announced one through
  `Nickname.announced`; `Nickname.normalize` is for typed text, as it refuses a "#" that an older build may have stored. `live_message.sender_name` is cleaned on
  the write, so a row of an older build shows its old name until it expires (1 day).
- 2026-12-22 (W3 C, ADR-055 §7): `PeerDao.setAnnounced` (a new name or avatar) and `setSeen` (the same plus `last_seen`) are written by `PeerWriter` in
  core:messaging only. Both answer `Written`, `OldSequence`, `OtherKey` or `NoRow` from one transaction. `setSeen` stores the whole announce, so the
  sequence never stands beside the name of an older one.
- 2026-12-22 (W3 C): `peer.fingerprint` (32 B) comes from the first announce or from a handshake; `noise_key` and `signing_key` only from a handshake, so
  "proven" is `noise_key IS NOT NULL`, not the fingerprint. A handshake wins: with another fingerprint it clears name, avatar and sequence. Before
  a fingerprint is known the row has no name to lend to another key with the same 8 bytes.
- 2026-12-22: `identity.avatar_seed` is NULL until you choose; the default of the key is never stored. A choice at the first launch is in the INSERT with the nickname. `MyIdentity.avatar` goes through `PeerMapper`, over
  the nickname as others see it, so your own letter is the one they draw.
- 2026-12-22 (W2, ADR-044 §8): `DefaultChatRepository` hands the Live chat to `LiveChat`, as Saved to `SavedChat`. `LiveChat` has no function for what the
  area does not do; the repository refuses it: reactions `Invalid`, deletes `Committed(0)`, typing and read marks nothing. Pin, archive and mute are held by
  `kind = 'PRIVATE'` in Chat.sq. `DefaultLiveAreaRepository` serves it.
- 2026-12-22 (W2): The author of a Live row is joined to `peer` in `liveEntries`, on the first 8 bytes and, once a handshake gave the row its 32-byte fingerprint,
  on the 16 bytes of the sender. Name and avatar come from one place: the peer row if it has an announced name, else the message row.
- 2026-12-22 (W2): `live_message.sent_at` is the sender's claim (it was the display time); `sort_key` stays min(claim, received). A new `sender_name` is NULL
  when nothing in it is visible; the code is no longer stored as a name.
- 2026-12-22 (W2): A Live reply is broadcast with `reply_to` only when it names a stored Live message. The id of a private message must not become public.
- 2026-12-22 (W2): `chat.last_activity` 0 = opened by `openPrivateChat`, no message yet: `chatSummaries` leaves it out. Every other writer of a private chat
  must give a real time. The first session (`recordPeer`) or the first message gives it one (`showOpenedChat`, `touchChat`).
- 2026-12-22 (ADR-046 §7): Your Live message that no phone took is stored as NOT_SENT. Send again goes through `LiveDao.markSent`, never through `insert`: the
  id is in `live_seen` since the first try. The mutex in `sendAgain` holds from the check to the write, so two taps send once. "Clear on leave"
  (`clearHistory`) keeps it, as it clears just when somebody comes near; the 1-day rule and the wipe remove it. Its quote keeps the id when the original is
  cleared, and Send again sends that id: it named a Live message when it was written.
- 2026-12-22 (ADR-055 §7.6): Schema 11 (10.sqm): `chat.touched`. A new way to touch a private chat must set it in the same transaction (`touchChat` does it for
  every message). `PeerRetention` sweeps next to `LiveRetention.sweep`: `PeerDao.deleteUntouched` finds and deletes in one transaction and asks
  `Peer.staysForGood()` for each row, so a verified peer, a contact and a blocked one stay as soon as the mapper fills those fields (M5). A session or a message
  marks its peer as seen first, so whichever comes first, the row is there afterwards. A chat that is only tapped needs `ChatRepository.markOpened`
  from the screen.
- 2026-12-22 (ADR-055 §7.6): After a jump of the clock `stranger_sweep_wait` in `setting` makes `PeerRetention` count 31 changes of the day before its next deletion.
  It stores no date, since a wrong clock would end the wait early. A new database has no such row.
- 2026-12-23 (ADR-055 §7.6): `stranger_sweep_last` is the time of the last sweep. The first sweep deletes nobody, so a test of the sweep needs one before
  it. More than 2 days between two sweeps, forward or back, is a jump and starts the wait of 31 counted days again: a test that sets the clock a month
  ahead sweeps every 6 h up to then.
- 2026-12-23 (ADR-007): On iOS `openNativeDatabase` marks the folder `Application Support/databases` as excluded from backups before it opens the driver,
  every time. Keep new storage files in that folder, or mark their own folder. A wipe removes files, never this folder.
- 2026-12-23 (ADR-052 amendment 1): Schema 12 (11.sqm): `saved_voice`, a voice note in Saved whole in one row. Only Saved.sq may name the table (a test
  reads the .sq files). `savedMessages` gives length and waveform; the audio is read by itself (`voiceData`), as the list runs again after every write.
- 2026-12-23 (ADR-052 amendment 1, rule 8): Every file the voice notes write into the drafts folder goes through `DraftWrites`. The wipe's stop
  (`AudioGate.shutDown`) closes it and waits for a write that is running, so a decode or a join that ends later leaves no file behind the wipe. A new writer
  of voice files must take the graph's `DraftWrites`; an instance of its own is not stopped (`NativeAudioGraphTest`).
- 2026-12-23 (R3): `outbox.expires_at` is applied to texts and voice notes (`MessageDao.expireOwn`), not to events. FAILED leaves only through `sendAgain`, which
  opens the EXPIRED entries again, so an ack that comes after the expiry must not make them DONE. A voice note's payloads are made again from `media_message` and
  `media_part`. Whoever closes or opens entries of stored messages tells delivery inside `DefaultMessaging.outboxLock`.
- 2026-12-23 (R3): Send again on a failed voice note reopens all its entries, also the acked ones: the receiver may have dropped the parts since. A broken note is
  opened only by its first message (`insertIncomingMedia`), never by a part: a part cannot say which try it is from, and one of the old try would complete the
  sender's acks. A part that is not stored is not acked (`PartResult.acked`; a deleted note is the exception), and breaking a note drops the acks still owed for it.
  Opening it writes `received_at` (the 72 h count from it), not `sort_key` or `unread`.
- 2026-12-23: A failed message goes again only while `canSendAgain` holds (30 days from its own `sent_at`), decided inside the `sendAgain` transaction; a waiting
  one at any age. `deleted_message` keeps ids for 40 days (`DELETED_KEPT_MS`), longer than the last try can take, because a purged id brings a deleted message back.
  A rule that removes rows of `deleted_message` earlier breaks this. The sweep of unused peers leaves them.
- 2026-12-23: No scope of the app has an exception handler, so an exception that leaves a `launch` ends the app, and one that leaves a collector or a worker ends
  it for good. Jobs of the core call the database through `core/database/failure` (`databaseCall`, `databaseCallUntilDone`, `readAgain`, `UntilStored`), which
  logs the operation and the code only. Keep only the DAO call inside, so that a mistake elsewhere stays visible.
  For a new write ask: does somebody send it again? If yes, do not ack it. If no (an ack, a read mark, a proven peer), put it in an `UntilStored`, with the
  time of the event. Two writes that wait in different `UntilStored` land in any order: the SQL must give the same result either way (`keepLaterRead`).
  Its key is a thing there are few of (a peer, a setting), and what waits is merged under it: a key a peer can vary (a list of ids) grows for as long as the disk is full.
- 2026-12-24: A repository function a caller waits for has its body in `stored { }` (`core/data/storage`): what `isDatabaseRefusal()` calls a refusal leaves as
  `NotStoredException`, anything else as it is. It is one transaction, or nothing of it may be stored when it throws (so `markReadUpTo` moves the read mark and the unread count together).
  A flow for screens ends in `.shown("...")`, which reads again after a refusal and never throws one. A repository function reads such a flow with `now()`,
  not `first()`: `first()` would wait for the database. `NotStoredTest` lists every function and flow; add a new one there.
- 2026-12-24: Collecting a flow for screens writes nothing. The one exception: `SavedMessagesRepository.summary` makes the Saved chat when there is none yet.
- 2026-12-24: A Live text is stored as NOT_SENT, then broadcast, then marked sent (`marks`, an `UntilStored`). The list hides NOT_SENT of texts in `out`. A
  process that ends before the mark leaves the text not sent; Send again takes the same id. Others drop the copy by `live_seen` (30 min), then by the row
  itself; only who has cleared the history since shows it once more.
- 2026-12-24: `SavedMessagesRepository.eraseOnWipe` emits true when its read is refused, then reads again (ADR-052, rule 1: a choice that cannot be read is erase).
- 2026-12-23: `AndroidDatabaseDriverFactory` wraps SQLDelight's driver in `AndroidTransactions`: 2.4.1 keeps a dead transaction on its thread when COMMIT, ROLLBACK
  or BEGIN throws, and every later one on that thread is then no transaction. The JDBC driver of the host tests has the same fault, the native one has not.
  Check it again before the wrapper is removed after an update of SQLDelight.
- 2026-12-24 (order 3, B4 and B7): Schema 14 (13.sqm): `chat_draft` (ChatDraft.sq), one row per chat of any kind with the draft, the place of the list, or
  both. The quote and the place name a row of one of three message tables, so there is no reference: `ChatDraftDao` gives back only an id that is still in that
  chat, and stores no other. A new table of messages must go into `drafts` and `messagesOfChatWithId`. A cleared history needs no write here. A draft sets
  `chat.touched`; a place does not. Its `drafts` query runs again after every message and place: `distinctUntilChanged` in the repository stops it there.

## Known limitations
- 2026-12-23: A voice note can, rarely, show Delivered while the recipient does not have it whole. All of this must come together: the recipient's phone broke
  the note off first (its 72 h ended before the sender's), the sender is still on its first attempt, and the ack of the first message was lost while acks of
  parts arrived. Then the first message goes again and opens the note, the parts acked before are not sent again, and the last open part completes the sender's
  acks. The packet does not say which attempt it is from; closing this needs a wire change.
- 2026-12-23 (ADR-055, step E): `chatSummaries` and `chatById` join the `peer` row, so a chat's row and header carry their `Peer` from one query, with no list
  of ids to bind. `peerOf` maps it, as everywhere. `DefaultChatRepository` passes on only a changed list or header; a new `last_seen` is a change (every
  session, and at most every 5 minutes for a peer near). When M5 stores verified, favorite and blocked, both queries need them too.

## Pitfalls
- 2026-12-22: SQLDelight queries run again after any write to their tables, also one that changed no row. Every session writes `peer` and `chat`, so a peer
  flow needs `distinctUntilChanged` on the domain type; generated rows with a BLOB never compare equal.
- 2026-12-22: SQLite before 3.32 (Android 10 and 11) binds at most 999 values. `limit_variable_number` in the JDBC properties gives a host test the same limit.
- 2026-12-22: SavedToKeep takes its upper bound from `AppDatabase.Schema.version`, so a new schema is accepted by itself. Check that its SQL still fits.
- 2026-12-23: On SQLITE_FULL SQLite rolls the transaction back by itself, and the driver's own ROLLBACK then fails. On iOS that second error is the one thrown, so
  the log says SQLITE_ERROR for a full disk inside a transaction; `isDatabaseRefusal` knows it by "no transaction is active". `PRAGMA max_page_count` gives a test the real SQLITE_FULL; run it on the connection that writes.
- 2026-12-24 (chat window): Schema 13 (12.sqm): `private_message.unread` is the only truth of what is unread; the badge counts it over a partial index, so a
  delete needs no count to lower.
- 2026-12-24: An UPDATE that matches no row still makes SQLDelight tell every query of that table to read again. The open chat marks itself read after each
  reading of its messages, so an unguarded clear ran for ever. Ask first (`unreadUpTo`) in any write that follows a read of its own table.
- 2026-12-24: A READ covers every lower `sender_seq` at the peer, the screen sorts by `sort_key`: the mark is taken below the first unread number.
- 2026-12-24 (chat window): `ChatHistoryRepository` (core:data `chat/history/`). A window is two PLACES (sort_key, sender_seq, message_id), not a list: each
  change reads what stands between them again, so a late, deleted or changed message needs no case of its own, and a place holds without its
  message. The end of the chat is "no last place", so new messages come in by themselves. Sizes: `HistorySizes`.
- 2026-12-24: Private chats are read by query; Saved messages and the Live area cut the window from their whole list (`ListRows`): the screen holds a window,
  the database still reads all of them. SQLite's LIKE ignores the case of ASCII only, so a search compares in Kotlin, 500 texts at a time.
- 2026-12-24: The rowid of a table with a BLOB key is no sequence: SQLite gives the rowid of a deleted newest row to the next one, so count + max(rowid) can
  stay the same over a delete and an insert. A generated row with a BLOB column never equals another one: select `hex(...)` where a flow compares.
- 2026-12-24: The window is the only way to the messages of a chat (`ChatRepository.messages`, `entries`, `markRead` are gone). Tests that want a whole chat have
  `messagesOf` / `reactionsOf` / `readAll` (`WholeChat.kt` in database, data and messaging), over the same queries as the screen.
- 2026-12-24 (vault errors): a key store error is `Unavailable` (Locked) only when an unlock or a later try may help; any other is `Failed`, which nothing
  tries again before the next launch. KSafe 3.3.2 has no error types: `KSafeSecretStore` reads the OSStatus and the words "device is locked" out of its
  messages, so compare them on every update of KSafe (`KSafeSecretStoreTest`). On Android every Keystore fault that may pass says "device is locked".
- 2026-12-24: KSafe `get()` gives the DEFAULT, not an error, for an entry it has but cannot open (damaged, key gone). `getKeyInfo` tells it from no entry; the
  store throws then. When the key is proven gone (a new iPhone set up from a backup) KSafe removes the entry at a start, so a later launch onboards.
- 2026-12-24: Simulator: an unsigned build installed over a signed one gives OSStatus -34018 on the old keys. Uninstall between them.
- 2026-12-24 (schema 15): A text can change. What keeps something read from the texts must follow `edit_version`, also for a text that never went out (it has a
  version and no `edited_at`). `contentOf` adds the versions for the search in a chat; joined queries (quote, chat row, Outbox) follow by themselves.
- 2026-12-24 (photos): `JpegStrip` rewrites what the platform encoder wrote through the allow list, and `JpegCheck` decides alone. The check reads segments, not
  pixels: it does not see bytes a decoder skips inside a scan. At most 32 scans, because each scan of a progressive file costs a pass over all pixels.
- 2026-12-24 (photos): ImageIO calls a cut-off file complete, by URL, by data and incremental, and draws what is there. There is no status to ask; Android's
  ImageDecoder is written to refuse such a file (not yet seen on a device). Android host tests have no codec, so `AndroidPictureReader` needs a device check.
- 2026-12-24 (schema 16): A photo is a `media_message` with a row in `media_photo`; `image/jpeg` without that row is content this build does not show. SQLDelight
  refuses a CHECK in `ALTER TABLE ADD COLUMN` that names the new column, so new columns with rules get a table of their own. A copy of Saved that a wipe keeps
  must leave out every new table with content in Saved: `SavedToKeep.kt` has a query per schema.
- 2026-12-24 (photos): The Outbox entry of a photo's message (PHOTO_MESSAGE) has no payload: `outgoingForSend` builds it from the row, as a text, so a new caption
  goes with the next try. `attempts` counts a try only when the peer takes photos; without that a caption changed while the photo waits would show as edited.
- 2026-12-25 (free space): `FreeSpace` (core:media) decides whether photos and files are received. `applyPeerPart` asks it only for a NEW part of a photo: a copy
  must be acked also on a full phone. The NoSpace of a photo is no state in the database, it is worked out when the window is read. Android asks the
  data volume without a Context, because the test graphs of `sharedLogic` have none.
- 2026-12-25 (schema 17, files): The content of a file is on disk, encrypted (`FileStore`, core:media), under a random name that its row knows. The disk follows the
  rows: triggers put the name of a file whose row goes, or lets go of it, into `file_left`, and `FileCleaner` deletes it and then the name. Write the file before
  its row and delete it after. SQLDelight does not tell a query of a table that a trigger wrote when a CASCADE fired the trigger, so `filesLeft` names the parent tables.
- 2026-12-25 (files): The nonce of a stored block has 4 random bytes besides its index: a torn block is written again under the same key, and Java's
  ChaCha20-Poly1305 refuses a nonce twice. `file_key` is for the chunks on the wire, `stored_key` for the disk; a new offer changes the first only.
- 2026-12-25 (files): a block of a stored file is 8 KiB, half of the credit window: a frame has 29 bytes besides its chunk, so only 15 chunks of 1 KiB fit
  the window, and with blocks of 16 KiB the 16th, which would end the block and bring credit, could never come. Keep the block at half the window or less.
- 2026-12-25 (files): `next_chunk` is written each 16 KiB (64 times for 1 MB), since each write wakes the chat, the Chats list and the Outbox. After a crash
  the row may be behind the disk or ahead of it; what counts is what `FileStore.write` finds, and the peer is asked again from there.
- 2026-12-25 (files): the Outbox entry of an own file is `file_message.offer_event`, not the message's id, and Send again gives it a new one. A query or a
  call that goes from an Outbox id to a message must know it (`messageOfOffer`), as for the parts of a photo. It is null for a peer's file.
- 2026-12-25 (files): every `IN ?` goes in portions of `MAX_BOUND_IDS` (999, Android 10 and 11).
- 2026-12-25 (files): `FileStore.wipe` needs neither the vault nor the database: `DefaultFileStore(disk, random, wall, dispatcher).wipe()` with
  `NativeFileDisk()` or `AndroidFileDisk(context)`. While the graph lives, wipe the graph's own store: only that one stops its uses first.
- 2026-12-25 (schema 18, ADR-060): `blocked_peer` is matched by `peer_id` and has no reference to `peer`: an author of the Live area may have no row there. A
  transaction that stores something from a peer, or makes something for one, calls `refuseBlocked` and throws `PeerBlocked`: rolled back, and the
  caller owes no ack. A new kind of content must do the same, and a new query that makes a `Peer` or lists Live rows must ask the table.
- 2026-12-26 (schema 19, ADR-013): `peer.verified_at` holds for the keys of the row. `setVerified` compares the whole fingerprint, since a peer id is only 8 bytes of
  it, and refuses a blocked peer. Only `Verifier` writes it. A new query that makes a `Peer` must select `verified`, and the `keys` and `verified` flows emit after
  every write to a peer: compare before slow work (the safety number is 10 400 hashes).
- 2026-12-26 (ADR-013): a proven row keeps its first keys, also when a session proves others under the same 8 bytes (`setPeerKeys`); that session only ends `verified_at`
  (`endVerifiedOfOtherKeys`, in the transaction of `recordPeer`), and `Verifier.confirm` refuses the stored keys while the session has others.
- 2026-12-27 (schema 20, ADR-061): a group is a `chat` row of kind GROUP and tables of its own (`Group.sq`). `group_epoch.has_keys` is the truth about the key store: first the row
  says 0, then the keys go, and at a start every key entry without such a row goes too. A query that lists group rows must leave out the authors in `blocked_peer`; one
  that counts what is here must not. "Delivered" is counted from `group_seen` at each read, 1.5 ms for a window of 200 messages with 50 members.
- 2026-12-27 (groups): who had joined or left when a text was sent is told by (epoch, own counter), never by a time: a clock that went back would lose receivers.
- 2026-12-27 (groups, review): an epoch closes in two places, the hourly sweep and `closeOld` after a new one; both through one `close`. In `packetsBefore` only opened packets count: the counter of one that was
  not opened is only what somebody wrote. `skipTo` moves what is here past a gap, on the word of the author alone.
- 2026-12-29 (groups): a group or an open question ends in `GroupEnds.kt`, inside the transaction of whoever ends it (the DAO of the groups, or a block). `create` with INVITED and `change` of a group
  this phone is not in ask `isBlocked` themselves, since the engine may have read its list before the block. After a block the engine only follows: `Groups.invitationsEnded`.
- 2026-12-29 (groups): rows of a group without this phone or its creator are left out by `GroupEpochs` and counted (`GroupCounters.broken`). A seed for tests of the app needs the real fingerprint for "me".
- 2026-12-29 (groups, second review): the lists of kinds and statuses of `group_message` are in `GroupMessageKind`, not in a CHECK, which ALTER TABLE cannot change. Photos and files of a group need tables of
  their own, as Saved messages have them: `media_message` and `file_message` refer to `private_message`.
- 2026-12-29 (groups): `GroupKeyStore.keepOnly` at each start: the tables say which epochs have keys, and the index is written anew when it says something else or does not open. An entry that
  neither names cannot be found any more, by a wipe neither: the index is written before the entries for that reason.
- 2026-12-29 (study for M11, `docs/drafts/2026-12-29-m11-database-encryption.md`): a plaintext `-wal` left beside an encrypted file of the same name destroys it at the first open. Android's own SQLite silently replaces a file it cannot read by an
  empty one, so a build from before M11 deletes an encrypted database. `sqlcipher_export` into a new file needs a connection opened with CREATE.

### Encryption and the schema of M11 (2026-12-29)
- The schema starts at version 1. Each change of a `.sq` table is a `migrations/N.sqm` and a new `databases/N+1.db`; `SchemaUpgradeTest` compares an upgraded file with a new one.
- A list of values goes into a CHECK only when no new value can come, because ALTER TABLE cannot change a CHECK. Only `group_chat.membership` has one. The kinds and
  statuses of messages have none, and neither have the states of media and files: "Removed from this phone" (REMOVED) comes to them. The reader leaves out or
  tolerates a value it does not know.
- `body` is the last column of a message table: a long text spills into overflow pages, which SQLite reads through for each column behind it. ALTER TABLE adds behind it, so
  a new column of a message that a list reads is worth a table of its own.
- `DatabaseOpening` is the whole launch table. `openDatabase` (core:data) makes a key only when there is no file; a key that is locked or missing never leads to a new one over a file.
- Android's default error handler deletes a file it calls corrupt, and a wrong key looks the same as damage (NOTADB). SQLCipher's `DefaultDatabaseErrorHandler` does the same, but returns first when the library has the
  codec (byte code of 4.22.0). Every connection has ours all the same, `KeepsTheFile`, which deletes nothing. `SupportOpenHelperFactory` has no place for one, so the app opens with its own `AppOpenHelper`. NOTADB does not pass by waiting.
- Zetetic's pool sets `synchronous` to NORMAL when it turns WAL on, so FULL is set in `onConfigure`.
- SQLiter puts the text of a failed statement into its errors and log, so a key never goes through `PRAGMA key`; it goes in with `sqlite3_key`.
- Two SQLite in one program are the danger: with the system's one the key call is ignored and the file is plain. `core/database/check-no-system-sqlite.sh` looks at what a
  binary links; `NativeCipherTest` and the header check look at the file.
- KSafe only logs when the platform key was not deleted, so `DatabaseKeyStore.erase` looks for it afterwards. A test process on the simulator has no Keychain (-25291): there the
  store answers `Unavailable`. That a key is kept or gone on iOS shows only in the app.
- A new SQLCipher: change the version in the catalog, `VERSION` and run `update.sh` in `core/database/src/nativeInterop/sqlcipher`; both platforms get the same version.
- In a Gradle `register { }` block `name` is the name of the task, not of the target around it.
- The file can give space back (`auto_vacuum = INCREMENTAL`), but only when asked: `PRAGMA incremental_vacuum`, then a checkpoint. The pragma frees one page a step, so read it to
  its end, in a transaction, which puts it on the connection that writes. A file chooses the mode before its first page, so before WAL: on Apple by a flag of the library, on
  Android in the hook after the key. Measured on the simulator (2 runs of 12 rounds, medians): a small message costs the same within the noise (+2 %, -3 %), a row of 8 KB +7 % (0.01 ms), its delete +5 to 7 %.

### Our SQLite on Apple beside the system's (2026-12-29)
`PRAGMA compile_options`, the pragmas and the limits of our build (3.55.0) and of the system's library in the iOS simulator and on macOS (3.54.0), compared by a small C program. Not read
on an iPhone. Compare again with each new SQLCipher.
- Same on purpose: `checkpoint_fullfsync` = 1 (our flag). A checkpoint waits for the drive before the WAL starts anew. `fullfsync` = 0 in both: a commit is a plain `fsync` of the WAL, so a
  power loss can take the last commits, but not harm the file.
- Stronger with us: `synchronous` in WAL is FULL (system: NORMAL), because a commit comes before the radio (ADR-009). `THREADSAFE` 1 (system: 2), since a pool shares the connections.
  `secure_delete` is ON (system: FAST), set by SQLCipher. `TEMP_STORE` 2: nothing temporary on the disk in the clear.
- Chosen by us: `auto_vacuum` INCREMENTAL (system: NONE), to give space back. No `LOCKING_STYLE`: it is for network volumes.
- SQLite's or SQLCipher's own defaults, kept, since nothing of ours needs Apple's value: a cache of 2 MB a connection (system on iOS: 128 pages, 512 KB; on macOS 2000 pages) and its spill;
  `journal_size_limit` -1 (system: 32 KB), so `app.db-wal` keeps its largest size (about 4 MB, more after a large transaction) until `wal_checkpoint(TRUNCATE)` or the last close;
  `legacy_alter_table` 0 (system: 1), as on Android, so a migration with RENAME also changes what refers to the table; a statement binds 32 766 values (system: 500 000; we send 999
  at most); smaller limits for a text or BLOB (1 GB) and larger ones for function arguments, pages and mmap, which is off in both; lookaside, statement journal, memory statistics and mutex kind, which are matters of speed.
- Not there, and not used: FTS, R-Tree, session, snapshot, math functions, URI names by default, `UPDATE ... LIMIT`, the statistics tables, the checks of wrong API calls (`API_ARMOR`),
  and the bug compatibility of Apple. `DEFENSIVE` is off (system: on): it stops SQL from outside from harming the file, and all SQL here is ours.

### Reading keys (2026-12-29)
- KSafe 3.3.2 gives the default for an entry it has and cannot open, and tells a passing fault only by its message. So `KSafeSecretStore.get` reads three times in two seconds before it
  throws `SecretDamagedException`; each read decrypts anew, as KSafe keeps the ciphertext. It holds for every secret: the database key, the identity and the group keys. An entry that
  goes between the tries (KSafe removes one without a key at a start) is damaged too, not absent. A caller in `runBlocking` on the main thread stands still for those two seconds.
- Before a new database gets a key, `readOrMake` asks the Keystore or the Keychain for KSafe's key by its name (`platformKeyName`): after an erase in the same process KSafe may still
  have the deleted one in memory. A new KSafe that names its master key in another way would stop every new install here, so compare the name with each update.
- A Keychain query is a CF dictionary filled by hand, never a Kotlin map: a Boolean of a map is an NSNumber, and the Keychain answers errSecParam (-50). No test program sees that status,
  since the Keychain refuses it before it reads the query; `NativeDatabaseKeyStoreTest` looks at the types instead. Only a signed app shows that a key is found and erased.

### Data and storage (2026-12-29, ADR-063)
- The view `stored_content` in Storage.sq is the only place that says what may go. The numbers, a clear and the keep period read it, whoever removes in the transaction that removes.
- `amounts` reads that view once, by chat and kind, and the kinds and the largest chats are both added up from those rows, so they have the same sums. An item of which nothing came yet has 0 bytes and is not counted.
  "Whatever the Outbox shows stays": by the status of the message and by its entries. An own file whose offer never arrived stays (EXPIRED entry): Send again needs it.
- REMOVED counts as whole for the other phone. A query that asks for `COMPLETE` must be asked whether it means "here" or "came"; the second is `HAD` in MessageDao.
- `kept_since` is from when a period counts: the later of "whole here" and "read", by the clock of this phone. The parts of a photo may come up to 72 h after its message, so the time
  of the message is too early to count from. Null while it is coming: nothing older is then removed. A period leaves what is not read (`unread` of the view); a clear takes it.
- `markReadUpTo` moves `kept_since` of what is read now in its transaction. It asks for those rows first: an UPDATE that matches nothing still makes every open chat read again.
- `file_message.wanted`: a peer's file was asked for and the user did not stop it. It outlives the end of an offer, unlike the state, so a later offer is fetched by itself again. A new way
  for the user to stop a file sets it to 0. With the setting "After a tap" a later offer still waits for a tap.
- Clock: a sweep more than two days after the last one is refused, since the clock may have jumped, and only once: the next one at least an hour later by the clock removes, however
  far it is. So somebody who opens the app once a week gets the cleaning one start late. Sooner ones change nothing, so short starts do not put it off. In a running app the next one is
  an hour later, not six. When the clock goes back by more than two days that sweep is refused too, and counting starts anew: a jump ahead from there is refused again.
  `media_swept` holds the time and, after it, ` waits`: one value, so no kill parts them. Accepted: a clock that is wrong by a month and stays so for an hour takes what is not saved, as nobody
  can tell it from a phone that was off. So does a phone that was off for days (refused) and whose clock then jumps before the next sweep. The forgetting of peers keeps its own rule (`steadySince`).
- Order: rows (16 a transaction), files, pages. Everything after the rows may fail or stop: the triggers keep the names in `file_left`, and the next sweep finishes it.
  `FileStore.delete` answers with the names that are gone; only those leave the list. Pages: only from 4 MiB on unless something was just removed, since SQLite uses free pages again.
- A clear goes by kind: files, voice notes, photos, Saved messages, and the files on the disk after each kind. Removing a file changes one small row and frees up to 1 MB; a photo is written over
  first (`secure_delete`), which needs room in the log, so on a full phone it may be refused. That a really full disk refuses it was not tried; the order does no harm if not. A refused kind
  does not stop the others: `ClearedContent.all` is false, and `bytes` has only what was committed. A clear is the one repository call that does not throw `NotStoredException`; a cancellation (a wipe) and a mistake of ours go on.
- `usage()` waits for a clear that runs, by a lock in `DefaultStorageRepository`. Such state needs `@SingleIn(AppScope::class)`: without it Metro makes one for each class that has it injected.
- Giving pages back holds the writer, so it goes in steps of 64 pages with a pause as long as the step, and one minute after the sweep, not in the launch. A page that is in use has to be
  moved into a gap, and that costs, not the free page.
  Measured on the emulator with the release build, 540 MB to give back from an encrypted file of 1.1 GB whose other half stays, two writers beside it: 31 s, a step 6 ms (median), 68 ms at
  most, and the longest wait of a write 68 ms. With steps of 256 pages it was 62 to 67 s and 260 to 780 ms. With nothing left to move it was 4 s.
- A test that makes the database refuse asserts that it did: a wrong name of a table in the condition passes in silence.
- The sweep hangs on `DefaultIdentityRepository`, since the recording of the Live area starts only with the mesh. Its loop never ends: a test whose dispatcher is the virtual one hangs
  when the test ends, unless its `StorageSweep` suspends at the last one.
- The in-memory driver of the tests has no `auto_vacuum`; that the file gets smaller is tested in `StorageDaoTest` (JVM) and `NativeStorageTest` (iOS), for Android in `EncryptionCheck`.

### Stores of KSafe and how they are erased (2026-12-30)
- Three files, each with platform keys of its own: `secrets` (the identity and the keys of the groups), `database` (the key of `app.db`) and `saved_keep` (only the copy of Saved messages
  that a wipe keeps, ADR-052). One instance of each per process. KSafe takes only `[a-z][a-z0-9_]*` as a name and throws for any other at the start of the app, so it is not `saved-keep`.
- `ErasableSecretStore.erase` takes the entries and the platform keys; nothing in `secrets` may have to outlive a wipe. The key step of the wipe erases the
  database key first, then `secrets`, both tried, each with its own limit (`AppWipeSteps.eraseKeys`). `saved_keep` goes only where the wipe clears the copy, and after the restore.
- KSafe makes its two platform keys by itself soon after a store is opened. For a wipe that goes on at the launch they came in the middle of the erase, on the emulator each time: the check
  found a key and the wipe had failed. So a key found after the clear is deleted and the clear is done again, up to five times. Only `clearAll` takes a key out of KSafe's memory; one that
  is deleted behind its back stays there, and what is stored with it cannot be read after a restart.
- So nothing secret is stored before the platform key is seen in the Keystore or the Keychain. Where there is none, a word that is no secret goes first; if there is still none, the store
  says locked. An erase and a write never overlap (one lock).
- All KSafe instances of one file in one process share their keys in memory. That an entry cannot be read without its key shows only after a restart.

### A torn page (2026-12-29, measured on the iOS simulator)
- The launch reads the first page only (`PRAGMA user_version`). Torn there: SQLITE_NOTADB, `Unreadable(WRONG_KEY_OR_DAMAGED_FILE)`. Any other torn page passes the launch, and the query
  that reads it gets SQLITE_CORRUPT, which `isDatabaseRefusal` counts as passing: the query is asked again, with a pause of up to a minute. Nothing changes the file in either case.
- 2026-12-30: `DatabaseGate` tells `DatabaseHealth` of each SQLITE_CORRUPT and SQLITE_NOTADB, whoever asked. Only then `PRAGMA quick_check(1)` reads the file (`DatabaseCheck`), and damage counts when a second read after 5 s
  finds it again, or when three checks within 10 minutes find nothing and the error stays (later than that the count begins again). `isDamaged` stays true; the app stops the mesh, seals the gate and shows the screen.
- `quick_check` finds every torn page in use, also a changed letter that breaks no order: SQLCipher refuses the page by its HMAC. A plaintext file with that letter passes it. A free page is not read. NOMEM and an
  interrupt end it with an exception, and so does an I/O error at a page with the schema. For any other page that cannot be read it answers with a row, one of three (our `sqlite3.c`, and a C program that refused or tore each of 638 pages in turn, 2026-12-30):
  - `unable to get the page. error code=N`, a page of a table or an index: damage only for 11 (CORRUPT) and 26 (NOTADB).
  - `failed to get page N`, a page of a long text, a photo or the free list: always a read that failed. A torn one gives another row.
  - `Failed to read ptrmap key=N`: not clear. An I/O error gives it for a page of the map (one in about 800), but so does a torn page there, and mostly it is a torn last page of a long text or a photo (159 of the 591 pages that were found).
    So `conditionOf` then asks `cipher_integrity_check`, which has a row of its own for each: "HMAC verification failed" is damage, "error reading" is not, and no row at all is `Unknown`. It cannot be stopped; a wipe does not wait for it, "Try again" does.
  Every other row is about what was read. With `quick_check(1)` only the first row comes, so none can follow from a read that failed before it. The error code of the connection says nothing: it is that of the row (100) or of the end (101).
- After one I/O error a connection of SQLCipher answers SQLITE_CORRUPT to everything, until it is closed: the codec keeps its error. So an app over a file that is fine can look damaged, and only a new connection helps.
- Times for a database of 500 MB (2026-12-30): 9.3 to 9.9 s on the Android emulator in the release build, 15.9 s the first time in one of two runs; 1.6 to 1.7 s on the Mac, 3.2 s the first time. `cipher_integrity_check` takes
  7 s and 1.9 s. The app can write meanwhile (0.5 and 14 ms at most in two runs, median under 0.1 ms, as without the check), and a cancelled check ends in 2 ms. No phone was measured.
- The COMMIT is not refused by a sealed gate: SQLDelight ends a transaction inside the driver, by a function that is not public. `awaitIdle` waits for it instead, through `afterCommit` and `afterRollback` of the
  transaction, so nothing is written after it. When the COMMIT itself fails neither of them is called; so that wait has a limit of 1 s, and a transaction that hangs for longer can still write.
- The check is stopped on Android by a `CancellationSignal`, on iOS by a progress handler that reads a flag. `sqlite3_interrupt` from another thread could meet a connection that is closed already.
- `header()` opens and closes the file outside SQLite, which drops SQLite's locks of this process: never while the driver is open. `version(key)` goes through SQLite and may be asked then.
- 2026-12-31: A repository or runtime call that writes a row and then tells delivery does both in `withContext(NonCancellable)` inside `outboxLock`, and
  tells with `offerUntilTaken`: the return from the database's dispatcher is where a cancelled caller stops, after the commit. The lock order is in the KDoc
  of `outboxLock`. `CancelledCallerSimTest` cancels the caller after the write; a new send path gets a case there.
- 2027-01-01 (calls): schema 2, `private_event`. `SchemaUpgradeTest` upgrades a file of every `databases/N.db` and compares it with a new one; the next version needs its migration and its `.db` only. Make the `.db` with
  `:core:database:generateCommonMainAppDatabaseSchema` in a run of its own: with `verifySqlDelightMigration` in one run Gradle refuses both.
