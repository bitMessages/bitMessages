# ADR-061: Groups: the group key in detail, and up to 50 members

Status: Accepted 2026-12-26 (developer: the group key stays, 50 members if the simulation carries them; it does, with the two changes under Size). The group key of [ADR-012](012-group-keys.md) stays (developer, 2026-12-26); this fills in what it left open and corrects
three points. Replaces the number of [ADR-024](024-group-size.md).

## Context

ADR-012 is from before the first code: an epoch key, a chain per sender, one signed broadcast per message, per-member acks, a cache that members sync
inside Noise. Read against the code of today:

- **Why 16.** ADR-024 counted acks and new keys, not the text: the text is one broadcast for any number of members. A directed packet to somebody who is
  no neighbor goes out on **every** link of every relay (`route`), so each of the 15 acks is a flood of its own. With 50 members that is 49 floods for
  one text, and two texts in a row use up what one neighbor may hand us (burst 120, then 20/s). The acks are the limit, and nothing else.
- **An added member could read back.** Who gets the epoch key can compute every chain of that epoch from its start. ADR-012 makes a new epoch only when
  somebody is removed.
- **A write to the key store for each message** is slow and wears the store.
- GROUP_MESSAGE is not relayed yet: the router drops it, because it checks no signature of it.
- Texts of 4 096 B do not fit "padded 256/512", and broadcasts have no fragments.

## Decision

**Size.** 50 members, the creator included. The packets can name 255, and a phone takes any list up to 255, so that a later version can raise the number
alone. The simulation (`core/mesh/src/androidHostTest`, 20 seeds, 2026-12-26; the share of texts that reach a member with a path to the author):

| Members | One place, 1 own link (today) | One place, 3 own links | Three clusters, 3 links, 5 hops (today) | The same, 7 hops | 7 hops, asking and calm acks |
|---|---|---|---|---|---|
| 16 | 99.9 % | 100 % | 99.9 % | | |
| 32 | 96.5 % | 100 % | 94.3 % | 100 % | |
| 50 | 84.7 % | **100 %** | 88.6 % | 99.6 % | **99.9 %** |

The shares of the relays refuse nothing: the busiest relay carries 6 packets/s, 9 in its peaks. Texts are lost where a chain is longer than the hops
allow, and a repeat stops at the same place. So 50 needs both:
1. **Three own links per phone** instead of one. The first thing measured in the big device test. If the phones do not hold three, groups start with 16.
2. **7 hops also in dense places** instead of 5, for all broadcasts: done, [ADR-062](062-hop-limit.md).

Not in the simulation: 50 radios that share the air in one place, and the time of the cryptography.

**Acks are one broadcast for all authors.** A member says "what I have": for each author the counter up to which nothing is missing, 5 B each, at most
250 B. It is a group message of its own kind, encrypted and padded as every other, so relays see no difference. It goes 2 to 4 s after something new in a
group of up to 8, 5 to 15 s up to 16 members, 10 to 30 s above, by chance within that time, and at most one is on its way. It has a **counter and a chain of its own**: one that is
lost must leave no gap among the texts. Up to 24 authors fit the 256 B packet, more the 512 B one. So 50 members cost about 5 packets a second (one neighbor may hand us 10) while
people write and none in silence, however many texts and authors there are. "Delivered to 12 of 49" comes from these.

**Keys**

| Item | Rule |
|---|---|
| Epoch | a new one for **every** change of the members, added or removed; several people added together are one change. A rename is no new epoch |
| Epoch key | 32 random bytes from the creator, in Noise to each member. From it: a tag key and the first chain key of each member, then it is deleted. The creator keeps it until everybody has it, 72 h at most |
| Chain, message key | as ADR-012. **No skipped keys are stored**: for each author one chain key, behind the counter up to which nothing is missing; a text beyond a gap is opened by hashing from there, at most 1 024 steps, and once 65 536 when a gap of over 72 h is given up |
| Own chain in the key store | written ahead for 16 messages before the first of them is sent. A crash loses up to 16 counters and never uses a key twice |
| Others' chains | written at most every 5 s. After a crash an old message can be opened again and is dropped by its counter |
| Previous epoch | 72 h, for messages on their way |

**Packets**
- **Relays learn little:** no epoch and no member index in the open, and counter, chain and "who lacks it" are masked with a key of the group. The id of a message is computed
  from group, epoch, author and counter, so nobody can take the id of another one's.
- GROUP_MESSAGE: one packet of up to 1 024 B, padded to 256, 512 or the full size. A longer text is up to 6 packets, each with its own counter, key and
  signature; it is shown when all are here.
- Relays check the signature against the sender's announce as for the Live area, and count it into the sender's share of broadcasts.
- The list: each member with noise key, signing key and nickname, about 100 B, signed by the creator with the epoch. 50 members are 5 KB. A whole list goes
  only in an invitation; a change goes as "added these, removed those" with the signature over the whole new list, one or two packets.
- The list has a revision beside the epoch, one more for every change, also a rename. A phone takes only a higher one, and only from the creator's own session.
- New numbers: GROUP_ANSWER 0x34 ("declined", "send me the whole list"); `moreFeatures` bit 10, only then somebody can be invited.

**Somebody was away.**
- The author repeats a text while a member in reach lacks it: after 20, 40, 80, 160 and 300 s (above 16 members the first after 40 s), from the start again
  when a member comes back, at most one repeat a second for all texts. The repeat names up to 7 members who lack it, one byte each, encrypted.
- **A repeat is a new outer packet** (id, time, signature) around the same counter and ciphertext: relays drop a packet they have seen for 30 min, and one
  whose time is over 15 min old. The author's signature of a packet covers tag, epoch, author, counter and ciphertext, so members need no second one inside,
  and a copy that another member hands over proves its author as well.
- In "what I have" the entry of the phone itself is its floor: what it wrote up to there is nowhere any more. Who waits for it gives it up, and the author stores it as lost, not as delivered.
- The router holds up to 64 copies that wait for their turn; groups and Live share these places.
- Who gets a copy of something it has says "what I have" once more: its last one was lost, and the author would go on for ever.
- Members keep the ciphertexts for 72 h and give each other what is missing over a session (SYNC_INVENTORY is the same "what I have"): when the session is new,
  and when a member hears that a neighbor with a session has more. What comes this way is not checked for its age.
- A gap older than 72 h is skipped. Who comes back after the creator erased the epoch key gets a new epoch, at most one an hour for this reason. Nobody but the creator hands
  out the key.

**Members**
- Only the creator adds, removes and renames.
- An invitation is a question, Join or Decline. It brings the list **and** the epoch key, else every Join would be a new epoch: 49 of them for a full group.
  Until Join, packets of the group wait unopened, 72 h at most, and this phone says nothing in the group; Join opens them. Decline deletes all of it, is
  remembered, and tells the creator, whose phone then makes a new epoch. From somebody blocked an invitation is dropped.
- A new member sees what is written from the invitation on.
- Join, leave and "what I have" are group messages of their own kinds, so relays see no difference. Who has not joined does not count in "Delivered to N of M".
- A removed member reads nothing of the new epoch. A phone that has not got the new key yet still writes with the old one, and they can read that.
- Who leaves says so; the others hide them at once, the creator's phone then makes a new epoch.
- **If the creator leaves or loses the phone, the group stays as it is:** everybody can write, nobody can be added or removed.

**Blocking** ([ADR-060](060-block.md)): messages of a blocked member are not shown on this phone, but are kept for the others and counted as "have". They
still see what I write in the group; the dialog says so when we share one.

**Storage.** `group_chat`, `group_member`, `group_message` (own table, ADR-045), `group_packet` (72 h), `group_seen(group, member, author, counter)`. Keys only
in the key store. Counter and text are stored before anything is sent.

**Screen.** The one chat screen with `ChatKind.Group` (ADR-044); the chat's id is enough, the group's own id never leaves the core. New group, the group page and the
question before leaving are `feature:groups`; `feature:groupchat` is deleted.

## Options for the size

| | Cost with "what I have" | |
|---|---|---|
| 16 | about 2 packets/s while people write | small for a camp or a hike |
| 32 | about 3 | the safe step |
| **50 (chosen)** | about 5; a new epoch is 49 directed messages, up to a minute when nobody has a session yet | needs the simulation |
| 100 and more | 10, the whole share of broadcasts of one neighbor | only without "delivered to N", as a channel; not now |

## Consequences

- The external crypto review has the chains, epochs and the key store in its scope.
- "Delivered" in a group comes some seconds later than in a private chat.
- Forward secrecy holds inside an epoch only once every member has the key, because the creator keeps it until then.

## Order of work

1. Simulation (done). 2. Domain types, tables, migration.
3. Keys and packets, relaying of GROUP_MESSAGE. 4. Invite, join, leave, remove. 5. Screens. Steps 1 to 5 are the first version: texts and replies.
6. Reactions, edit, delete. 7. Photos and files.

**Avatar (2026-12-29, Ruslan: groups get one).** As ADR-055 §9 planned: the three bytes of a person's avatar, in the list the creator signs; a shape, an emoji or
the first letter of the name, in one of 28 colors. Only the creator changes it. Without a choice it is made from the group's id. A photo stays for after the beta, as for people.

**Whose invitation (2026-12-29, review of the screens).** A creator can call a group "Alex #3F2A". So the notification of an invitation says who asks, with their code.
Blocking somebody, wherever it is done, ends their open invitations on this phone, in the same transaction and without a word to them.

**The screens (2026-12-29, design approved by Ruslan; sizes, states and motion are on its boards, page "Round 29 Dec").** The create button stands beside the search field.
"New message" is a sheet of the chat list, and New group is three steps in it: people, name, avatar. The page of the group replaces the members page. An invitation is a sheet with
Join and Decline; it no longer stands in place of the chat. Where the boards and this ADR differ:

| Boards | In the app |
|---|---|
| "You see only messages sent after you join" | A new member sees what is written **from the invitation on**; three texts say so |
| The row of an invitation has the name alone | The name **and the code** of who asks, in the row, the sheet and the notification |
| The sheet of an invitation has Join and Decline | Also "Block", small, under them: somebody unknown has no profile here to block them from |
| "Default, made from the group id" in New group | There is no id before Create. The first avatar is picked at random and sent as a choice; "Use default" leads back to it there. In a group that exists it is the one of the id |
| "No answer yet" and "Not reached yet" for everybody | Only the creator's phone knows; the others see "Invited" |
| "New key sent" after a removal | Left out: the key goes to each phone when it comes into reach |
