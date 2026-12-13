# ADR-037: a neighbor that comes back after a Duplicate close wins

Status: **Decided** 2026-12-13 (lead), not device-verified. Amends the duplicate rule of §4.1. No frame changes.

## Context
A phone can end a link without the neighbor knowing: an iOS peripheral cannot hang up, and on Android another GATT
server can hold the connection (V2 D6). With the hop-ack rule it ends the link at 10 s, while an idle neighbor counts
it Ready for up to 45 s. If the neighbor has the lower `PeerId` and is the central of that stale link, the link wins
the duplicate rule against every new one. The close as `Duplicate` is on purpose, so there is no backoff.
Simulated with two link managers: 35.0 s without a link, 7 connects.

## Decision
A Ready link that refused a link the neighbor opened to us is marked for 30 s
(`LinkTimeouts.DUPLICATE_REFUSED_MS`). If the neighbor opens another one in that time, the new link wins and the
marked one closes as `Duplicate`. The mark goes with the link.

Both phones agree: a phone does not connect to a neighbor it counts as linked, so a second connect means that it no
longer has the old link. For it the new link is the only one. Simulated after the change: linked again within 5 s,
2 connects, stable for 2 min. The first duplicate is decided as before.

## Rejected
- **Backoff after a Duplicate close:** fewer connects, but still no link until the 45 s end.
- **A silent link must not win:** a healthy idle neighbor is silent for up to 20 s, so the two phones could choose
  differently at an ordinary duplicate.

## Consequences
- One connect is still wasted, about 1 s plus the connect time.
- If the neighbor does count the old link, but meets us twice in 30 s under two new addresses, the phones choose
  differently and lose both links once. They then connect again. Not seen; it needs two address changes in 30 s.
- The HELLO's `PeerId` is not authenticated. A phone in range that claims a neighbor's id could already replace a
  link in some roles (the newer link of the same central wins); now two connects do it in the other role too. It
  costs a reconnect, never a message or a key.
- **The 4.1 s death after a duplicate close:** less likely overall, unchanged per close. An ordinary duplicate closes
  exactly as before. The loop made up to 7 such closes in 35 s; now there are at most 2.

## Text for §4.1, **Duplicate link**, append
"Exception: if a Ready link refused a link that the neighbor opened to us, and the neighbor opens another one within
30 s, the new link wins. The neighbor does not connect while it counts us as linked, so the Ready link is one it ended
and whose hang-up did not reach us."
