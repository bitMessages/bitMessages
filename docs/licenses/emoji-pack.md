# Optional emoji pack on Android (`emoji.pack`)

The Android app can draw big emoji (messages of one to three emoji alone) with images from an emoji pack instead
of the system emoji font. **The repository ships no pack.** Without one, Android uses the system emoji font, iOS
always uses Apple Color Emoji, and single emoji that have a Noto animation play it either way.

## Where the file goes

```
app/androidApp/src/main/assets/emoji.pack
```

That is the only path the app reads (`EmojiPack.ASSET_NAME` in
`shared/ui/src/androidMain/.../screens/chat/emojipack/EmojiPack.kt`). `app/androidApp/build.gradle.kts` stores
`.pack` assets uncompressed so the file is memory-mapped rather than read into memory. No code change is needed:
add the file, build, and big emoji use it. Remove the file and the app goes back to the system font.

## Format

EPK3, version 2 or 3, as written by Telegram for Android (`TMessagesProj/src/main/assets/emoji.pack` in
https://github.com/DrKLO/Telegram; the format is in `TMessagesProj/emoji/FORMAT.md` there). It holds 64 by 64
images keyed `page * 4096 + index`, where page and index are the emoji's place in Telegram's `EmojiData.data`.
The app finds that place from `TelegramEmojiOrder.kt`, generated from `EmojiData.java` by
`scripts/emoji/telegram_emoji_order.py`. A pack built for a different emoji order shows the wrong pictures, so
regenerate that file from the `EmojiData.java` that matches the pack. Telegram 13.4.6 (`4a0740d`): 3,606 emoji
and 3,969 records, which match the generated table.

A damaged or unreadable file is logged under the tag `EmojiPack` and ignored; the app keeps the system font.

## License

- The reader (`EmojiPackReader.kt`) is a Kotlin port of Telegram's `EmojiPack.java` and the order table comes from
  `EmojiData.java`. Both are Telegram for Android code under the GNU GPL v2 or later, which BitMessage uses under
  GPL v3. The files say so in their headers.
- **The images in Telegram's `emoji.pack` are Apple's emoji artwork.** Telegram's GPL covers its code, not the
  artwork, and Apple licenses Apple Color Emoji only for use on its own platforms. That is why the repository does
  not include the file. Adding it to a public repository or a build you distribute is the owner's decision and
  risk. A pack you build from artwork with an open license (Noto Color Emoji, Apache-2.0 / OFL; Twemoji, CC BY 4.0;
  OpenMoji, CC BY-SA 4.0) in the same EPK3 layout and emoji order works the same way, with that license's
  attribution in the app's notices.
