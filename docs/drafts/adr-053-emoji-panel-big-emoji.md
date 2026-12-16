# ADR-053 (draft): Emoji section, big emoji and where emoji art comes from

Status: Draft for the lead, 2026-12-16, branch `feat/emoji-panel-big-emoji`. Not device-verified. The developer chose
Noto animations on all platforms and an optional Telegram `emoji.pack` on Android (2026-12-16).

## Context
The developer asked for an emoji section in the chat composer, large emoji-only messages (Big-emoji.dc.html on the
design canvas) and Telegram's Apple-style emoji and animated stickers. Telegram's code is GPL v2 or later, but its
`emoji.pack` holds Apple's emoji images and Telegram-iOS has no license, so neither art set can be copied into a
GPL v3 repository. Apps on iOS already draw Apple Color Emoji with the system font.

## Decision
- **Emoji section:** a Decompose child in `ChatComponent.panelSlot` (`Panel.Emoji`, `EmojiPanelComponent`), opened
  from a button in the composer and closed by the keyboard button, focusing the field or Back. Per AGENTS.md, the
  slot belongs to the chat component and no Store holds whether it is open. It reuses the emoji picker's store and
  grid. A picked emoji is appended to the text (the composer field takes a String, so there is no cursor), and
  Backspace in the section deletes the whole last emoji (`EmojiText.dropLast`).
- **Big emoji:** a text message of one to three emoji alone, with no quote and not forwarded, has
  `Body.Text.bigEmoji` 1 to 3 (`EmojiText.bigEmojiCount`, counted by grapheme cluster) and is drawn without a bubble
  at 64, 48 or 40 sp, growing with the font scale up to 2x, with the time on a chip. Four or more emoji, or any
  text, keep the bubble.
- **Animation:** a single big emoji plays its Noto Emoji Animation (Google, CC BY 4.0) once with Compottie (MIT) on
  Android and iOS. 124 common emoji are bundled unchanged in `core/resources/.../files/emoji/noto` with a NOTICE;
  others, and every emoji under reduce motion, stay still.
- **Still images:** the system emoji font by default. Android reads an optional EPK3 pack from
  `app/androidApp/src/main/assets/emoji.pack` (docs/licenses/emoji-pack.md) for big emoji. The repository ships no
  pack; adding Telegram's is the developer's decision, recorded as not recommended in the license audit (row 9d).

## Consequences
- About 7.5 MB of JSON in the repository and app (about 0.9 MB compressed in the APK/IPA).
- Inline emoji in bubbles, the emoji section and reactions still use the system font; extending the pack to them is
  later work.
- No database or protocol change.
