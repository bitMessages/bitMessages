# ADR-053: Emoji section, big emoji and Noto animations

Status: Accepted 2026-12-16 (PR 23). Not device-verified.

## Context
The chat composer needs an emoji section, and messages of emoji alone are drawn large (Big-emoji.dc.html). Ruslan wanted
them animated as in Telegram. Telegram's animations and its emoji images (Apple's artwork) can't be used in a GPL v3 app.

## Decision
- **Emoji font:** the platform's system emoji everywhere, on Android and iOS: big emoji, the emoji section and text. The app
  ships no still emoji images.
- **Emoji section:** a Decompose child in `ChatComponent.panelSlot`, opened from the composer. The slot is created before the
  menu, sheet and dialog slots, so Back closes those first. Picks and Backspace work at the cursor or on the selection.
  The section draws to the window's edge and its grid scrolls under the navigation bar. Its height follows the keyboard's,
  at most half the window.
- **Big emoji:** a message of one to three emoji alone, with no line break, quote or "Forwarded from", is drawn without a
  bubble at 64, 48 or 40 sp (growing with the font scale up to 2x). A peer chose the text, so each emoji must also pass the
  reaction rules of ADR-035 (`ReactionEmoji`). Anything else keeps the bubble.
- **Animation:** the Noto Emoji Animation set (Google, CC BY 4.0), played with Compottie (MIT).
  - A single big emoji plays once when it appears, also when it is scrolled back into view.
  - A tap on an emoji of a one-to-three emoji message plays that one once; a tap while it plays does nothing.
  - Each play ends on the still frame, which is the system emoji. On iOS the style changes from Noto to Apple there.
  - Under the system's reduce-motion setting nothing plays.
- **Touch:** a tap on an emoji never opens the message menu. A long press, or a tap beside the emoji, does. Screen readers
  get the menu as the main action and each animation as a custom action.

## Which emoji are animated
124 common emoji have a bundled animation (`core/resources/.../files/emoji/noto`, unchanged files):

☕ ☺️ ⚡ ✅ ✌️ ✨ ❤️ ⭐ 🌈 🌟 🌸 🌹 🍀 🍕 🎁 🎂 🎃 🎈 🎉 🎊 🎶 🐱 👀 👇 👈 👉 👋 👌 👍 👎 👏  
👑 👻 💀 💋 💐 💓 💔 💕 💖 💗 💙 💚 💜 💞 💥 💩 💪 💫 💯 🔥 🖤 😀 😁 😂 😃 😄 😅 😆 😇 😈 😉  
😊 😋 😌 😍 😎 😏 😐 😑 😒 😔 😘 😚 😜 😞 😡 😢 😤 😩 😬 😭 😮 😯 😱 😳 😴 😵 😷 🙂 🙃 🙄 🙈  
🙌 🙏 🚀 🤑 🤒 🤓 🤔 🤖 🤗 🤝 🤞 🤣 🤤 🤩 🤪 🤬 🤭 🤯 🥰 🥲 🥳 🥴 🥵 🥶 🥹 🥺 🦄 🧐 🫠 🫡 🫶

**Every other emoji stays still and does not react to a tap.** That is a known gap:
- Emoji with a skin tone are still, also when the yellow one is animated (👍 moves, 👍🏽 does not): no such files are bundled.
- 🤦 🤷 ☀️ 💰 🙋 🎄 🐶 🎵 💤 were wanted, but Google's server had no animation for them on 2026-12-16.
- Others in Google's set can be added later: add the file and its name in `NotoEmoji.NAMES` (a test compares the two).
  Files from any other set need a licence check first.

## Considered and dropped
Telegram for Android's `emoji.pack` with a reader ported from its GPL code (Ruslan, 2026-12-16): the images are Apple's, and
others' GPL code would end the audit's "no GPL-family code" result that the store builds depend on.

## Consequences
- The licences page lists Compottie, Keight (Compottie's expression engine) and Noto. CC BY 4.0 is allowed in the licence
  check for the Noto entry only.
- The Android release APK grew by about 4.1 MB when measured on the first version of PR 23: about 3.0 MB of code and 1.1 MB
  of animations. The iOS size is not measured.
- No database or protocol change.
