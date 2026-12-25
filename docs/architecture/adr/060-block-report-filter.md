# ADR-060: Block, report, and the filter of the Live area

Status: **Proposed** 2026-12-25 (lead), for Ruslan. First part of M5; verification by QR stays as [ADR-013](013-verification.md) says and is the second.
Extends [ADR-046](046-live-area-v2.md) §10 and [ADR-055](055-peer-and-avatar.md) §7.6.

## Context
Anybody in range can write in the Live area and open a private chat. Today the user can only hide a message or mute a chat. `Peer.blocked` is always
false; the page of blocked people and the dialog exist as designs.

Both stores ask for more than blocking when people see content of others:

| Asked for | Apple, guideline 1.2 | Google Play, user generated content |
|---|---|---|
| Block a person | yes | yes |
| Report content and people | yes, with an answer in time | yes, in the app |
| Filter | "a method for filtering objectionable material from being posted" | objectionable content defined and forbidden |
| Rules the user accepts | — | yes, before they can post |
| Published contact | yes | — |

There is no server and no account: nobody can be removed from the network, and there is nobody to report to but the developer.

## Decision

### 1. Block
A block is a rule of this phone. It is about a key, and the blocked person is not told.

| | While somebody is blocked |
|---|---|
| Private content (text, voice, photo, file, reaction, edit, typing) | dropped after decryption, not stored, no notification, **no delivery ack**: they see "Sent", as if this phone were away |
| Live messages and reactions | new ones are not stored; those already here are left out of the list, the search and the counts, and are back after an unblock |
| Own content waiting for them | cancelled when the block starts; nothing is sent to them later, no typing and no read receipt |
| A file on its way | cancelled |
| Their packets for others | relayed as all others: a relay cannot be used to find out who blocks whom, and the mesh keeps its paths |
| The private chat | stays with its history; in place of the composer "You blocked Sam" and Unblock |
| Chats, People | the row stays and says "Blocked"; not counted as somebody nearby |

- **Unblock** brings back what was here before. What was sent meanwhile is gone, except what their phone still repeats (72 hours).
- **Limits, said in the dialog in plain words.** The announce of a phone is public: a blocked person still sees that this phone is near, its name and
  avatar. With a new identity they are a new person. The text "or get your photo" in `chat_blocked_body` goes.
- The sweep of ADR-055 §7.6 never takes a blocked peer. The emergency wipe takes the list.
- **Where:** the private chat's menu, the profile, the menu of a Live message. The list is in Settings, Privacy.
- **Storage:** a table of its own, `blocked_peer(peer_id, fingerprint, nickname, since)`, because an author of the Live area may have no `peer` row.
  The next schema number, with a migration test. The set of blocked ids is kept in memory by one owner in `core:messaging`; it is read before
  the first packet is handled after a start.

### 2. Report
- In the menu of a Live message and in the dialog of Block. It opens the **mail app** with a letter to the address of `SUPPORT.md`: the text of the
  message, the author's fingerprint, the time, the version of the app. The user sees all of it and sends it, or does not.
- From a private chat only the fingerprint is filled in; the user adds what they want to show.
- The app itself sends nothing over the internet, as before. Without a mail app the letter can be copied.
- After the report the app offers to block the person and hide the message.
- What the developer can do: answer, and add words to the filter. The text says so and promises no removal.

### 3. Filter of the Live area
- A list of words and stems (English, Russian) in the app, written by us. On by default; the switch is in Settings, Privacy.
- **Writing:** a message that matches is not sent. The composer says why and keeps the text.
- **Reading:** a message that matches is stored, collapsed to "May be offensive" with Show, and makes no unread count.
- The comparison ignores case, invisible characters and look-alike letters (`InvisibleText`, the table of `NicknameTail`). Whole words or stems from
  the start of a word, never a part in the middle.
- Names go through the same list in the Live area: a name that matches is shown as the code alone.
- Private chats are never filtered. The switch says "Live area".

### 4. Rules
Before the first own message in the Live area a sheet shows five short rules (public, no insults, no sexual content, no threats, no spam) and the link to
the privacy policy; "Agree" is stored once. Reading needs no agreement.

## Consequences
- Two people who both use the app can still meet in the Live area whatever a third does. This is the nature of a mesh and is said in the store's notes for the review.
- **Risk that stays:** the same guideline says that apps used mainly for random or anonymous chat do not belong on the App Store. The store text
  should put private chats first and the Live area second.
- A missing ack makes the blocked phone repeat for up to 72 hours. It costs radio time, but an ack would say "Delivered", which is not true.

## Alternatives
- *Tell the blocked person:* honest, but it invites a new identity and anger at somebody who stands next to them.
- *Drop the packets of a blocked person in the relay:* others would lose messages, and it would show who blocks whom.
- *Reports over the internet to a server of ours:* the app would need a server and would send content of others without a second look.
- *Shared block lists over the mesh:* one group could silence a person for everybody.

## Order of work
1. core: `blocked_peer`, the owner of the set, the rules of §1 with simulations. 2. app: Block, Unblock, the list, the state of the chat. 3. Filter and rules
of the Live area. 4. Report. Then QR (ADR-013) as an order of its own.
