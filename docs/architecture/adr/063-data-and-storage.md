# ADR-063: Data and storage: what may be cleared, and what never

Status: **Accepted** 2026-12-29 (the design by Ruslan; the rules below by the lead). Implemented 2026-12-30.
Uses [ADR-049](049-photos-and-files.md) and amends its §3: a file may be asked for without a tap when the user chose that. The interface is
`StorageRepository` in `core:domain/storage`.

## Problem
The new page "Data and storage" shows the used space, clears photos, voice notes and files, and can do that by itself after a period. There is no
cloud and no second copy: what goes is gone. A mistake here destroys what somebody wanted to keep, or a message that was not delivered yet.

## Decision

### 1. What goes
Only content that is **whole** and that nobody needs any more. The message stays with its time, caption, reactions and place, and says "Removed from this
phone". A photo keeps its shape and blur, a voice note its length, a file its name and size.

| | Goes | Stays |
|---|---|---|
| Photo, voice note of the peer | COMPLETE | RECEIVING: it is still coming |
| Own photo, voice note | the message is Delivered or Read and none of its entries waits for an ack | everything the Outbox shows, waiting or failed: Send again needs the content |
| File of the peer | COMPLETE | WANTED |
| Own file | the peer has it, or its offer is over, and the offer itself was acked or taken back by the user | its offer still stands: the peer may tap it, or ask again after a cancel; an offer that never arrived: it failed, and the Outbox shows it |
| Saved messages | only with their own tick, never by a period | always otherwise |
| Texts, captions, keys, group messages, Live | never | |

One rule in the core decides this, in the transaction that deletes, so a message that starts to wait in between is safe. The number on the button is what
that rule would let go (`clearable`), not everything there is.

### 2. Removed is a state, not a gap
REMOVED is stored with the message, and for the other phone nothing has changed:
- A part or a message that comes once more (its ack was lost) is acked again and not stored.
- An offer of the same file with a new version is answered with FILE_COMPLETE, one with other content is acked and ignored, as for a file that is whole.
- No event is sent. The peer does not learn that it was removed; who still asks for a removed own file hears that the offer is over.
- Play, open, save, share and forward are not offered. Delete, reply and reactions are.

In Saved messages the content column is empty, which means the same.

### 3. Order and crashes
The rows first, in one transaction for each batch, then the files on the disk by the `FileCleaner`. A stop in between leaves files whose key is gone, and
the next start deletes them. The readable copies of the removed files in the cache go too. Then the database gives its free pages back to the phone.

### 4. Keep photos, voice and files
Forever is the default. With a period the rule of §1 runs at start, every 6 hours while the app runs, and when the period gets shorter. The age counts from when
the content was whole on this phone (`media_message` and `file_message` store it: a file tapped after 71 hours must not go an hour later), or when an own
message was sent, by the clock of this phone. A clock that jumped ahead removes nothing by itself: a sweep more than two days after
the last one is refused. The next one, at least an hour later, removes again, so somebody who opens the app once a week gets the cleaning too, one start later.

What the user has not seen stays: a period never removes the content of an unread message, and the age counts from the later of "whole" and "read".
A clear by hand takes it, since the user asks for it then.

### 5. Download files
After a tap (default), from verified people, from everybody I write to or have verified. The second and third ask for a file when its offer arrives, by the same way as a tap.
Never from a blocked person, never below 200 MB of free space, never for an offer that came before the choice, and never for a file the user declined or stopped; one that was on its way and broke off is fetched again. A file is never opened by itself.

### 6. Numbers
Sizes come from the stored size of each item, not from reading the content. "Text and keys" is what is left of the database and its log after that. Read
when the page opens and after a clear. "Passed on for others" is the counter of the relay in memory; it starts from zero with the app, and the page says so.

## Where this differs from the boards
- "Keep trying to deliver" and "Keep group messages" are drawn as existing. They do not exist: 72 hours is fixed (`OutboxTimeLimit`), and group messages are not
  removed by age. Both rows are left out until there is a choice behind them.
- "Largest chats" opens the photos of a chat on the boards. There is no such page; a tap opens the chat.
- A line under a kind says how much of it waits to be sent and stays.

## Tests that must be there
Saved messages stay with every kind but Saved chosen, and with every period. Photo, voice note and file stay while they wait, after they failed, and while an
offer stands. A cleared item is not asked for again: a repeated part, a repeated message, a repeated offer. A kill after each step of §3. `clearable` is what `clear`
removes. The database file gets smaller.

## Rejected
- **Delete the messages too.** The design keeps them, and a hole in a chat explains nothing.
- **Ask the peer for it again.** They may be far away or have cleared it themselves; a button that mostly fails is worse than none.
- **Clear a failed own photo older than the 30 days of Send again.** It is still shown in the Outbox; the user deletes it there.
