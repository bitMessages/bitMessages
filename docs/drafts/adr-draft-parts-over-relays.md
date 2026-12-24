# Draft: voice notes and photos in parts over relays: cost and queue rules

Status: **draft** · 2026-12-24 · branch `m3/relay`. **Simulated only, no phones.** For work order 3, D1 (photo of up to 128 KB).

## Measured in the simulation
`RelayedPartsSimTest`, whole runtime, a voice note of 16 full parts (131 072 B) as the stand-in for a photo. 5 kB/s each way on each link
(182 B in 36 ms, 30-60 ms delay). The sender and another phone each send the recipient a text every 2 s meanwhile; one seed per row.

| Hops | 128 KB whole after | Sender's texts, p50 / max | Another phone's texts through the relay, p50 / max |
|---|---|---|---|
| 1 | 35.3 s | 0.3 / 0.4 s | 0.4 / 0.5 s |
| 2 | 35.8 s | 0.5 / 0.6 s | 0.4 / 0.5 s |
| 3 | 36.2 s | 0.7 / 0.9 s | 0.6 / 0.8 s |
| 7 | 33.9 s | one text: 0.9 s | not measured |

Before the queue rules (test load as above, first version of the test): one hop never finished in 400 s and no text arrived; two hops 40 s with own
texts at p50 13 s, max 16.6 s, others' max 3.9 s; three hops 42 s, own max 19 s, others' max 6.2 s.

**All phones share 5 kB/s in total** (the pessimistic end: a relay cannot send while it receives), a text every 10 s:

| Hops | Whole after | Sender's texts, p50 / max | Others', p50 / max |
|---|---|---|---|
| 1 | 36.2 s | 0.4 / 0.4 s | 0.5 / 0.7 s |
| 2 | 89.3 s | 1.1 / 2.2 s | 0.7 / 1.0 s |
| 3 | 209.5 s | 3.5 / 5.9 s | 2.5 / 4.1 s |

With a text every 2 s from both phones on that shared air, two hops did **not** finish in 900 s. Open.

**16 phones**, 48 links, 12 parts (96 KB) to a phone that is no neighbor: 26.5 s, about 6 600 relayed frames, for 108 fragments. A directed packet
floods (ADR-020 B), so about 60 link writes per fragment. Two other phones' texts: p50 0.5 s, max 0.6 s.

## Queue rules in the branch
- Large = 6 fragments or more (the longest text has 5). Large packets wait behind small frames on every link.
- Our own are queued whole or refused, at most 5 per link. They take turns with relayed fragments; after 4 small relayed frames one fragment goes.
- A relay decides per link: a large packet goes there only if its rest fits, at its first fragment for that link. If no link takes it, the
  fragments get no ack; one that comes again, or from another neighbor, is decided anew.
- The 128 places per link are divided equally among the neighbors that can give something for it (at least 9 each), so none can use up another's.
- The fragment count is not proven. An unfinished packet holds room only for as many fragments to come as already came, until 5 s after the last
  one or until the link it came over goes. So two packets of one neighbor that start together can both be let in and then lack room; the
  refused fragments come again after 5 s.
- With 64 places the note in the room of 16 took 101.5 s instead of 26.5 s: five givers had 12 each.
- A relayed fragment goes again when 5 s passed since the last fragment of its packet was written, not since its own. Each round of sends
  counts apart.
- Our large packets leave 4 of the burst for packets to far peers free, and take no share when no link queued them.
- With 3 % of the writes lost (one write per frame), 96 KB over one relay arrive whole and once, with the texts, reactions, reads and deletes.
- With losses at 182 B per write a frame of 6 writes is lost far more often. In such a run (3 %) 2 of 12 parts came in 10 minutes. Open.
- No frame, wire number or schema change.

## Tried, no gain
At most 3 parts of a peer in the delivery window (core:messaging): the same times on the shared air at a text every 10 s. With a text every 2 s
the sender's texts waited half as long (p50 51 s instead of 105 s), but the note did not finish either. Not proposed.

## To decide
A photo in a room of 16 costs every phone air for a stranger. Either a limit on hops or size for photos, or a route for directed packets (ADR-020).
