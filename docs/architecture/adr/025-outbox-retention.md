# ADR-025: Outbox retention 24 h or 72 h

Status: **Decided** by the developer · 2026-11-27: setting 24 / 48 / 72 h, default 72 h. **Built so far:** 72 h fixed
(`OutboxTimeLimit`), no setting ([ADR-063](063-data-and-storage.md))

## Context
Fixed range: 24-72 h, then Failed. The design already has a Settings choice "Outbox period (24/48/72 h)" and
the developer note "Outbox period: 72 h (approved)".

| Effect | 24 h | 72 h |
|---|---|---|
| Delivery in sparse areas (people meet again next day or two) | lower | higher |
| Retry work (event-driven, so mostly on reachability) | less | a little more |
| Storage: Outbox rows, group cache, `received_id` tombstones (period + 24 h) | smaller | 3× |
| Previous group epoch key kept | 24 h | 72 h (less forward secrecy) |

## Options
| Option | Pros | Cons |
|---|---|---|
| A. Fixed 24 h | least state | many Failed in sparse use |
| B. Fixed 72 h | best delivery | longest key retention |
| C. Setting 24 / 48 / 72, default 72 (recommended, matches the design) | user choice; design ready | tombstone retention must follow the maximum (72 h + 24 h) |

## Decision
C. Changing the setting applies to new messages only; existing entries keep their `expires_at`.
