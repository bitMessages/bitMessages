# ADR-057: A link opens a chat, through the component tree

Status: Proposed 2026-12-22 (deep link PR), for the lead's review. Host-tested, not device-verified.

## Context
A tap on a message notification (M8) has to open that chat, on a cold start too. Inside the app the way exists:
`TabComponent.openChat` brings the Chats tab to front and puts the chat into its panels, and People uses it already.
Nothing outside the tabs could reach it. The scheme `bitmessage://` carries only the debug links of the device tests.

Decompose describes two ways (<https://arkivanov.github.io/Decompose/navigation/stack/deeplinking/>): pass the parsed
link to the root and build the initial stack from it, with the activity in the `standard` launch mode; or keep the root
and call a method on it from `onNewIntent`, for any other launch mode. In both, the platform parses the link and the
components get data, never a URL.

## Decision
- **The root is kept and told** (the second way). The first does not fit: `MainActivity` is `singleTop`, the tree
  is retained, and the first screen depends on the identity, which is read asynchronously. An initial stack built from a
  link would show a chat before the app knows whether there is an identity at all.
- **One path:** entry point → `AppLink.parse` → `LaunchComponent.openLink` → `RootComponent.openLink` →
  `TabComponent.openChat`. `AppLink` (`:feature:root`) is sealed with one case, `Chat(id)`, written
  `bitmessage://chat/<id>`. Anything else parses to null and is ignored.
- **Cold start.** The root holds one link, the newest, until the tabs are shown. Onboarding drops it: without an
  identity there is no chat. A phone still locked (`Locked`) keeps it until the identity can be read.
- **Back** from the chat lands on the chat list, as from any other way in: the chat is the details of the Chats panels,
  not a screen on top of whatever was shown. If another tab was shown, back from the list returns to it.
- **The chat has to exist.** The root asks `ChatRepository.chat(id)` first; a link to a chat that is gone opens nothing.
  Chat ids are never used twice (`AUTOINCREMENT`), so an old link cannot open somebody else's chat.
- **Emergency wipe wins.** While C11 is open the chat opens under it and C11 stays. Once a wipe started, links are
  ignored, and the new root after a wipe on iOS starts without one. A launch without a graph ignores links.
- **Links come from the app itself.** The id is a row number of this phone's database, so a link means nothing on
  another phone, and opening a chat sends read receipts. A web page or another app must not be able to cause that. In
  release builds Android declares no intent filter for it (a notification names `MainActivity` itself) and iOS ignores it
  in `openUrl`. Debug builds take it from outside too, for the device tests.

## Alternatives
- *Initial stack from the link* (Decompose's first way): see above; it also needs a second path for a running app.
- *A navigation library with URL routing:* a second navigation beside Decompose for one kind of link.
- *Links for other people* ("add me", a profile by peer code): a different thing, with an address that is valid on every
  phone. It would be a new `AppLink` case and a decision of its own about what an outside link may do.

## Known behaviour
- Android 12 and older let another app start `MainActivity` by name with such a link: it opens a chat on the user's own
  screen and gives nothing back. Android 13 and newer block it for apps that target 33 and up, as no filter matches.

## To verify on a phone
Debug build, `adb shell am start -a android.intent.action.VIEW -d "bitmessage://chat/<id>"` and
`xcrun devicectl device process launch --payload-url "bitmessage://chat/<id>"`: app closed; in the background on another
tab; with that chat open; with another chat, a sheet or a profile open; with C11 open; rotate right after (it must not
open again); back from the chat.
