# Draft: a database that is damaged while the app runs

For the lead; it would become a part of ADR-006 (§4 and §6). No code yet.

## What happens today
- The launch reads only the first page. A damaged page behind it passes the launch (measured, `aTornPageShowsAtTheLaunchOrAtTheQueryThatReadsItAndTheFileStays`).
- The query that reads that page gets `SQLITE_CORRUPT`. `isDatabaseRefusal` calls this passing, so the list is asked again for ever, at last once a minute. The user sees an empty or
  a frozen list and no reason. Other queries work.
- Writes go on: messages from the air are stored and acked. A write that needs a damaged page fails, so its message is not acked and the peer sends it again.
- Nothing deletes the file. SQLCipher's default handler on Android returns at once when the codec is there (read in the byte code of 4.22.0; compare it with each update).

## 1. How is it told from a passing fault?
A full disk, a lock and an I/O error (`FULL`, `BUSY`, `LOCKED`, `IOERR`, `NOMEM`) say that something could not be done now. They stay as they are. `SQLITE_CORRUPT` says that what was
read is wrong. It passes only when the read itself went wrong once. So:

1. The first `SQLITE_CORRUPT` (or `SQLITE_NOTADB`) starts one check, never two at a time.
2. The check opens a **new read-only connection**, as the one for the copy of Saved messages, and runs `PRAGMA cipher_integrity_check`. It compares the HMAC of every page with the file,
   gives the bad ones back as rows and writes nothing.
3. It finds a page: done again after 5 s. The same page is bad in both: **lasting**.
4. It finds none: `PRAGMA quick_check` on the same connection. That is for a page that is whole and says something wrong (a fault of SQLite or of the memory). Not "ok": lasting.
5. Both say it is fine: a passing fault, one line in the log (the code only), and the query is asked again as today. After three such rounds in one process it counts as lasting, so that
   nothing goes round for ever.

Open: how long the check takes. It reads the whole file, so 500 MB may be many seconds. It must be measured on the Pixel before this is decided. Pages that are still in the log need
a look too: I do not know if the pragma reads them there.

Not `REINDEX`, not `VACUUM`, no repair: each writes into a file we do not understand.

## 2. Who tells the launch?
Every statement of a graph already goes through `DatabaseGate`. It is the one place that sees each error, whichever job asked, so features and repositories stay as they are.

- `core:database`: the gate reports the code to a `DatabaseHealth`, which runs the check and has `state: StateFlow<Fine | Damaged>`. It is made once per process beside the gate, not in the graph.
- `shared/logic`: `launchApp` gives that state to `LaunchComponent`. On `Damaged` it replaces the root by the screen, the way it swaps the root after a wipe.
- After a restart the launch passes again, since the first page is fine. The first query then finds the damage, and the check runs again. A mark on the disk that says "damaged" would be
  quicker, but it can be wrong after a repair of the file system. I would leave it out.

## 3. How does the app get to the screen without a loss?
The order, all by things we have:

1. The mesh stops first: nothing more is acked that could not be stored. Messages for this user wait at their senders (72 h).
2. `gate.seal()`, `awaitIdle()`: no statement writes into the damaged file any more. SQLite can spread the damage when it writes with a wrong page.
3. The root goes, the screen comes. **The file, its log and the key stay as they are.** No checkpoint: it would write the log into the file.
4. "Try again" is a new launch: a new gate, the version, then the whole check of §1, not only the first page. Fine: the app opens.
5. "Erase and start over" is the emergency wipe with its hold, as in ADR-006 §6.

The text of ADR-006 §6 says that the messages cannot be recovered. **Here that is not true:** the key is there, and most pages are whole. So this case needs a third button.

### The third button: "Save what can be read"
- It makes a new database `app.db.new` with the same key and copies table by table, in the order of the foreign keys, small ranges by the primary key. A range that says CORRUPT is split
  until the bad rows are alone, and those are left out. Rows whose parent is missing are left out too.
- At the end: the integrity check of the new file, then one rename over the old one, then the old side files go. A kill before the rename leaves the old file untouched, and the work
  starts anew. The rename must be exact: the old `-wal` beside the new file would be read as its log. So the new database is closed first, with its log emptied, and the old log is
  renamed away before the file is. A marker file says how far it is. This is the part that can lose everything, and the part to test with a kill at each step.
- The user hears how many messages could not be read, not which.
- What it needs: room on the disk for a second database, and SQL for each table that is kept in step with the schema. I estimate it as the larger half of the work.
- Identity, contacts' keys and group memberships come first in the order: with them a user can go on, even when most messages are lost.

### Smaller: only Saved messages and the people
Without the third button the wipe can still keep Saved messages (ADR-052), when that table can be read. The identity, the verified people and the groups would be lost.

## My recommendation
1. Now, before the beta: §1, §2 and the screen with its two buttons, but with another text ("Some of your messages can't be read"). A user who sees it can wait: nothing is deleted.
2. After the beta: "Save what can be read", when a real case shows that it is needed. The file stays until then, so it still helps the first users who meet it.

## Questions for Ruslan
- Is "Try again" plus "Erase" enough for the beta?
- May the app stay usable when only the messages of one chat are damaged? I would say no: a write into a damaged file can cost the rest. But the user then loses a working mesh over
  one bad page.

## Tests it needs
- A torn page of each table: `Damaged` comes once, and the file is byte for byte the same afterwards.
- A fault that passes (one query fails, the check is fine): the list goes on, no screen.
- A full disk, a lock and an I/O error never start the check.
- A kill in each step of §3, and "Try again" over a file that was made whole again.
- A wipe that starts during the check: the check ends, and the wipe is never held up.
