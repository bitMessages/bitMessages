# ADR-045: One message table per kind of chat

Status: Accepted 2026-12-22 (Ruslan). Schema 8, migration `7.sqm`. Amends the storage parts of ADR-035 (§8) and ADR-052.

## Context

One `message` table held private messages, the Live area and Saved messages. Its columns meant different things by the
kind of the chat: `sender` was an 8-byte peer id or a 16-byte fingerprint, null meant "mine" or "a note", and `sender_name`
was a Live nickname or the author of a forwarded copy. The table could state none of this. Every query of the private path
had to filter on the chat's kind, and one that forgot could send a note or change a Live row.

The schema declared foreign keys, but no driver turned them on.

## Decision

1. `private_message`, `live_message` and `saved_message`. A query of the mesh reads `private_message`, so it cannot reach a
   note or a Live row. Groups get their own table with their storage (M6).
2. Each table states what is always true of its rows: a private row is `RECEIVED` exactly when it has a sender, a sender is
   8 bytes there and 16 in the Live area, only a peer's message has hops, only an own one a delivery time.
3. The list of private statuses is not a CHECK. SQLite cannot change a CHECK without a new copy of the table, and M4 adds
   `FAILED`. The Live area lists its kinds and statuses: it has no Outbox, so none is planned.
4. A message id is in one table only. Live ids are public, so a peer can name one. Every insert of a message from the air
   asks `countById`, which looks in all three tables.
5. Foreign keys are on in every driver. Deleting a chat deletes its messages. `reply_to`, the reactions and the Outbox name
   a message without a reference: the message may be gone, not here yet, or in another table.
6. The migration copies private rows in the order of their rowid. The unread count compares rowids as the order of
   arrival, which is not the display order. Rows whose chat is gone are dropped; no query could show them.

## Alternatives

- Keep one table and add CHECKs by kind: a CHECK cannot read the chat's kind, so the kind would be stored twice.
- Reset the migration chain, which Ruslan allows once before the first beta: not needed, the migration is small and tested.

## Consequences

- `countById` does three lookups by primary key.
- An older build cannot open a schema 8 database; it shows the "Update" screen.
- A wipe reads Saved messages from a file of any schema from 6 to the current one (`savedToKeep`).
