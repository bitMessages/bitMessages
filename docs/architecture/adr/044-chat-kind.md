# ADR-044: A chat has one sealed kind

Status: Accepted 2026-12-22 (Ruslan). Replaces the Boolean flags of the chat models.

## Context

A chat was a private chat unless a flag said otherwise: `ChatHeader.saved`, `Row.saved`, `Row.group`,
`ChatHit.saved`. Flags can contradict each other, and a new kind of chat needs a new flag in every model. Saved messages
(ADR-052) were a private chat with an empty peer code.

`ChatRepository.setReactions` and `deleteMessages` took a message key without its chat and returned a Boolean. The
repository had to try Saved messages first, a key of another chat was acted on there, and the reason of a refusal was lost.

## Decision

1. `ChatKind` in `core:domain` is a sealed type: `Private(peerCode)`, `Saved` and `Group`. The header, the chat screen, the
   Chats rows and the search hits carry it instead of flags.
2. A kind is added with its first user. `Group` is there for the Chats row that draws one, as a `data object`: the
   group's id is the row's id until groups have storage. (There was no `Live` kind here; see the amendment.)
3. "Not known yet" is null, never `Private("")`. Until the header is there, no action that depends on the kind does
   anything. The top bar and the empty chat are still drawn as a private chat for that moment, as before.
4. Every `ChatRepository` call on a message names its chat. For reactions, deletes and details a key that is not a message
   of that chat does nothing. The repository checks this, because messaging finds a message by its id alone. The reply
   target of `sendText` is not checked: the screen offers only messages of its own chat.
5. Such a call returns a sealed result. The store handles every case: silence where the user got what they asked for,
   a notice where nothing happened and the user cannot see why.

6. `ChatKind.capabilities` says what a chat of a kind can do: reply, react, delete for everyone, delivery times, a profile,
   and the actions of its row on Chats. Screens and menus ask it instead of the kind. A capability is declared with the code
   that reads it, and has no default. The kind is still asked for how a chat looks. Saved messages takes no pin, archive or
   mute (Ruslan, 2026-12-22): it has its own section on Chats.

`Private.peerCode` stays until the peer entity replaces it (part C of ADR-055).

## Alternatives

- Keep the flags: every new kind changes every model, and impossible pairs stay possible.
- Pass the chat down to `Messaging` and the DAO: the same guarantee inside the transaction. Not needed, because a
  message never changes its chat, and it would change the protocol layer for a rule of the app layer.

## Consequences

- One indexed read per message before a reaction or a delete.
- A `when` over a result stops compiling when a case is added, which is the point. So does
  `capabilities` when a kind is added. The readers that draw a kind (`is Private`, `== Saved`) are checked by hand.

## Amendment 2026-12-22 (accepted by Ruslan): the Live area is a chat kind

Replaces the last sentence of decision 2. Ruslan's order: private chats, Saved messages and the Live area are one screen, and
only capabilities tell them apart.

7. **`ChatKind.Live` is added**, a `data object`. Decision 2 asks for a first user of a kind; the chat screen is it now. The
   database has had a chat row of this kind since M3 1.4.
8. **The Live area is served by `ChatRepository`**, as Saved messages are. The Live implementation in `core:data` stays behind it,
   with its own tables, stream and retention. `ChatComponent` opens the Live chat by its `ChatId`. `feature:live`, its store,
   its menus and `LiveContent` go: they are second copies of the message list, the composer and the menus.
9. The capabilities that come with it. A flag still comes with the code that reads it.

| Capability | Private | Saved | Live |
|---|---|---|---|
| `showsAuthors`: name and code above a bubble; a tap opens the author's menu | no | no | yes |
| `reactionsPerPerson` (replaces `canReact`) | 8 | 8 | 0, then 1 with ADR-046 |
| `maxTextBytes`: the counter and the limit of Send | 4 096 | 4 096 | 500 |
| `acceptsForwards`: offered as a target of Forward | yes | yes | **no** |
| `canAttach`: the attach and voice buttons | yes | as today | no |
| `canHide`: "Hide on this phone" instead of Delete | no | no | yes, with ADR-046 |
| `canSendAgain`: a message that was not sent stays in the list | with M4 | no | yes, with ADR-046 |
| `sendsVoice`: the mic (added with voice notes, 2026-12-23) | yes | yes, with ADR-052 amendment 1 | no |
| `hasGreeting`: the wave in an empty chat, one tap sends it (2026-12-23) | yes | no | no |
| `canReply` | yes | yes | yes |
| `hasProfile`, `canDeleteForEveryone`, `hasDeliveryInfo`, `canPin`, `canMute`, `canArchive`, `canDelete` | as before | as before | no |

10. `ChatMessage` gets the author (`Peer`, ADR-055), null for you and in a chat of two. The lines "Alex joined the area" and
    "You left the area" are entries of the same list, not messages: they cannot be selected, quoted or searched.
11. The words of a kind (the status in the top bar, the first line, the hint of the composer) are how a chat looks. They are asked
    of the kind, in one place of the UI.

12. **The shared screen brings nothing into the Live area that ADR-046 or ADR-011 closes** (Ruslan): no forward into it, no delete for
    everyone, no typing, no delivery or read ticks, no attachments or voice, no Outbox, no Block before M5. Each is off by a
    capability, not hidden by the screen, and the repository refuses it as well. A test goes through the whole list, so a
    feature added to the chat screen later is off in the Live area until an ADR opens it. Forwarding a Live message out, to a
    private chat or to Saved messages, stays as ADR-046 §9 has it.

**Rejected: a capability profile beside `ChatKind`,** for a Live component of its own. The two components would share the screen but
not the store, so selection, search, quotes, the emoji panel and every later feature would be written twice, and the table of
capabilities would have two homes. The price of the choice is that a private chat and a public area share one type: that a
private message can never go into the public area rests on `acceptsForwards` and on the check in the repository, and both
have a test.
