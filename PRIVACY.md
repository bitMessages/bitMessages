# Privacy policy for bitMessages

Developer: yet1other
Contact: kotlinyet@tuta.io
Effective date: November 27, 2026

## In short

bitMessages sends messages directly between nearby phones over Bluetooth. We have no server, and we do not collect your data. There are no accounts, no ads and no analytics.

## What stays on your phone

- Your nickname, avatar and settings.
- Your encryption keys.
- The people you met in the app, whom of them you blocked or verified, your chats and groups, voice messages, photos, files and Saved messages.

We cannot see any of this. The app keeps its data out of Android cloud backup and marks its chat database as excluded from iPhone backup. A few technical settings, for example which permissions the app has asked for, and a file with your encrypted keys can be part of an iPhone backup, which Apple handles under its own terms. What opens these keys stays on the phone. The chat database and the files in your chats are encrypted on the phone. [How this works](WHITEPAPER.md).

## What other phones receive

- **Phones nearby.** While Bluetooth is on and the app runs, it sends your nickname, your public keys and a code for your avatar to phones nearby. This is not encrypted, and phones can pass it on. The keys stay the same until you erase them, so someone who listens in several places could recognize your phone.
- **Private chats.** Messages, voice messages, photos and files are end-to-end encrypted. Only your phone and the other person's phone can read them. Phones that pass them on cannot. The other person's phone also learns when you received or read a message, and when you are typing. You can turn off read receipts and the typing indicator in Settings.
- **Photos.** The app makes a smaller copy of the photo and sends that. The copy does not contain the information saved in the original file, such as the place where it was taken.
- **Files.** A file is sent as it is, with everything saved in it, such as its name and author. This also applies to a picture that you send as a file.
- **Groups.** Messages are end-to-end encrypted: only the phones of the members can read them. Everyone in a group, and everyone invited to it, gets the list of its members with their names, avatars and public keys. Whoever writes sees which phones received the message. Someone you blocked still gets what you write in a group you are both in.
- **Live area.** It is public and not encrypted. Anyone in range can read and keep what you write there, together with your nickname.

We do not sell data or share it with third parties. If you share, save or open something with another app, that app gets it from you, and its own policy applies.

## Permissions

- **Bluetooth:** to find nearby phones and exchange messages.
- **Microphone:** to record a voice message, only while you record it.
- **Camera:** to take a photo when you choose Camera, and to scan a friend's QR code when you verify them. The scanner stores no pictures. On Android the phone's own camera app takes the photo.
- **Adding to Photos (iPhone):** to save a photo when you choose Save. The app sees only the photos you pick, not your library.
- **Notifications:** to show new messages.
- **Location, only on Android 11 and earlier:** Android requires it to search for Bluetooth devices. The app does not use your location.

## How long data is kept, and how to delete it

- **Chats and groups** stay on your phone until you delete them. A message you delete in a group stays on the phones of the others.
- **Live area** messages are hidden after one day and deleted soon after. By default the app also clears them when you come to another area after some time away.
- **Emergency wipe** erases your chats and groups, the files in them, the people you met, and your keys. It also erases Saved messages, unless you choose in Settings to keep the text notes there.
- **Removing the app** removes its data from an Android phone. On an iPhone, some keys may stay in the system's secure storage.

A message you delete for everyone is removed from the other phone when that phone receives the request. We cannot erase what other people keep on their phones, and we hold no data of yours to delete.

## Children

bitMessages is not directed at children, and we do not knowingly collect data from them: we collect no data from anyone. The app has no accounts, so it does not check age. Parents should know that the Live area is an open chat with people nearby, and that anyone in range can read it and write in it.

## Changes and questions

We publish every change on this page with a new date. Questions: kotlinyet@tuta.io.
