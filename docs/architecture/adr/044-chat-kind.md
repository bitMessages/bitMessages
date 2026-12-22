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
   group's id is the row's id until groups have storage. There is no `Live` kind; the Live area is its own component.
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

`Private.peerCode` stays until the peer entity (ADR-055) replaces it.

## Alternatives

- Keep the flags: every new kind changes every model, and impossible pairs stay possible.
- Pass the chat down to `Messaging` and the DAO: the same guarantee inside the transaction. Not needed, because a
  message never changes its chat, and it would change the protocol layer for a rule of the app layer.

## Consequences

- One indexed read per message before a reaction or a delete.
- A `when` over a result stops compiling when a case is added, which is the point. So does
  `capabilities` when a kind is added. The readers that draw a kind (`is Private`, `== Saved`) are checked by hand.
