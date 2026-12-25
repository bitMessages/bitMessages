# Support for bitMessages

- **Questions and help:** write to kotlinyet@tuta.io, in English or Russian.
- **Bugs and ideas:** open an [issue](https://github.com/bitMessages/bitMessages/issues). Issues are public, so do not put messages, names or keys there.

## Before you write

- bitMessages works over Bluetooth, without the internet. Both phones need the app, Bluetooth turned on, and to be near each other.
- Allow Bluetooth for the app in the phone's settings. On Android 11 and earlier, also allow location and turn it on: Android requires it to search for Bluetooth devices.
- A message that cannot be delivered waits in the Outbox. After 72 hours it counts as not sent, and you can send it again.
- We have no server and no accounts, so we cannot restore deleted chats, a lost nickname or an erased phone.

## What to put in a bug report

1. The models of both phones and their Android or iOS versions.
2. The app version: Settings > About.
3. What you did, step by step, what you expected and what happened.
4. How far apart the phones were, and whether the app was open or in the background.
5. A screenshot if it helps. Check first that it shows nothing private.

Found a security problem? Please write to kotlinyet@tuta.io and do not open a public issue.

How the app treats your data: [Privacy policy](PRIVACY.md).
