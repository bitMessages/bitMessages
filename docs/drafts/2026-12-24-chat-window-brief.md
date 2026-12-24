# Brief: a chat reads a window of its history (work order 3, B9, then B1-B5)

Contract: `core:domain/chat/ChatHistory.kt`. Paging 3 was looked at and refused with Ruslan (2026-12-24): its pages go past the
store straight to the UI, but `ChatStore` works on the messages (selection, reply, search, voice notes, reading), and each
change of a table loads the pages again.

## Core side (core-engineer), branch `chat/window`
- `ChatHistoryRepository` for private chats, Saved messages and the Live area. Window: 60 entries on each side of a place, 40 more per
  load, at most 240. Constants in one place, to be tuned by the measurement.
- Queries by key set `(sort_key, sender_seq, message_id)` over the index `private_message_chat_sort`, never OFFSET. `EXPLAIN QUERY PLAN`
  in a test: no scan of the table and no sort of a whole chat. A new index is a migration: ask the lead for the number first.
- Reactions and parts are read for the window only.
- Unread: the count is of the newest messages by arrival (`Chat.sq`, `newestPeerMessages`), while the screen sorts by `sort_key`. A
  message that came late over a relay can stand above read ones. `FirstUnread` is the first in display order among the unread;
  `markRead` leaves those that stand after `upTo`. When the stored count cannot say that exactly, count too few unread, never too many.
- `markRead`: compare with `markChatRead` and `markReadUpTo` (order used by the peer). The READ on the wire does not change. At most one
  receipt per second while scrolling, and the last one always goes.
- Tests: the cases of B1 and B2 in the order; a late message above; delete of the anchor, of the first unread one, of the whole window;
  a wipe while a window is open; 5,000 messages.
- Measure on the JVM and in a simulator, before and after, with 5,000 messages: time to the first window, time of one tick, memory.

## Screen side (app-engineer), after the core side
1. `ChatStore` reads the window; the sheets use `message`, forward and delete use `messages(keys)`, clear history uses `clear`. The old
   functions of `ChatRepository` go.
2. B1 and B2 in one pull request, then B3, B4, B5.
3. The list never scrolls to 0 by itself unless it stood at the end of the chat or the new message is yours.
