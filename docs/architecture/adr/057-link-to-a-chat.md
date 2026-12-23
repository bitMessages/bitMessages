# ADR-057: A link opens a chat, through the component tree

Status: Proposed 2026-12-22 (deep link PR), for the lead's review. Reworked 2026-12-23 after Ruslan's review: a link the
app starts with goes through the component factories. Host-tested, not device-verified.

## Context
A tap on a message notification (M8) has to open that chat, on a cold start too. Inside the app the way exists:
`TabComponent.openChat` brings the Chats tab to front and puts the chat into its panels, and People uses it already.
Nothing outside the tabs could reach it. The scheme `bitmessage://` carries only the debug links of the device tests.

Decompose describes two ways (<https://arkivanov.github.io/Decompose/navigation/stack/deeplinking/>): pass the parsed
link to the root and build the initial stack from it, with the activity in the `standard` launch mode; or keep the root
and call a method on it from `onNewIntent`, for any other launch mode. In both, the platform parses the link and the
components get data, never a URL.

## Decision
- **The entry point parses, the tree gets data.** `AppLink` (`:feature:root`) is sealed with one case, `Chat(id)`, written
  `bitmessage://chat/<id>`. Anything else parses to null and is ignored.
- **A link the app starts with is a factory argument at every level** (the first way), and each level makes its first
  navigation state from it: `launchComponent(context, start, startLink)` → `RootComponent.Factory(context, startLink)` →
  `TabComponent.Factory(context, startChat, onOutput)` → `ChatsPanelComponent.Factory(context, startChat)`, whose first
  panels are the list with that chat open. Below the root it is a `ChatId`: the tabs know chats, not links.
- **The identity comes first.** The root's first screen depends on the identity, which is read asynchronously, so the
  chat is part of the root's configuration: `Waiting(chatId)` becomes `Tab(chatId)` once the identity is ready.
  Onboarding drops it: without an identity there is no chat. A phone still locked (`Locked`) keeps it.
- **A link in a running app is a call** (the second way), as the tree exists and must keep what the user has open:
  `LaunchComponent.openLink` → `RootComponent.openLink` → `TabComponent.openChat`, which People uses too. While the root
  still waits, the call only replaces the chat in its configuration, so the newest link wins and goes through the
  factories as well.
- **Restored state wins over the first state.** Saved navigation takes the place of every initial one, so a start link
  would be lost over it. `LaunchComponent` knows whether it restored anything: if so it makes the tree without the link
  and then opens it as in a running app. The chat of an earlier start stays in the saved configurations, where only a
  tree without saved children would read it: it does not open again. Android never has both, an activity made again
  does not ask for its old intent (`isNewLaunchRequest`).
- **iOS** hands a link over after the launch, before or after the first screen is made. `AppRoot` keeps one that comes
  before as the start link; one that comes after takes the running way.
- **Back** from the chat lands on the chat list, as from any other way in: the chat is the details of the Chats panels,
  not a screen on top of whatever was shown. If another tab was shown, back from the list returns to it.
- **The chat has to exist.** `RootStore` asks `ChatRepository.chat(id)` first, on a cold start before the tabs are made; a
  link to a chat that is gone opens nothing. The store checks, the component navigates. The answer for the first tabs is
  state, because the stack needs it whenever the identity becomes ready; the answer for a running app is a label.
  Chat ids are never used twice (`AUTOINCREMENT`), so an old link cannot open somebody else's chat.
- **The waiting chat stays in the configuration, not in the store.** The stack saves it with the screen it belongs to, so
  it outlives the process as before, and onboarding drops it with that screen. The component gives it to the store when
  the root is made, new or restored.
- **Emergency wipe wins.** While C11 is open the chat opens under it and C11 stays. Once a wipe started, links are
  ignored, and the new root after a wipe on iOS starts without one. A launch without a graph ignores links.
- **Links come from the app itself.** The id is a row number of this phone's database, so a link means nothing on
  another phone, and opening a chat sends read receipts. A web page or another app must not be able to cause that. In
  release builds Android declares no intent filter for it (a notification names `MainActivity` itself) and iOS ignores it
  in `openUrl`. Debug builds take it from outside too, for the device tests.

## Alternatives
- *Only the running way, also on a cold start* (this ADR until 2026-12-23): one path, but the root had to hold the link in
  a field outside its navigation, no factory showed that a component can start on a chat, and a locked phone whose process
  ended forgot it.
- *Always a new tree, `discardSavedState` and the `standard` launch mode* (what the Decompose page recommends): a tap on
  a notification would throw away what the user has open: the other tabs with their pages, a search, a place in a list.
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
